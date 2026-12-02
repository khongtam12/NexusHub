"use client";

import { MailOutlined, PlusOutlined, CloseOutlined } from "@ant-design/icons";
import type { TemplateEmptyStateProps } from "./types";

export function TemplateEmptyState({
    hasSearch,
    hasTypeFilter,
    compact,
    onClear,
    onClearType,
    onCreate,
}: TemplateEmptyStateProps) {
    if (hasSearch) {
        return (
            <div className="flex flex-col items-center justify-center py-12 px-4 text-center gap-2">
                <div className="w-10 h-10 rounded-2xl bg-[#1D1F2A] border border-white/8 flex items-center justify-center">
                    <MailOutlined className="text-[16px] text-slate-500" />
                </div>
                <p className="text-sm font-medium text-slate-400">No results found</p>
                <p className="text-xs text-slate-600">Try a different keyword.</p>
                <button
                    onClick={onClear}
                    className="mt-1 flex items-center gap-1 text-xs text-[#F48A5B] hover:underline transition"
                >
                    <CloseOutlined className="text-[11px]" /> Clear search
                </button>
            </div>
        );
    }

    if (hasTypeFilter) {
        return (
            <div className="flex flex-col items-center justify-center py-12 px-4 text-center gap-2">
                <div className="w-10 h-10 rounded-2xl bg-[#1D1F2A] border border-white/8 flex items-center justify-center">
                    <MailOutlined className="text-[16px] text-slate-500" />
                </div>
                <p className="text-sm font-medium text-slate-400">No templates in this category</p>
                {!compact && (
                    <p className="text-xs text-slate-600 max-w-[180px]">
                        Create one for this type, or browse all templates.
                    </p>
                )}
                <div className="flex flex-col gap-1.5 mt-1 w-full items-center">
                    <button
                        onClick={onCreate}
                        className="flex items-center gap-1.5 rounded-xl bg-[#F48A5B] px-3 py-1.5 text-xs font-bold text-white hover:bg-[#e07a4a] transition active:scale-95"
                    >
                        <PlusOutlined className="text-[12px]" /> Create in this type
                    </button>
                    <button
                        onClick={onClearType}
                        className="text-xs text-slate-500 hover:text-slate-300 transition"
                    >
                        View all templates
                    </button>
                </div>
            </div>
        );
    }

    return (
        <div className="flex flex-col items-center justify-center py-16 px-4 text-center gap-3">
            <div className="w-12 h-12 rounded-2xl bg-[#1D1F2A] border border-white/8 flex items-center justify-center">
                <MailOutlined className="text-[18px] text-slate-500" />
            </div>
            <p className="text-sm font-medium text-slate-400">No templates yet</p>
            {!compact && (
                <p className="text-xs text-slate-600 max-w-[200px]">
                    Create your first email template to get started.
                </p>
            )}
            <button
                onClick={onCreate}
                className="flex items-center gap-1.5 mt-1 rounded-xl bg-[#F48A5B] px-3 py-2 text-xs font-bold text-white hover:bg-[#e07a4a] transition active:scale-95"
            >
                <PlusOutlined className="text-[12px]" /> Create Template
            </button>
        </div>
    );
}
