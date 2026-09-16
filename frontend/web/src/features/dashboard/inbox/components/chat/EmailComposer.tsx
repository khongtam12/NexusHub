"use client";

import { useEffect, useRef, useState } from "react";
import { toast } from "sonner";
import { EmailRichEditor } from "./EmailRichEditor";
import { storageService } from "@/services/storage.service";
import { apiClient } from "@/services/api";
import { EmailReplyTarget } from "../../utils/email-reply-target";

type PendingEmailAttachment = {
    id: string;
    file: File;
    inline: boolean;
    previewUrl: string;
};

type EmailComposerProps = {
    conversationId: string;
    customerEmail: string;
    originalSubject?: string | null;
    originalMessageId?: string | null;
    originalReferences?: string | null;
    replyTarget?: EmailReplyTarget | null;
    senderId?: string;
    onCancelReply?: () => void;
    onSent?: () => void;
};



const parseEmails = (value: string) =>
    value
        .split(/[;,]/)
        .map((s) => extractEmailAddress(s.trim()))
        .filter(Boolean);

const isValidEmail = (value: string) =>
    /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value);

const extractEmailAddress = (value: string) => {
    const match = value.match(/<([^>]+)>/);
    return (match ? match[1] : value).trim();
};

const buildReplySubject = (subject?: string | null) => {
    const cleaned = (subject || "").trim();
    if (!cleaned) return "";
    return /^re:/i.test(cleaned) ? cleaned : `Re: ${cleaned}`;
};

const resolveOutboundSubject = (
    subject: string,
    replyTarget?: EmailReplyTarget | null,
    originalSubject?: string | null
) => {
    const cleaned = subject.trim();
    if (cleaned) return cleaned;
    if (!replyTarget) return "";
    return buildReplySubject(replyTarget.subject || originalSubject);
};

