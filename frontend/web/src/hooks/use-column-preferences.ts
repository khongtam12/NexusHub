"use client";

import { useEffect, useState } from "react";

/**
 * Danh sach cot dang hien (chi la preference hien thi, khong phai du lieu
 * nghiep vu) - luu localStorage, khong can them field o backend.
 */
export function useColumnPreferences(storageKey: string, defaultKeys: string[]) {
  const [visibleKeys, setVisibleKeys] = useState<string[]>(defaultKeys);
  const [isLoaded, setIsLoaded] = useState(false);

  useEffect(() => {
    try {
      const raw = localStorage.getItem(storageKey);
      if (raw) setVisibleKeys(JSON.parse(raw));
    } catch {
      // localStorage khong doc duoc (private mode...) - giu default, khong crash
    } finally {
      setIsLoaded(true);
    }
  }, [storageKey]);

  const update = (keys: string[]) => {
    setVisibleKeys(keys);
    try {
      localStorage.setItem(storageKey, JSON.stringify(keys));
    } catch {
      // bo qua neu khong luu duoc
    }
  };

  return { visibleKeys, setVisibleKeys: update, isLoaded };
}
