"use client";

import { useState } from "react";
import { DeleteOutlined, LoadingOutlined } from "@ant-design/icons";
import type { DeleteConfirmModalProps } from "./types";

export function DeleteConfirmModal({
    templateName,
    onConfirm,
    onCancel,
}: DeleteConfirmModalProps) {
    const [loading, setLoading] = useState(false);

    const handleConfirm = async () => {
        setLoading(true);
        await onConfirm();
        setLoading(false);
    };

    return (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm animate-in fade-in duration-150">
            <div className="w-full max-w-sm rounded-2xl border border-white/10 bg-[#1D1F2A] shadow-2xl p-6 animate-in zoom-in-95 duration-200">
                {/* Icon + title */}
                <div className="flex items-center gap-3 mb-4">
                    <div className="w-10 h-10 rounded-xl bg-rose-500/10 border border-rose-500/20 flex items-center justify-center text-rose-400">
                        <DeleteOutlined className="text-[15px]" />
                    </div>
                    <div>
                        <h3 className="text-sm font-bold text-white">Delete Template</h3>
                        <p className="text-xs text-slate-500">This action cannot be undone.</p>
                    </div>
                </div>

                {/* Body */}
                <p className="text-xs text-slate-400 mb-5">
                    Are you sure you want to delete{" "}
                    <span className="font-semibold text-white">&quot;{templateName}&quot;</span>?
                    Templates used by auto-reply rules cannot be deleted.
                </p>

                {/* Actions */}
                <div className="flex gap-2">
                    <button
                        onClick={onCancel}
                        disabled={loading}
                        className="flex-1 rounded-xl border border-white/10 py-2 text-xs font-semibold text-slate-300 hover:bg-white/5 transition disabled:opacity-50"
                    >
                        Cancel
                    </button>
                    <button
                        onClick={handleConfirm}
                        disabled={loading}
                        className="flex-1 rounded-xl bg-red-500 py-2 text-xs font-bold text-white hover:bg-red-600 transition disabled:opacity-50 flex items-center justify-center gap-2"
                    >
                        {loading && <LoadingOutlined className="text-[12px] animate-spin" />}
                        {loading ? "Deleting…" : "Delete"}
                    </button>
                </div>
            </div>
        </div>
    );
}