function formatBytes(bytes: number): string {
    if (bytes < 1024) return `${bytes} B`;
    if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
    return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

function fileIcon(contentType: string): string {
    if (contentType.startsWith("image/")) return "🖼️";
    if (contentType === "application/pdf") return "📄";
    if (contentType.includes("word")) return "📝";
    if (contentType.includes("sheet") || contentType.includes("excel")) return "📊";
    return "📎";
}


interface FieldRowProps {
    label: string;
    value: string;
    onChange: (v: string) => void;
    placeholder?: string;
    readOnly?: boolean;
}

function FieldRow({ label, value, onChange, placeholder = "", readOnly = false }: FieldRowProps) {
    const [focused, setFocused] = useState(false);
    return (
        <div
            className={[
                "flex items-center gap-3 px-4 py-2 border-b border-white/5 transition-colors duration-150",
                focused ? "bg-white/3" : "bg-transparent",
            ].join(" ")}
        >
            <span className="w-12 shrink-0 text-[11px] font-semibold uppercase tracking-widest text-slate-500 select-none">
                {label}
            </span>
            <input
                type="text"
                value={value}
                onChange={(e) => onChange(e.target.value)}
                readOnly={readOnly}
                onFocus={() => setFocused(true)}
                onBlur={() => setFocused(false)}
                placeholder={placeholder}
                className={`flex-1 bg-transparent text-xs text-white placeholder-slate-600 outline-none py-0.5 ${readOnly ? "cursor-not-allowed text-slate-400" : ""}`}
            />
        </div>
    );
}


export function EmailComposer({
    conversationId,
    customerEmail,
    originalSubject,
    originalMessageId,
    originalReferences,
    replyTarget,
    senderId,
    onCancelReply,
    onSent,
}: EmailComposerProps) {
    const fileInputRef = useRef<HTMLInputElement>(null);

    const [to, setTo] = useState(extractEmailAddress(customerEmail || ""));
    const [showCcBcc, setShowCcBcc] = useState(false);
    const [cc, setCc] = useState("");
    const [bcc, setBcc] = useState("");
    const [subject, setSubject] = useState(
        replyTarget ? buildReplySubject(replyTarget.subject || originalSubject) : ""
    );
    const [htmlBody, setHtmlBody] = useState("");
    const [attachments, setAttachments] = useState<PendingEmailAttachment[]>([]);
    const [sending, setSending] = useState(false);
    const [uploading, setUploading] = useState(false);
    const [editorResetKey, setEditorResetKey] = useState(0);

    useEffect(() => {
        setTo(extractEmailAddress(replyTarget?.from || customerEmail || ""));
        setSubject(
            replyTarget ? buildReplySubject(replyTarget.subject || originalSubject) : ""
        );
    }, [replyTarget, customerEmail, originalSubject]);

    const buildRecipients = () => parseEmails(to);

    const validateRecipients = () => {
        const recipients = buildRecipients();
        if (recipients.length === 0) {
            toast.error("Please enter at least one recipient.");
            return false;
        }
        if (recipients.some((email) => !isValidEmail(email))) {
            toast.error("One or more email addresses are invalid.");
            return false;
        }
        const stripped = getPlainText(htmlBody);
        if (!stripped) {
            toast.error("Email content is required.");
            return false;
        }
        return true;
    };

    // Files stay local while the agent is composing. S3 upload starts only on Send.
    const addPendingImage = (file: File, id: string) => {
        setAttachments((current) => [
            ...current,
            {
                id,
                file,
                inline: true,
                previewUrl: URL.createObjectURL(file),
            },
        ]);
    };

    const handleFilesSelected = (e: React.ChangeEvent<HTMLInputElement>) => {
        const files = Array.from(e.target.files || []);
        if (files.length === 0) return;

        const maxFileSize = 25 * 1024 * 1024;
        const invalidFile = files.find((f) => f.size > maxFileSize);
        if (invalidFile) {
            toast.error(`${invalidFile.name} exceeds the 25MB limit.`);
            e.target.value = "";
            return;
        }

        const pendingFiles = files.map((file) => ({
            id: crypto.randomUUID(),
            file,
            inline: false,
            previewUrl: URL.createObjectURL(file),
        }));

        setAttachments((current) => [...current, ...pendingFiles]);
        toast.success(`Added ${pendingFiles.length} file(s).`);
        e.target.value = "";
    };

    const removeAttachment = (id: string) => {
        setAttachments((current) => {
            const item = current.find((attachment) => attachment.id === id);
            if (item) URL.revokeObjectURL(item.previewUrl);
            return current.filter((attachment) => attachment.id !== id);
        });
    };

    const getPlainText = (html: string) => {
        const document = new DOMParser().parseFromString(html, "text/html");
        return document.body.textContent?.trim() ?? "";
    };

    const prepareOutboundContent = async () => {
        const document = new DOMParser().parseFromString(htmlBody, "text/html");
        const images = Array.from(document.querySelectorAll("img[data-upload-id]"));
        const referencedIds = new Set(
            images
                .map((image) => image.getAttribute("data-upload-id"))
                .filter((id): id is string => Boolean(id))
        );

        const filesToUpload = attachments.filter(
            (attachment) => !attachment.inline || referencedIds.has(attachment.id)
        );

        const uploaded = await Promise.all(
            filesToUpload.map(async (attachment) => {
                const result = await storageService.uploadViaPresignedUrl(
                    attachment.file
                );

                return {
                    attachment,
                    storageKey: result.id,
                    fileUrl: result.url,
                    contentId: attachment.inline
                        ? `img-${attachment.id}`
                        : undefined,
                };
            })
        );

        const uploadedById = new Map(
            uploaded.map((item) => [item.attachment.id, item])
        );

        images.forEach((image) => {
            const id = image.getAttribute("data-upload-id");
            const item = id ? uploadedById.get(id) : undefined;
            if (!item?.contentId) return;

            image.setAttribute("src", `cid:${item.contentId}`);
            image.removeAttribute("data-upload-id");
        });

        return {
            htmlBody: document.body.innerHTML,
            textBody: getPlainText(document.body.innerHTML),
            attachments: uploaded.map((item) => ({
                fileName: item.attachment.file.name,
                mimeType:
                    item.attachment.file.type || "application/octet-stream",
                fileSize: item.attachment.file.size,
                storageKey: item.storageKey,
                contentId: item.contentId,
                inline: item.attachment.inline,
            })),
        };
    };


    const handleSend = async () => {
        if (!validateRecipients()) return;

        try {
            setSending(true);
            setUploading(true);
            const recipients = buildRecipients();
            const outbound = await prepareOutboundContent();
            const outboundSubject = resolveOutboundSubject(
                subject,
                replyTarget,
                originalSubject
            );

            await apiClient.post(`/conversations/${conversationId}/email/reply`, {
                to: recipients,
                cc: parseEmails(cc),
                bcc: parseEmails(bcc),
                subject: outboundSubject,
                htmlBody: outbound.htmlBody,
                textBody: outbound.textBody,
                inReplyTo: replyTarget?.providerMessageId || originalMessageId || undefined,
                references:
                    replyTarget?.references ||
                    originalReferences ||
                    originalMessageId ||
                    undefined,
                replyToMessageId: replyTarget?.messageId,
                senderId,
                attachments: outbound.attachments,
            });

            setHtmlBody("");
            setSubject("");
            setCc("");
            setBcc("");
            setEditorResetKey((value) => value + 1);
            attachments.forEach((attachment) => {
                URL.revokeObjectURL(attachment.previewUrl);
            });
            setAttachments([]);
            toast.success("Email sent successfully! ✉️");
            onCancelReply?.();
            onSent?.();
        } catch (error) {
            console.error("[EmailComposer] send failed", error);
            toast.error(error instanceof Error ? error.message : "Failed to send email.");
        } finally {
            setUploading(false);
            setSending(false);
        }
    };

    const stripped = getPlainText(htmlBody);
    const canSend = !sending
        && !uploading
        && stripped.length > 0
        && to.trim().length > 0;


    return (
        <div className="flex flex-col bg-[#0d1017] border-t border-white/5 shrink-0">
            {/* Header strip */}
            {replyTarget && (
                <div className="mx-3 mb-2 rounded-lg border border-sky-500/20 bg-sky-500/10 px-3 py-2 text-xs text-sky-100">
                    <div className="flex items-start justify-between gap-3">
                        <div>
                            <div className="font-semibold">Replying to {replyTarget.from}</div>
                            <div className="mt-0.5 line-clamp-1 text-sky-200/70">
                                {replyTarget.subject || "(no subject)"}
                            </div>
                        </div>

                        <button
                            type="button"
                            onClick={onCancelReply}
                            className="text-sky-200/70 hover:text-white"
                        >
                            Cancel
                        </button>
                    </div>
                </div>
            )}
            <div className="flex items-center gap-2 px-4 py-2 border-b border-white/5 bg-[#111520]">
                <span className="text-[11px] font-bold tracking-widest uppercase text-indigo-400 flex items-center gap-1.5">
                    <span className="text-sm">✉️</span> Compose Email
                </span>
                <div className="ml-auto flex items-center gap-1">
                    <button
                        onClick={() => setShowCcBcc((v) => !v)}
                        className={[
                            "px-2.5 py-0.5 rounded-full text-[10px] font-semibold transition-all duration-150 border",
                            showCcBcc
                                ? "bg-indigo-500/20 text-indigo-300 border-indigo-500/30"
                                : "bg-white/5 text-slate-400 border-white/10 hover:border-white/20 hover:text-white",
                        ].join(" ")}
                    >
                        Cc / Bcc
                    </button>
                </div>
            </div>

            {/* Fields */}
            <div className="flex flex-col divide-y divide-white/5">
                <FieldRow
                    label="To"
                    value={to}
                    onChange={setTo}
                    readOnly
                    placeholder="recipients"
                />
                <div
                    className={[
                        "overflow-hidden transition-all duration-200",
                        showCcBcc ? "max-h-24 opacity-100" : "max-h-0 opacity-0",
                    ].join(" ")}
                >
                    <FieldRow label="Cc" value={cc} onChange={setCc} placeholder="Optional" />
                    <FieldRow label="Bcc" value={bcc} onChange={setBcc} placeholder="Optional" />
                </div>
                <FieldRow
                    label="Subject"
                    value={subject}
                    onChange={setSubject}
                    placeholder=" email subject ..."
                />
            </div>

            {/* Rich text editor */}
            <div className="mx-3 mt-2.5 mb-2">
                <EmailRichEditor
                    onChange={setHtmlBody}
                    onImageFile={addPendingImage}
                    resetKey={editorResetKey}
                    placeholder="Write your email... (paste images directly with Ctrl+V)"
                />
            </div>

            {/* Paste image hint */}
            <div className="mx-3 mb-1 flex items-center gap-1.5 text-[10px] text-slate-600">
                <span>💡</span>
                <span>Paste images with <kbd className="px-1 py-px rounded bg-white/5 text-slate-400 font-mono text-[9px]">Ctrl+V</kbd> or drag and drop them into the editor. Click an image to resize it.</span>
            </div>

            {/* Attachments list */}
            {attachments.filter((attachment) => !attachment.inline).length > 0 && (
                <div className="mx-3 mb-2 flex flex-wrap gap-1.5">
                    {attachments
                        .filter((attachment) => !attachment.inline)
                        .map((att) => (
                            <div
                                key={att.id}
                                className="flex items-center gap-1.5 px-2.5 py-1 rounded-lg bg-indigo-500/10 border border-indigo-500/25 text-[11px] text-indigo-300 max-w-50"
                            >
                                <span>{fileIcon(att.file.type || "")}</span>
                                <span className="truncate font-medium flex-1">{att.file.name}</span>
                                <span className="text-[10px] text-slate-500 shrink-0">
                                    {formatBytes(att.file.size)}
                                </span>
                                <button
                                    onClick={() => removeAttachment(att.id)}
                                    className="ml-0.5 text-slate-500 hover:text-red-400 font-bold transition-colors shrink-0"
                                    title="Remove attachment"
                                >
                                    ✕
                                </button>
                            </div>
                        ))}
                </div>
            )}

            {/* Hidden file input */}
            <input
                ref={fileInputRef}
                type="file"
                multiple
                hidden
                onChange={handleFilesSelected}
            />

            {/* Toolbar */}
            <div className="flex items-center gap-2 px-3 pb-3">
                <button
                    type="button"
                    onClick={() => fileInputRef.current?.click()}
                    disabled={uploading || sending}
                    className={[
                        "flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-[11px] font-medium transition-all duration-150 border",
                        uploading
                            ? "bg-white/5 border-white/10 text-slate-500 cursor-wait"
                            : "bg-white/5 border-white/10 text-slate-400 hover:text-white hover:border-white/20 hover:bg-white/10 cursor-pointer",
                    ].join(" ")}
                >
                    {uploading ? (
                        <><span className="inline-block animate-spin text-xs">⏳</span> Uploading...</>
                    ) : (
                        <><span>📎</span> Attach</>
                    )}
                </button>

                {attachments.filter((attachment) => !attachment.inline).length > 0 && (
                    <span className="text-[10px] text-slate-500">
                        {attachments.filter((attachment) => !attachment.inline).length} attachments
                    </span>
                )}

                <div className="flex-1" />

                <button
                    type="button"
                    onClick={handleSend}
                    disabled={!canSend}
                    className={[
                        "flex items-center gap-2 px-4 py-1.5 rounded-lg text-[12px] font-bold transition-all duration-150 active:scale-95 shadow-sm",
                        canSend
                            ? "bg-indigo-600 hover:bg-indigo-500 text-white shadow-indigo-500/25 cursor-pointer"
                            : "bg-white/5 text-slate-500 cursor-not-allowed",
                    ].join(" ")}
                >
                    {sending ? (
                        <><span className="inline-block animate-spin text-xs">⏳</span> Sending...</>
                    ) : (
                        <><span>✉️</span> Send email <span className="text-[10px] opacity-60">➔</span></>
                    )}
                </button>
            </div>
        </div>
    );
}
