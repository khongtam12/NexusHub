"use client";

import { useEffect, useRef, useState } from "react";
import { toast } from "sonner";
import { EmailRichEditor } from "./EmailRichEditor";
import { apiClient } from "@/services/api";
import { EmailReplyTarget } from "../../utils/email-reply-target";
import { useEmailAttachments } from "@/features/dashboard/shared/email/use-email-attachments";
import { EmailAttachmentList } from "@/features/dashboard/shared/email/EmailAttachmentList";
import { getPlainTextFromHtml } from "@/features/dashboard/shared/email/email-html-utils";
import { useEditorMacroSlash } from "@/features/dashboard/macros/hooks/use-editor-macro-slash";
import { useComposerMacroSession } from "@/features/dashboard/macros/hooks/use-composer-macro-session";
import { MacroActionChips } from "@/features/dashboard/macros/components/macro-action-chips";
import type { ComposerMacroProps } from "@/features/dashboard/macros/types";
import type { CopilotDraftInsertion } from "@/services/knowledge-copilot.service";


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
    /** Macro dùng được trong conversation (gõ "/" để chèn). */
    macro?: ComposerMacroProps;
    copilotDraft?: CopilotDraftInsertion;
    onConsumeCopilotDraft?: (id: string) => void;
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
    macro,
    copilotDraft,
    onConsumeCopilotDraft,
}: EmailComposerProps) {
    const macroSession = useComposerMacroSession(macro);
    const macroSlash = useEditorMacroSlash(macro, macroSession.onMacroUsed);
    const {
        attachments,
        uploading,
        addPendingImage,
        addFiles,
        removeAttachment,
        clearAttachments,
        prepareHtmlAndUploadAttachments,
    } = useEmailAttachments();
    const fileInputRef = useRef<HTMLInputElement>(null);

    const [to, setTo] = useState(extractEmailAddress(customerEmail || ""));
    const [showCcBcc, setShowCcBcc] = useState(false);
    const [cc, setCc] = useState("");
    const [bcc, setBcc] = useState("");
    const [subject, setSubject] = useState(
        replyTarget ? buildReplySubject(replyTarget.subject || originalSubject) : ""
    );
    const [htmlBody, setHtmlBody] = useState("");
    // const [attachments, setAttachments] = useState<PendingEmailAttachment[]>([]);
    const [sending, setSending] = useState(false);
    // const [uploading, setUploading] = useState(false);
    const [editorResetKey, setEditorResetKey] = useState(0);
    const [editorSeed, setEditorSeed] = useState("");
    const [isExpanded, setIsExpanded] = useState(false);
    const composerOpen = isExpanded || Boolean(replyTarget);
    const consumedDraft = useRef<string | null>(null);

    useEffect(() => {
        if (!copilotDraft || consumedDraft.current === copilotDraft.id || sending) return;
        consumedDraft.current = copilotDraft.id;
        onConsumeCopilotDraft?.(copilotDraft.id);
        if (getPlainTextFromHtml(htmlBody) || htmlBody.includes("<img")) {
            toast.error("Ô soạn email đang có nội dung. Hãy sao chép để giữ bản nháp hiện tại.");
            return;
        }
        const lines = copilotDraft.text.split(/\r?\n/).map((line) => {
            const paragraph = document.createElement("p");
            paragraph.textContent = line;
            return paragraph.outerHTML;
        }).join("");
        setHtmlBody(lines);
        setEditorSeed(lines);
        setEditorResetKey((key) => key + 1);
        setIsExpanded(true);
    }, [copilotDraft, htmlBody, onConsumeCopilotDraft, sending]);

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
        const stripped = getPlainTextFromHtml(htmlBody);
        if (!stripped) {
            toast.error("Email content is required.");
            return false;
        }
        return true;
    };

    // Files stay local while the agent is composing. S3 upload starts only on Send.


    const handleFilesSelected = (e: React.ChangeEvent<HTMLInputElement>) => {
        const files = Array.from(e.target.files || []);
        if (files.length === 0) return;

        try {
            const count = addFiles(files);
            toast.success(`Added ${count} file(s).`);
        } catch (error) {
            toast.error(error instanceof Error ? error.message : "Invalid file.");
        } finally {
            e.target.value = "";
        }
    };








    const handleSend = async () => {
        if (!validateRecipients()) return;

        try {
            setSending(true);
            const recipients = buildRecipients();
            const outbound = await prepareHtmlAndUploadAttachments(htmlBody);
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
                textBody: getPlainTextFromHtml(outbound.htmlBody),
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
            setEditorSeed("");
            setSubject("");
            setCc("");
            setBcc("");
            setEditorResetKey((value) => value + 1);
            clearAttachments();
            toast.success("Email sent successfully! ✉️");
            onCancelReply?.();
            onSent?.();
            // Chỉ chạy action của macro khi email đã gửi thành công.
            await macroSession.flushAfterSend();
        } catch (error) {
            console.error("[EmailComposer] send failed", error);
            toast.error(error instanceof Error ? error.message : "Failed to send email.");
        } finally {
            setSending(false);
        }
    };

    const stripped = getPlainTextFromHtml(htmlBody);
    const canSend = !sending
        && !uploading
        && stripped.length > 0
        && to.trim().length > 0;


    return (
        <div className="flex flex-col bg-[#11151E] border-t border-white/[0.06] shrink-0">
            {/* Header strip */}
            {replyTarget && (
                <div className="mx-3 mt-2 rounded-lg border border-blue-500/25 bg-blue-500/10 px-3 py-2 text-xs text-blue-100">
                    <div className="flex items-start justify-between gap-3">
                        <div className="min-w-0">
                            <div className="font-semibold truncate">Replying to {replyTarget.from}</div>
                            <div className="mt-0.5 line-clamp-1 text-blue-200/70">
                                {replyTarget.subject || "(no subject)"}
                            </div>
                        </div>

                        <button
                            type="button"
                            onClick={onCancelReply}
                            className="shrink-0 text-blue-200/70 hover:text-white cursor-pointer"
                        >
                            Cancel
                        </button>
                    </div>
                </div>
            )}
            <div className="flex items-center gap-2 px-4 py-2.5 border-b border-white/[0.06] bg-[#161B26]">
                <button
                    type="button"
                    onClick={() => setIsExpanded((v) => !v)}
                    className="flex items-center gap-2 text-left min-w-0 cursor-pointer group"
                >
                    <span className="text-[11px] font-semibold tracking-wider uppercase text-blue-300 flex items-center gap-1.5 shrink-0">
                        <span className="text-sm">✉️</span> Compose Email
                    </span>
                    {!composerOpen && to && (
                        <span className="text-xs text-slate-400 truncate group-hover:text-slate-200 transition">
                            to {to}
                        </span>
                    )}
                </button>
                <div className="ml-auto flex items-center gap-1.5 shrink-0">
                    {composerOpen && (
                        <button
                            type="button"
                            onClick={() => setShowCcBcc((v) => !v)}
                            className={[
                                "px-2.5 py-1 rounded-md text-[11px] font-medium transition-all duration-150 border cursor-pointer",
                                showCcBcc
                                    ? "bg-blue-500/20 text-blue-200 border-blue-500/35"
                                    : "bg-white/[0.04] text-slate-400 border-white/10 hover:border-white/20 hover:text-white",
                            ].join(" ")}
                        >
                            Cc / Bcc
                        </button>
                    )}
                    <button
                        type="button"
                        onClick={() => {
                            if (replyTarget && composerOpen) {
                                onCancelReply?.();
                                setIsExpanded(false);
                            } else {
                                setIsExpanded((v) => !v);
                            }
                        }}
                        className={[
                            "px-2.5 py-1 rounded-md text-[11px] font-medium transition-all duration-150 border cursor-pointer",
                            composerOpen
                                ? "bg-white/[0.04] text-slate-300 border-white/10 hover:border-white/20 hover:text-white"
                                : "bg-blue-600 hover:bg-blue-500 text-white border-blue-500/40",
                        ].join(" ")}
                    >
                        {composerOpen ? "Minimize" : "Reply via email"}
                    </button>
                </div>
            </div>

            {composerOpen && (
                <>
                    {/* Fields */}
                    <div className="flex flex-col divide-y divide-white/[0.05]">
                        <FieldRow
                            label="To"
                            value={to}
                            onChange={setTo}
                            readOnly
                            placeholder="Recipients"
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
                            placeholder="Email subject..."
                        />
                    </div>

                    {/* Rich text editor */}
                    <div className="mx-3 mt-2.5 mb-2">
                        <EmailRichEditor
                            onChange={setHtmlBody}
                            onImageFile={addPendingImage}
                            initialContent={editorSeed}
                            resetKey={editorResetKey}
                            placeholder="Write your email... (type / for macros, paste images with Ctrl+V)"
                            extraExtensions={macroSlash.extensions}
                            onEditorReady={macroSlash.onEditorReady}
                        />
                        {macroSlash.picker}
                        {macro && (
                            <MacroActionChips
                                className="mt-2"
                                actions={macroSession.pendingActions}
                                describe={macro.describeAction}
                                onRemove={macroSession.removeAction}
                            />
                        )}
                    </div>

                    {/* Paste image hint */}
                    <div className="mx-3 mb-1.5 flex items-center gap-1.5 text-[10px] text-slate-500">
                        {macro && (
                            <button
                                type="button"
                                onMouseDown={(e) => e.preventDefault()}
                                onClick={macroSlash.openPicker}
                                title="Insert macro (type / in the email body)"
                                className="mr-1 inline-flex items-center gap-1 rounded-md border border-white/10 px-1.5 py-0.5 text-[10px] font-medium text-slate-400 transition hover:border-blue-500/40 hover:text-blue-300 cursor-pointer"
                            >
                                <span className="font-mono font-bold">/</span> Macro
                            </button>
                        )}
                        <span>💡</span>
                        <span>Paste images with <kbd className="px-1 py-px rounded bg-white/5 text-slate-400 font-mono text-[9px]">Ctrl+V</kbd> or drag and drop them into the editor.</span>
                    </div>

                    {/* Attachments list */}
                    <EmailAttachmentList
                        attachments={attachments}
                        onRemove={removeAttachment}
                        className="mx-3 mb-2"
                    />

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
                                    : "bg-white/[0.04] border-white/10 text-slate-300 hover:text-white hover:border-white/20 hover:bg-white/10 cursor-pointer",
                            ].join(" ")}
                        >
                            {uploading ? (
                                <><span className="inline-block animate-spin text-xs">⏳</span> Uploading...</>
                            ) : (
                                <><span>📎</span> Attach</>
                            )}
                        </button>

                        <div className="flex-1" />

                        <button
                            type="button"
                            onClick={handleSend}
                            disabled={!canSend}
                            className={[
                                "flex items-center gap-2 px-4 py-1.5 rounded-lg text-xs font-semibold transition-all duration-150 active:scale-95 shadow-sm",
                                canSend
                                    ? "bg-blue-600 hover:bg-blue-500 text-white shadow-blue-950/50 cursor-pointer"
                                    : "bg-white/5 text-slate-500 cursor-not-allowed",
                            ].join(" ")}
                        >
                            {sending ? (
                                <><span className="inline-block animate-spin text-xs">⏳</span> Sending...</>
                            ) : (
                                <><span>✉️</span> Send email <span className="text-[10px] opacity-70">➔</span></>
                            )}
                        </button>
                    </div>
                </>
            )}
        </div>
    );
}
