"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { storageService } from "@/services/storage.service";
import { ApiError } from "@/services/api";

export type FileUploadStatus = "queued" | "uploading" | "done" | "error";

export interface FileUploadItem {
  id: string;
  file: File;
  status: FileUploadStatus;
  progress: number;
  url?: string;
  error?: string;
}

export interface RejectedFile {
  file: File;
  reason: string;
}

// F6 (knowledge-f6-source-upload-plan-v0.1.md §3) -- pool giới hạn song
// song, không "Promise.all" bắn hết cùng lúc (dễ nghẽn gateway reactive với
// nhiều multipart request lớn cùng lúc) và không tuần tự thuần (chậm oan).
const MAX_CONCURRENT_UPLOADS = 3;
export const MAX_FILES = 10;
export const MAX_FILE_SIZE_BYTES = 100 * 1024 * 1024;

let nextId = 0;
function makeId(): string {
  nextId += 1;
  return `upload-${Date.now()}-${nextId}`;
}

function validate(file: File, currentCount: number): string | null {
  if (file.type !== "application/pdf") return "Not a PDF file";
  if (file.size > MAX_FILE_SIZE_BYTES) return "File exceeds 100MB limit";
  if (currentCount >= MAX_FILES) return `Maximum ${MAX_FILES} files per batch`;
  return null;
}

export function useFileUploadQueue() {
  const [items, setItems] = useState<FileUploadItem[]>([]);
  const pendingRef = useRef<FileUploadItem[]>([]);
  const runningRef = useRef(0);

  // Cập nhật theo id qua updater hàm: nếu item đã bị removeItem() gỡ khỏi
  // mảng trước khi request resolve, .map không tìm thấy id nữa và tự bỏ
  // qua -- đúng hành vi "loại trừ kết quả trả muộn của file đã bị xoá"
  // (§3.3) mà không cần cờ `cancelled` riêng.
  const patchItem = useCallback((id: string, patch: Partial<FileUploadItem>) => {
    setItems((prev) => prev.map((it) => (it.id === id ? { ...it, ...patch } : it)));
  }, []);

  // runOne và startNext gọi lẫn nhau (1 file xong -> nhường slot cho file
  // tiếp theo trong hàng đợi) -- dùng ref giữ bản mới nhất của startNext để
  // tránh tham chiếu "dùng trước khi khai báo" giữa 2 const phụ thuộc vòng.
  const startNextRef = useRef<() => void>(() => {});

  const runOne = useCallback(
    (item: FileUploadItem) => {
      runningRef.current += 1;
      patchItem(item.id, { status: "uploading", progress: 0, error: undefined });
      storageService
        .uploadFile(item.file, (percent) => patchItem(item.id, { progress: percent }), "knowledges")
        .then((result) => {
          patchItem(item.id, { status: "done", progress: 100, url: result.url });
        })
        .catch((err) => {
          patchItem(item.id, {
            status: "error",
            error: err instanceof ApiError ? err.message : "Upload failed",
          });
        })
        .finally(() => {
          runningRef.current -= 1;
          startNextRef.current();
        });
    },
    [patchItem]
  );

  const startNext = useCallback(() => {
    while (runningRef.current < MAX_CONCURRENT_UPLOADS && pendingRef.current.length > 0) {
      const next = pendingRef.current.shift();
      if (next) runOne(next);
    }
  }, [runOne]);
  useEffect(() => {
    startNextRef.current = startNext;
  }, [startNext]);

  const addFiles = useCallback(
    (files: File[]): RejectedFile[] => {
      const rejected: RejectedFile[] = [];
      const accepted: FileUploadItem[] = [];
      let projectedCount = items.length + pendingRef.current.length;

      for (const file of files) {
        const reason = validate(file, projectedCount);
        if (reason) {
          rejected.push({ file, reason });
          continue;
        }
        projectedCount += 1;
        accepted.push({ id: makeId(), file, status: "queued", progress: 0 });
      }

      if (accepted.length > 0) {
        setItems((prev) => [...prev, ...accepted]);
        pendingRef.current.push(...accepted);
        startNext();
      }
      return rejected;
    },
    [items.length, startNext]
  );

  const removeItem = useCallback((id: string) => {
    pendingRef.current = pendingRef.current.filter((it) => it.id !== id);
    setItems((prev) => prev.filter((it) => it.id !== id));
  }, []);

  const retryItem = useCallback(
    (id: string) => {
      const item = items.find((it) => it.id === id);
      if (!item) return;
      pendingRef.current.push({ ...item, status: "queued", progress: 0, error: undefined });
      startNext();
    },
    [items, startNext]
  );

  const reset = useCallback(() => {
    pendingRef.current = [];
    setItems([]);
  }, []);

  const doneUrls = items.filter((it) => it.status === "done" && it.url).map((it) => ({ id: it.id, url: it.url! }));

  return { items, addFiles, removeItem, retryItem, reset, doneUrls };
}
