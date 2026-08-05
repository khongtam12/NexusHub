"use client";

import React from "react";

interface CancelConfirmationModalProps {
  isOpen: boolean;
  onClose: () => void;
  onConfirm: () => void;
}

export const CancelConfirmationModal: React.FC<CancelConfirmationModalProps> = ({
  isOpen,
  onClose,
  onConfirm,
}) => {
  if (!isOpen) return null;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 backdrop-blur-sm p-4 animate-fade-in">
      <div className="w-full max-w-md rounded-2xl border border-white/10 bg-[#1e212b] p-6 shadow-2xl space-y-4 font-sans text-slate-100">
        <div className="flex items-center justify-between">
          <h3 className="text-sm md:text-base font-bold text-white">Cancel current changes</h3>
          <button
            type="button"
            onClick={onClose}
            className="text-[#94a3b8] hover:text-white transition"
          >
            ✕
          </button>
        </div>

        <p className="text-xs text-slate-300 leading-relaxed">
          Are you sure you want to cancel and lose your changes?
        </p>

        <div className="flex items-center justify-end gap-2.5 pt-3 border-t border-white/10">
          <button
            type="button"
            onClick={onClose}
            className="rounded-full bg-[#2a2d3a] px-4 py-1.5 text-xs font-semibold text-slate-300 hover:bg-white/10 transition border border-white/10"
          >
            No
          </button>
          <button
            type="button"
            onClick={onConfirm}
            className="rounded-full bg-white px-4 py-1.5 text-xs font-bold text-slate-900 hover:bg-slate-200 transition shadow"
          >
            Yes
          </button>
        </div>
      </div>
    </div>
  );
};
