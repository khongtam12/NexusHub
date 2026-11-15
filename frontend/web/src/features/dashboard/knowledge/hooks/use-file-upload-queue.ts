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
  storageKey?: string;
  error?: string;
}

export interface RejectedFile {
  file: File;
  reason: string;
}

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

  const patchItem = useCallback((id: string, patch: Partial<FileUploadItem>) => {
    setItems((prev) => prev.map((it) => (it.id === id ? { ...it, ...patch } : it)));
  }, []);

  const startNextRef = useRef<() => void>(() => {});

  const runOne = useCallback(
    (item: FileUploadItem) => {
      runningRef.current += 1;
      patchItem(item.id, { status: "uploading", progress: 0, error: undefined });
      storageService
        .uploadViaPresignedUrl(item.file, "knowledges", (percent) => patchItem(item.id, { progress: percent }))
        .then((result) => {
          patchItem(item.id, { status: "done", progress: 100, url: result.url, storageKey: result.id });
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
