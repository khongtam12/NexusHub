"use client";

import { useCallback, useEffect, useState } from "react";
import { macroService, type Macro } from "@/services/macro.service";

/** Sau khoảng này, mở picker sẽ tải lại để thấy macro vừa được tạo/sửa ở nơi khác. */
const STALE_AFTER_MS = 60_000;
const NO_INBOX = "__no_inbox__";

interface CacheEntry {
  macros: Macro[];
  loadedAt: number;
}

// Cache theo team inbox cho cả phiên, dùng chung giữa các composer.
const cache = new Map<string, CacheEntry>();
const inflight = new Map<string, Promise<void>>();

function cacheKey(inboxId: string | null | undefined): string {
  return inboxId || NO_INBOX;
}

function isFresh(key: string): boolean {
  const entry = cache.get(key);
  return !!entry && Date.now() - entry.loadedAt < STALE_AFTER_MS;
}

function load(inboxId: string | null | undefined): Promise<void> {
  const key = cacheKey(inboxId);
  const pending = inflight.get(key);
  if (pending) return pending;
  const request = macroService
    .list({ scoped: true, inboxId: inboxId || null })
    .then((macros) => {
      cache.set(key, { macros, loadedAt: Date.now() });
    })
    .catch((err) => {
      console.error("Failed to load macros for composer", err);
      // Giữ dữ liệu cũ nếu có; đánh dấu đã tải để không gọi lại liên tục.
      cache.set(key, { macros: cache.get(key)?.macros ?? [], loadedAt: Date.now() });
    })
    .finally(() => inflight.delete(key));
  inflight.set(key, request);
  return request;
}

/** Đánh dấu cache cũ để lần mở picker sau tải lại (gọi sau khi tạo/sửa/xoá macro). */
export function invalidateComposerMacros() {
  for (const entry of cache.values()) {
    entry.loadedAt = 0;
  }
}

/**
 * Danh sách macro dùng được trong composer của một conversation:
 * macro shared trong phạm vi team inbox và macro cá nhân của người dùng.
 */
export function useComposerMacros(inboxId: string | null | undefined) {
  const key = cacheKey(inboxId);
  // Dữ liệu nằm trong cache; state chỉ để render lại khi tải xong.
  const [, setVersion] = useState(0);

  const ensureFresh = useCallback(() => {
    if (isFresh(key)) return;
    load(inboxId).then(() => setVersion((version) => version + 1));
  }, [key, inboxId]);

  // Tải trước khi mở conversation, để lúc gõ "/" có ngay dữ liệu.
  useEffect(() => {
    ensureFresh();
  }, [ensureFresh]);

  const entry = cache.get(key);
  return {
    macros: entry?.macros ?? [],
    loading: !entry,
    /** Gọi khi mở picker: chỉ tải lại nếu dữ liệu đã cũ. */
    ensureFresh,
  };
}
