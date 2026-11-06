"use client";

import { useCallback, useMemo, useState } from "react";
import type { Macro } from "@/services/macro.service";
import { filterMacros } from "../utils/macro-slash";

/** Vị trí đoạn "/từ-khoá" trong ô soạn tin (đơn vị do từng loại editor tự quy ước). */
export interface SlashRange {
  from: number;
  to: number;
  query: string;
}

export type SlashKeyResult = { type: "none" } | { type: "handled" } | { type: "select"; macro: Macro };

/**
 * Trạng thái picker macro dùng chung cho textarea (chat) và tiptap (email).
 * Mỗi editor tự tính SlashRange từ vị trí con trỏ rồi gọi update().
 */
export function useSlashPicker(macros: Macro[]) {
  const [range, setRange] = useState<SlashRange | null>(null);
  const [activeIndex, setActiveIndex] = useState(0);
  // Esc đóng picker cho đúng dấu "/" đó, gõ "/" mới thì mở lại.
  const [dismissedFrom, setDismissedFrom] = useState<number | null>(null);

  const items = useMemo(() => (range ? filterMacros(macros, range.query) : []), [macros, range]);
  const open = range !== null && range.from !== dismissedFrom;
  // Từ khoá có khoảng trắng mà không khớp gì thì nhiều khả năng agent đang gõ câu bình thường: ẩn hẳn.
  const visible = open && (items.length > 0 || !range.query.includes(" "));

  const update = useCallback(
    (next: SlashRange | null) => {
      if (!next) {
        setRange(null);
        setDismissedFrom(null);
        return;
      }
      if (!range || range.from !== next.from || range.query !== next.query) {
        setActiveIndex(0);
      }
      setRange(next);
    },
    [range],
  );

  const close = useCallback(() => {
    setRange(null);
    setActiveIndex(0);
  }, []);

  /** Xử lý phím khi picker đang mở. Enter chỉ bị chặn khi có macro để chọn. */
  const handleKey = useCallback(
    (key: string): SlashKeyResult => {
      if (!visible || !range) return { type: "none" };
      if (key === "Escape") {
        setDismissedFrom(range.from);
        return { type: "handled" };
      }
      if (items.length === 0) return { type: "none" };
      if (key === "ArrowDown") {
        setActiveIndex((index) => (index + 1) % items.length);
        return { type: "handled" };
      }
      if (key === "ArrowUp") {
        setActiveIndex((index) => (index - 1 + items.length) % items.length);
        return { type: "handled" };
      }
      if (key === "Enter" || key === "Tab") {
        return { type: "select", macro: items[Math.min(activeIndex, items.length - 1)] };
      }
      return { type: "none" };
    },
    [visible, range, items, activeIndex],
  );

  return { range, items, activeIndex, setActiveIndex, visible, update, close, handleKey };
}
