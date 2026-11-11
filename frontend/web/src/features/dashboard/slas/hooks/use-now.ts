"use client";

import { useEffect, useState } from "react";

/** Thời điểm hiện tại (ms), cập nhật định kỳ để đồng hồ đếm ngược SLA tự chạy. */
export function useNow(intervalMs = 30_000): number {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    const id = window.setInterval(() => setNow(Date.now()), intervalMs);
    return () => window.clearInterval(id);
  }, [intervalMs]);
  return now;
}
