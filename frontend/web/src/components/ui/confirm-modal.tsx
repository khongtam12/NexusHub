"use client";

import React from "react";

export interface ConfirmModalProps {
  isOpen: boolean;
  title: string;
  description: string;
  confirmText?: string;
  cancelText?: string;
  variant?: "danger" | "warning" | "info";
  isLoading?: boolean;
  onConfirm: () => void;
  onClose: () => void;
}

/**
 * Reusable Custom Confirm Modal dùng cho các thao tác quan trọng / nguy hiểm (Xóa kênh, Tắt kênh, v.v.)
 */
export function ConfirmModal({
  isOpen,
  title,
  description,
  confirmText = "Xác Nhận",
  cancelText = "Hủy Bỏ",
  variant = "danger",
  isLoading = false,
  onConfirm,
  onClose,
}: ConfirmModalProps) {
  if (!isOpen) return null;

  const isDanger = variant === "danger";
  const isWarning = variant === "warning";

  const iconBg = isDanger
    ? "bg-rose-500/10 text-rose-400 border-rose-500/20"
    : isWarning
    ? "bg-amber-500/10 text-amber-400 border-amber-500/20"
    : "bg-sky-500/10 text-sky-400 border-sky-500/20";

  const btnBg = isDanger
    ? "bg-rose-600 hover:bg-rose-700"
    : isWarning
    ? "bg-amber-600 hover:bg-amber-700"
    : "bg-sky-600 hover:bg-sky-700";

  return (
    <div className="fixed inset-0 bg-black/80 backdrop-blur-sm flex items-center justify-center p-4 z-50 animate-in fade-in duration-150 select-none">
      <div className="bg-[#14151b] border border-slate-800 rounded-2xl p-6 max-w-md w-full space-y-4 shadow-2xl text-white">
        {/* Header với Icon */}
        <div className="flex items-center gap-3">
          <div className={`w-10 h-10 rounded-xl border flex items-center justify-center font-bold text-base ${iconBg}`}>
            {isDanger ? "⚠️" : isWarning ? "⚡" : "ℹ️"}
          </div>
          <div>
            <h3 className="font-bold text-base">{title}</h3>
          </div>
        </div>

        {/* Nội dung mô tả */}
        <p className="text-xs text-slate-300 leading-relaxed pl-1">{description}</p>

        {/* Nút thao tác */}
        <div className="flex justify-end gap-2.5 pt-2">
          <button
            type="button"
            disabled={isLoading}
            onClick={onClose}
            className="px-4 py-2 bg-slate-800 hover:bg-slate-700 text-xs text-slate-300 rounded-xl transition"
          >
            {cancelText}
          </button>
          <button
            type="button"
            disabled={isLoading}
            onClick={onConfirm}
            className={`px-5 py-2 ${btnBg} disabled:opacity-50 text-white font-bold text-xs rounded-xl transition flex items-center gap-2 shadow-lg`}
          >
            {isLoading ? "⏳ Đang xử lý..." : confirmText}
          </button>
        </div>
      </div>
    </div>
  );
}
