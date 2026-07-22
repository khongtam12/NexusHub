"use client";

import { useEffect, useState, useCallback } from "react";

export interface ToastProps {
  message: string;
  type?: "success" | "info" | "error";
  visible: boolean;
  onClose: () => void;
}

export function StatusToast({ message, type = "success", visible, onClose }: ToastProps) {
  useEffect(() => {
    if (visible) {
      const timer = setTimeout(onClose, 3000);
      return () => clearTimeout(timer);
    }
  }, [visible, onClose]);

  if (!visible) return null;

  return (
    <div
      className={[
        "fixed bottom-6 right-6 z-[9999] flex items-center gap-3 rounded-2xl border px-4 py-3 shadow-[0_20px_50px_rgba(0,0,0,0.5)] transition-all duration-300 ease-out animate-in slide-in-from-bottom-4 fade-in",
        type === "success"
          ? "border-emerald-500/20 bg-slate-900/90 text-slate-100"
          : type === "error"
          ? "border-red-500/20 bg-slate-900/90 text-red-200"
          : "border-white/10 bg-slate-900/90 text-slate-200",
      ].join(" ")}
    >
      {type === "success" && (
        <span className="flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-emerald-500/10 text-emerald-400">
          <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-3 w-3">
            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={3} d="M5 13l4 4L19 7" />
          </svg>
        </span>
      )}
      {type === "error" && (
        <span className="flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-red-500/10 text-red-400">
          <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-3 w-3">
            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={3} d="M6 18L18 6M6 6l12 12" />
          </svg>
        </span>
      )}
      <span className="text-[14px] font-medium leading-none">{message}</span>
      <button
        type="button"
        onClick={onClose}
        className="ml-2 text-slate-500 hover:text-slate-300 transition"
      >
        ✕
      </button>
    </div>
  );
}

export function useToast() {
  const [state, setState] = useState<{ message: string; visible: boolean; type: "success" | "info" | "error" }>({
    message: "",
    visible: false,
    type: "success",
  });

  const showToast = useCallback((message: string, type: "success" | "info" | "error" = "success") => {
    setState({ message, visible: true, type });
  }, []);

  const hideToast = useCallback(() => {
    setState((prev) => ({ ...prev, visible: false }));
  }, []);

  const ToastComponent = () => (
    <StatusToast
      message={state.message}
      type={state.type}
      visible={state.visible}
      onClose={hideToast}
    />
  );

  return { showToast, ToastComponent };
}
