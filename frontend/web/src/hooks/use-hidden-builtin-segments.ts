"use client";

import { useCallback, useEffect, useState } from "react";
import type { SegmentEntityType } from "@/services/segment.service";

const STORAGE_KEY = "contacts.hiddenBuiltinSegments";
const CHANGE_EVENT = "hidden-builtin-segments-changed";

type HiddenMap = Partial<Record<SegmentEntityType, string[]>>;

function readStorage(): HiddenMap {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    return raw ? JSON.parse(raw) : {};
  } catch {
    return {};
  }
}

function writeStorage(map: HiddenMap) {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(map));
  } catch {
    // localStorage khong ghi duoc (private mode...) - bo qua, khong crash
  }
  window.dispatchEvent(new Event(CHANGE_EVENT));
}

/**
 * An/hien builtin filter (New, Active, Identified...) chi la preference hien
 * thi phia client, khong co bang DB rieng cho no - luu localStorage giong
 * useColumnPreferences. Ban thanh event rieng vi sidebar va trang quan ly
 * segment doc/ghi cung 1 key nhung khong chung component cha (localStorage
 * "storage" event khong ban trong cung 1 tab).
 */
export function useHiddenBuiltinSegments(entityType: SegmentEntityType) {
  const [hiddenKeys, setHiddenKeys] = useState<string[]>([]);

  useEffect(() => {
    const sync = () => setHiddenKeys(readStorage()[entityType] ?? []);
    sync();
    window.addEventListener(CHANGE_EVENT, sync);
    window.addEventListener("storage", sync);
    return () => {
      window.removeEventListener(CHANGE_EVENT, sync);
      window.removeEventListener("storage", sync);
    };
  }, [entityType]);

  const setHidden = useCallback(
    (key: string, hidden: boolean) => {
      const map = readStorage();
      const current = new Set(map[entityType] ?? []);
      if (hidden) current.add(key);
      else current.delete(key);
      map[entityType] = Array.from(current);
      writeStorage(map);
    },
    [entityType]
  );

  return { hiddenKeys, setHidden };
}
