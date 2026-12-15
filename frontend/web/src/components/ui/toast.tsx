"use client";

import React, { useState, useEffect } from "react";

export interface ToastMessage {
  id: string;
  type: "success" | "error" | "warning" | "info";
  message: string;
}

let toastListener: ((toast: ToastMessage) => void) | null = null;
let lastToastKey = "";
let lastToastAt = 0;
const TOAST_DEDUP_MS = 1500;

/**
 * Utility helper để gọi thông báo nhanh ở bất kỳ đâu trong ứng dụng:
 * toast.success("Thành công!"), toast.error("Có lỗi!"), toast.warning("Cảnh báo!")
 */
export const toast = {
  success: (msg: string) => emitToast("success", msg),
  error: (msg: string) => emitToast("error", msg),
  warning: (msg: string) => emitToast("warning", msg),
  info: (msg: string) => emitToast("info", msg),
};

function emitToast(type: ToastMessage["type"], message: string) {
  const normalized = message.trim();
  if (!normalized) return;
  const key = `${type}:${normalized}`;
  const now = Date.now();
  if (key === lastToastKey && now - lastToastAt < TOAST_DEDUP_MS) {
    return;
  }
  lastToastKey = key;
  lastToastAt = now;
  if (toastListener) {
    toastListener({
      id: Math.random().toString(36).substring(2, 9),
      type,
      message: normalized,
    });
  }
}

/**
 * ToastContainer Container hiển thị danh sách Toast tự động trượt ra ở góc trên bên phải
 */
export function ToastContainer() {
  const [toasts, setToasts] = useState<ToastMessage[]>([]);

  useEffect(() => {
    toastListener = (newToast) => {
      setToasts((prev) => [...prev, newToast]);

      // Tự động đóng toast sau 3.5 giây
      setTimeout(() => {
        setToasts((prev) => prev.filter((t) => t.id !== newToast.id));
      }, 3500);
    };

    return () => {
      toastListener = null;
    };
  }, []);

  return (
    <div className="fixed top-5 right-5 z-[9999] flex flex-col gap-2.5 max-w-sm w-full pointer-events-none select-none">
      {toasts.map((t) => {
        const isSuccess = t.type === "success";
        const isError = t.type === "error";
        const isWarning = t.type === "warning";

        const borderColor = isSuccess
          ? "border-emerald-500/40 bg-[#14151b]/95"
          : isError
          ? "border-rose-500/40 bg-[#14151b]/95"
          : isWarning
          ? "border-amber-500/40 bg-[#14151b]/95"
          : "border-sky-500/40 bg-[#14151b]/95";

        const iconBg = isSuccess
          ? "bg-emerald-500/20 text-emerald-400"
          : isError
          ? "bg-rose-500/20 text-rose-400"
          : isWarning
          ? "bg-amber-500/20 text-amber-400"
          : "bg-sky-500/20 text-sky-400";

        return (
          <div
            key={t.id}
            className={`pointer-events-auto flex items-center gap-3 p-3.5 border ${borderColor} backdrop-blur-md rounded-xl shadow-2xl text-white text-xs animate-in slide-in-from-top-3 duration-200`}
          >
            <div className={`w-6 h-6 rounded-lg flex items-center justify-center font-bold text-xs shrink-0 ${iconBg}`}>
              {isSuccess ? "✓" : isError ? "✕" : isWarning ? "⚠️" : "ℹ️"}
            </div>
            <span className="flex-1 font-medium leading-relaxed">{t.message}</span>
            <button
              type="button"
              onClick={() => setToasts((prev) => prev.filter((item) => item.id !== t.id))}
              className="text-slate-500 hover:text-slate-300 p-1 text-xs"
            >
              ✕
            </button>
          </div>
        );
      })}
    </div>
  );
}
