"use client";

import type { PendingEmailAttachment } from "./email-attachment.types";
import { fileIcon, formatBytes } from "./email-file-utils";

type Props = {
    attachments: PendingEmailAttachment[];
    onRemove: (id: string) => void;
    className?: string;
};

export function EmailAttachmentList({
    attachments,
    onRemove,
    className = "",
}: Props) {
    const visibleAttachments = attachments.filter((attachment) => !attachment.inline);

    if (visibleAttachments.length === 0) return null;

    return (
        <div className={`flex flex-wrap gap-1.5 ${className}`}>
            {visibleAttachments.map((attachment) => (
                <div
                    key={attachment.id}
                    className="flex items-center gap-1.5 px-2.5 py-1 rounded-lg bg-indigo-500/10 border border-indigo-500/25 text-[11px] text-indigo-300 max-w-56"
                >
                    <span>{fileIcon(attachment.file.type || "")}</span>
                    <span className="truncate font-medium flex-1">
                        {attachment.file.name}
                    </span>
                    <span className="text-[10px] text-slate-500 shrink-0">
                        {formatBytes(attachment.file.size)}
                    </span>
                    <button
                        type="button"
                        onClick={() => onRemove(attachment.id)}
                        className="ml-0.5 text-slate-500 hover:text-red-400 font-bold transition-colors shrink-0"
                        title="Remove attachment"
                    >
                        ×
                    </button>
                </div>
            ))}
        </div>
    );
}