"use client";

import {
    Pencil,
    Eye,
    X,
    Loader2,
    Power,
    PowerOff,
    Trash2,
    Sparkles,
    Zap, MessageSquare, Wrench, Paperclip, ExternalLink,
} from "lucide-react";
import type { LucideIcon } from "lucide-react";
import { TYPE_META, LANGUAGES, VARIABLE_CHIPS, SAMPLE_VARIABLES, interpolate } from "./constants";
import { FormField, FormSelect } from "./TemplateFormField";
import type { TemplateEditorProps } from "./types";
import {
    emailTemplateService,
    type EmailTemplateAttachment,
    type EmailTemplateType,
    type EmailTemplateVariable,
    type AutoReplyTriggerContext,
} from "@/services/email-template.service";
import { EmailRichEditor } from "@/features/dashboard/inbox/components/chat/EmailRichEditor";
import { useEffect, useMemo, useRef, useState } from "react";
import { toast } from "@/components/ui/toast";
import { useEmailAttachments } from "@/features/dashboard/shared/email/use-email-attachments";
import { EmailAttachmentList } from "@/features/dashboard/shared/email/EmailAttachmentList";
import { fileIcon, formatBytes } from "@/features/dashboard/shared/email/email-file-utils";
import {
    getPlainTextFromHtml,
    hydrateCidImagesForEditor,
    persistEditorImagesAsCid,
} from "@/features/dashboard/shared/email/email-html-utils";

const ICON_MAP: Record<string, LucideIcon> = {
    Zap, MessageSquare, Wrench,
};

const TRIGGER_CONTEXT_OPTIONS: { value: AutoReplyTriggerContext; label: string }[] = [
    { value: "GENERAL", label: "General (any trigger)" },
    { value: "ALWAYS", label: "Always" },
    { value: "FIRST_MESSAGE_ONLY", label: "First message only" },
    { value: "OUTSIDE_OFFICE_HOURS", label: "Outside office hours" },
    { value: "HOLIDAY", label: "Holiday" },
    { value: "CUSTOM_RULE", label: "Custom rule" },
];

function SavedTemplateAttachmentList({
    attachments = [],
    onRemove,
}: {
    attachments?: EmailTemplateAttachment[];
    onRemove: (id: string) => void;
}) {
    const visibleAttachments = attachments.filter((attachment) => !attachment.inline);

    if (visibleAttachments.length === 0) return null;

    return (
        <div className="mt-2 flex flex-wrap gap-1.5">
            {visibleAttachments.map((attachment) => {
                const attachmentId = attachment.id || attachment.storageKey || attachment.fileName;
                const href = attachment.fileUrl || "";

                return (
                    <div
                        key={attachmentId}
                        className="flex max-w-64 items-center gap-1.5 rounded-lg border border-emerald-500/25 bg-emerald-500/10 px-2.5 py-1 text-[11px] text-emerald-300"
                    >
                        <span>{fileIcon(attachment.mimeType || "")}</span>
                        {href ? (
                            <a
                                href={href}
                                target="_blank"
                                rel="noopener noreferrer"
                                className="flex min-w-0 flex-1 items-center gap-1 hover:text-emerald-200"
                                title={attachment.fileName}
                            >
                                <span className="truncate font-medium">
                                    {attachment.fileName}
                                </span>
                                <ExternalLink className="h-3 w-3 shrink-0" />
                            </a>
                        ) : (
                            <span className="min-w-0 flex-1 truncate font-medium" title={attachment.fileName}>
                                {attachment.fileName}
                            </span>
                        )}
                        <span className="shrink-0 text-[10px] text-slate-500">
                            {formatBytes(attachment.fileSize || 0)}
                        </span>
                        <button
                            type="button"
                            onClick={() => onRemove(attachmentId)}
                            className="ml-0.5 shrink-0 font-bold text-slate-500 transition-colors hover:text-red-400"
                            title="Remove saved attachment"
                        >
                            ×
                        </button>
                    </div>
                );
            })}
        </div>
    );
}

function textToHtml(text: string) {
    if (!text) return "";

    return text
        .split(/\n{2,}/)
        .map((paragraph) => paragraph.trim())
        .filter(Boolean)
        .map((paragraph) => `<p>${paragraph.replace(/\n/g, "<br>")}</p>`)
        .join("");
}

export function TemplateEditor({
    selected,
    form,
    editorTab,
    editorResetKey,
    loading,
    togglingId,
    onTabChange,
    onFormChange,
    onSave,
    onClose,
    onToggle,
    onDelete,
}: TemplateEditorProps) {
    const activeMeta = TYPE_META[form.templateType] || TYPE_META.AUTO_REPLY;
    const IconComponent = ICON_MAP[activeMeta.icon] ?? Wrench;
    const editorInitialContent = hydrateCidImagesForEditor(
        form.bodyHtml || textToHtml(form.bodyText || ""),
        form.attachments ?? []
    );
    const previewHtml = hydrateCidImagesForEditor(form.bodyHtml || "", form.attachments ?? []);
    const savedFileAttachments = (form.attachments ?? []).filter((attachment) => !attachment.inline);
    const [draftUploadId] = useState(() => crypto.randomUUID());
    const [insertVariable, setInsertVariable] = useState({
        text: "",
        key: 0,
    });
    const [templateVariables, setTemplateVariables] = useState<EmailTemplateVariable[]>([]);
    const [variablesLoading, setVariablesLoading] = useState(false);
    const fileInputRef = useRef<HTMLInputElement>(null);
    const templateUploadFolder = selected
        ? `email/templates/${form.tenantId}/${selected.id}`
        : `email/templates/${form.tenantId}/drafts/${draftUploadId}`;
    const {
        attachments,
        uploading,
        addPendingImage,
        addFiles,
        removeAttachment,
        clearAttachments,
        prepareHtmlAndUploadAttachments,
    } = useEmailAttachments({ uploadFolder: templateUploadFolder });

    useEffect(() => {
        let mounted = true;

        setVariablesLoading(true);
        emailTemplateService
            .variables({
                templateType: form.templateType,
                triggerType: form.templateType === "AUTO_REPLY" && form.triggerContext
                    ? form.triggerContext
                    : undefined,
            })
            .then((variables) => {
                if (mounted) {
                    setTemplateVariables(variables);
                }
            })
            .catch(() => {
                if (mounted) {
                    setTemplateVariables([]);
                }
            })
            .finally(() => {
                if (mounted) {
                    setVariablesLoading(false);
                }
            });

        return () => {
            mounted = false;
        };
    }, [form.templateType, form.triggerContext]);

    const variableChips = useMemo<EmailTemplateVariable[]>(() => {
        if (templateVariables.length > 0) return templateVariables;

        return VARIABLE_CHIPS.map((key) => ({
            key,
            token: `{{${key}}}`,
            label: key,
            category: "General",
            example: SAMPLE_VARIABLES[key] ?? "",
        }));
    }, [templateVariables]);

    const previewVariables = useMemo(
        () =>
            variableChips.reduce<Record<string, string>>((acc, variable) => {
                acc[variable.key] = variable.example || SAMPLE_VARIABLES[variable.key] || variable.token;
                return acc;
            }, {}),
        [variableChips]
    );

    const handleSave = async () => {
        try {
            const prepared = await prepareHtmlAndUploadAttachments(form.bodyHtml || "");
            const persistedHtml = persistEditorImagesAsCid(prepared.htmlBody);
            const saved = await onSave({
                bodyHtml: persistedHtml,
                bodyText: getPlainTextFromHtml(persistedHtml),
                attachments: [
                    ...(form.attachments ?? []),
                    ...prepared.attachments,
                ],
            });
            if (saved) {
                clearAttachments();
            }
        } catch (error) {
            toast.error(
                error instanceof Error
                    ? error.message
                    : "Failed to prepare template attachments."
            );
        }
    };

    const removeSavedAttachment = (attachmentId: string) => {
        onFormChange({
            attachments: (form.attachments ?? []).filter((attachment) => {
                const currentId = attachment.id || attachment.storageKey || attachment.fileName;
                return currentId !== attachmentId;
            }),
        });
    };
    return (
        <div className="flex flex-col flex-1 overflow-hidden  animate-in slide-in-from-right-4 duration-200 border-l border-[#242838]">

            {/* Top accent bar */}
            <div
                className="h-[3px] w-full transition-colors duration-300"
            // style={{ backgroundColor: activeMeta.accent }}
            />

            {/* Ã¢â€â‚¬Ã¢â€â‚¬ Editor Header Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬ */}
            <div className="flex items-center justify-between px-5 py-3.5 border-b border-[#242838] bg-[#141824]">
                <div className="flex items-center gap-3">
                    <div className="flex items-center gap-2">
                        <div
                            className="w-7 h-7 rounded-lg flex items-center justify-center text-white shadow-sm"
                            style={{ backgroundColor: `${activeMeta.accent}25`, color: activeMeta.accent }}
                        >
                            <IconComponent className="w-4 h-4" />
                        </div>
                        <div>
                            <h3 className="text-sm font-semibold text-white leading-tight">
                                {selected ? selected.name : "New Email Template"}
                            </h3>
                            <p className="text-[10px] text-slate-400">
                                {selected ? `ID: ${selected.id.slice(0, 8)}â€¦` : "Create custom automated response"}
                            </p>
                        </div>
                    </div>

                    <span
                        className="rounded-full px-2.5 py-0.5 text-[10px] font-bold tracking-wide uppercase border border-white/10"
                        style={{ backgroundColor: `${activeMeta.accent}15`, color: activeMeta.accent }}
                    >
                        {activeMeta.label}
                    </span>
                </div>

                {/* Edit / Preview tab switcher + close button */}
                <div className="flex items-center gap-2">
                    <div className="flex rounded-xl border border-white/10 bg-[#0B0D14] p-1">
                        {(["edit", "preview"] as const).map((tab) => (
                            <button
                                key={tab}
                                onClick={() => onTabChange(tab)}
                                className={`flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-xs font-semibold transition-all ${editorTab === tab
                                    ? "bg-gradient-to-r from-[#F48A5B] to-[#FF7043] text-white shadow-[0_2px_8px_rgba(244,138,91,0.3)]"
                                    : "text-slate-400 hover:text-white hover:bg-white/5"
                                    }`}
                            >
                                {tab === "edit" ? (
                                    <Pencil className="w-3.5 h-3.5" />
                                ) : (
                                    <Eye className="w-3.5 h-3.5" />
                                )}
                                {tab === "edit" ? "Editor" : "Preview"}
                            </button>
                        ))}
                    </div>

                    <button
                        onClick={onClose}
                        className="p-1.5 rounded-lg text-slate-400 hover:text-white hover:bg-white/10 transition cursor-pointer"
                        title="Close editor"
                    >
                        <X className="w-4 h-4" />
                    </button>
                </div>
            </div>

            {/* Ã¢â€â‚¬Ã¢â€â‚¬ EDIT TAB Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬ */}
            {editorTab === "edit" && (
                <div className="flex-1 overflow-y-auto px-6 py-5 space-y-5">
                    {/* Row 1: Name + Type */}
                    <div className="grid grid-cols-2 gap-4">
                        <FormField
                            label="Template Name"
                            required
                            value={form.name}
                            onChange={(v) => onFormChange({ name: v })}
                            placeholder="e.g. Auto Reply - Support Inquiry"
                        />
                        <FormSelect
                            label="Template Type"
                            value={form.templateType}
                            options={Object.entries(TYPE_META).map(([k, v]) => ({
                                value: k,
                                label: v.label,
                            }))}
                            onChange={(v) => onFormChange({
                                templateType: v as EmailTemplateType,
                                triggerContext: v === "AUTO_REPLY" ? (form.triggerContext ?? "GENERAL") : null,
                            })}
                        />
                    </div>

                    {/* Trigger Context - only for AUTO_REPLY */}
                    {form.templateType === "AUTO_REPLY" && (
                        <div>
                            <label className="block mb-1.5 text-xs font-semibold text-slate-300">
                                Trigger Context
                                <span className="ml-1 font-normal text-slate-500">(template nay dung cho trigger nao)</span>
                            </label>
                            <div className="flex flex-wrap gap-1.5">
                                {TRIGGER_CONTEXT_OPTIONS.map((opt) => (
                                    <button
                                        key={opt.value}
                                        type="button"
                                        onClick={() => onFormChange({ triggerContext: opt.value })}
                                        className={[
                                            "rounded-lg border px-3 py-1.5 text-xs font-medium transition-all",
                                            form.triggerContext === opt.value
                                                ? "border-[#F48A5B]/60 bg-[#F48A5B]/15 text-[#F48A5B] shadow-[0_0_8px_rgba(244,138,91,0.2)]"
                                                : "border-white/10 bg-white/5 text-slate-400 hover:border-white/20 hover:text-slate-200",
                                        ].join(" ")}
                                    >
                                        {opt.label}
                                    </button>
                                ))}
                            </div>
                            <p className="mt-1.5 text-[10px] text-slate-500">
                                Chon "General" neu template co the dung cho nhieu loai trigger khac nhau.
                            </p>
                        </div>
                    )}

                    {/* Row 2: Language + Subject */}
                    <div className="grid grid-cols-2 gap-4">
                        <FormSelect
                            label="Language"
                            value={form.language || "en"}
                            options={LANGUAGES.map((l) => ({ value: l.code, label: l.label }))}
                            onChange={(v) => onFormChange({ language: v })}
                        />
                        <FormField
                            label="Subject Line"
                            required
                            value={form.subject}
                            onChange={(v) => onFormChange({ subject: v })}
                            placeholder="Subject line with {{variables}}"
                        />
                    </div>

                    {/* Description */}
                    <div>
                        <label className="block mb-1.5 text-xs font-semibold text-slate-300">
                            Description{" "}
                            <span className="font-normal text-slate-500">(optional internal notes)</span>
                        </label>
                        <input
                            value={form.description || ""}
                            onChange={(e) => onFormChange({ description: e.target.value })}
                                                        placeholder="Describe when and how this email template is triggered..."
                            className="w-full rounded-xl border border-white/10 bg-[#0B0D14] px-3.5 py-2.5 text-xs text-white placeholder:text-slate-500 outline-none focus:border-[#73747a]/50 focus:ring-1 focus:ring-[#73747a]/20 transition"
                        />
                    </div>

                    {/* HTML Body */}
                    <div>
                        <div className="flex items-center justify-between mb-2">
                            <label className="text-xs font-semibold text-slate-300 flex items-center gap-1.5">
                                HTML Body Content
                            </label>
                            <span className="text-[10px] text-slate-400 flex items-center gap-1">
                                Click chip to insert variable
                            </span>
                        </div>

                        {/* Click-to-insert variable chips */}
                        <div className="flex flex-wrap gap-1.5 mb-2.5 p-2 rounded-xl bg-[#0B0D14]/80 border border-white/5">
                            {variablesLoading && (
                                <span className="px-2 py-1 text-[11px] text-slate-500">
                                    Loading variables...
                                </span>
                            )}
                            {variableChips.map((variable) => (
                                <button
                                    key={variable.key}
                                    type="button"
                                    onClick={() =>
                                        setInsertVariable((current) => ({
                                            text: variable.token,
                                            key: current.key + 1,
                                        }))
                                    }
                                    title={`${variable.label}${variable.description ? ` - ${variable.description}` : ""}`}
                                    className="rounded-md bg-[#181C2B] border border-[#2D3348] px-2 py-1 text-[11px] font-mono  hover:bg-[#2D3348]/10 hover:border-[rgb(118,120,130)]/50 transition-all active:scale-95 cursor-pointer shadow-sm"
                                >
                                    {variable.token}
                                </button>
                            ))}
                        </div>

                        <EmailRichEditor
                            initialContent={editorInitialContent}
                            onChange={(html) =>
                                onFormChange({
                                    bodyHtml: html,
                                    bodyText: getPlainTextFromHtml(html),
                                })
                            }
                            onImageFile={addPendingImage}
                            resetKey={editorResetKey}
                            insertText={insertVariable.text}
                            insertTextKey={insertVariable.key}
                            placeholder="Write your email template..."
                            editorAreaClassName="min-h-[300px] max-h-[460px]"
                        />
                        <input
                            ref={fileInputRef}
                            type="file"
                            multiple
                            hidden
                            onChange={(event) => {
                                const files = Array.from(event.target.files || []);

                                try {
                                    const count = addFiles(files);
                                    toast.success(`Added ${count} file(s).`);
                                } catch (error) {
                                    toast.error(error instanceof Error ? error.message : "Invalid file.");
                                } finally {
                                    event.target.value = "";
                                }
                            }}
                        />

                        <div className="mt-3 flex items-center gap-3">
                            <button
                                type="button"
                                onClick={() => fileInputRef.current?.click()}
                                disabled={uploading}
                                className="inline-flex items-center gap-2 rounded-lg border border-white/10 px-3 py-1.5 text-xs text-slate-300 hover:text-white hover:bg-white/5 disabled:opacity-50"
                            >
                                <Paperclip className="h-3.5 w-3.5" />
                                {uploading ? "Uploading..." : "Attach file"}
                            </button>
                            {savedFileAttachments.length > 0 && (
                                <span className="text-[11px] text-slate-500">
                                    {savedFileAttachments.length} saved attachment(s)
                                </span>
                            )}
                        </div>

                        <SavedTemplateAttachmentList
                            attachments={form.attachments}
                            onRemove={removeSavedAttachment}
                        />

                        <EmailAttachmentList
                            attachments={attachments}
                            onRemove={removeAttachment}
                        />
                    </div>
                </div>
            )}

            {/* Ã¢â€â‚¬Ã¢â€â‚¬ PREVIEW TAB Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬ */}
            {editorTab === "preview" && (
                <div className="flex-1 overflow-y-auto px-6 py-5">
                    {/* Sample-data badge */}
                    <div className="flex items-center gap-2 mb-4 p-2.5 rounded-xl bg-sky-500/10 border border-sky-500/20">
                        <span className="text-sky-300 font-semibold text-xs flex items-center gap-1.5">
                            <Sparkles className="w-3.5 h-3.5 text-sky-400" /> Live Dynamic Data Preview
                        </span>
                        <span className="text-[11px] text-slate-400">
                            Variables replace sample placeholders
                        </span>
                    </div>

                    {/* Subject row */}
                    <div className="rounded-xl border border-white/10 bg-[#0B0D14] px-4 py-3 mb-4 shadow-inner">
                        <span className="text-[10px] text-slate-400 uppercase tracking-wider font-semibold">
                            Subject Line Output
                        </span>
                        <p className="mt-1 text-sm font-semibold text-white">
                            {interpolate(form.subject, previewVariables) || (
                                <span className="text-slate-500 italic">No subject provided</span>
                            )}
                        </p>
                    </div>

                    {/* Email browser/client mock + rendered HTML */}
                    <div className="rounded-xl border border-white/10 overflow-hidden shadow-2xl bg-white">
                        <div className="bg-[#181C2B] px-4 py-2.5 border-b border-white/10 flex items-center justify-between">
                            <div className="flex gap-1.5">
                                <span className="w-2.5 h-2.5 rounded-full bg-rose-500/70" />
                                <span className="w-2.5 h-2.5 rounded-full bg-amber-500/70" />
                                <span className="w-2.5 h-2.5 rounded-full bg-emerald-500/70" />
                            </div>
                            <span className="text-[11px] text-slate-300 font-mono">
                                HTML Rendered Container
                            </span>
                            <div className="w-8" />
                        </div>
                        <div className="p-6 bg-white min-h-[220px]">
                            {previewHtml ? (
                                <div
                                    className="prose prose-sm max-w-none text-slate-800"
                                    style={{
                                        fontFamily: "Inter, system-ui, sans-serif",
                                        fontSize: "14px",
                                        lineHeight: "1.6",
                                    }}
                                    dangerouslySetInnerHTML={{
                                        __html: interpolate(previewHtml, previewVariables),
                                    }}
                                />
                            ) : (
                                <p className="text-slate-400 italic text-sm text-center py-8">
                                    No HTML body content written yet.
                                </p>
                            )}
                        </div>
                    </div>
                </div>
            )}

            {/* Ã¢â€â‚¬Ã¢â€â‚¬ Action Bar Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬Ã¢â€â‚¬ */}
            <div className="flex items-center justify-between px-6 py-4 border-t border-[#242838] bg-[#0E1018]">
                {/* Left: Save + Cancel */}
                <div className="flex items-center gap-3">
                    <button
                        onClick={handleSave}
                        disabled={loading || uploading}
                        className="flex items-center gap-2 rounded-xl bg-gradient-to-r from-[#F48A5B] to-[#FF7043] px-5 py-2.5 text-xs font-bold text-white shadow-[0_2px_12px_rgba(244,138,91,0.3)] transition-all hover:from-[#e07a4a] hover:to-[#f46030] hover:shadow-[0_4px_16px_rgba(244,138,91,0.4)] disabled:opacity-50 disabled:cursor-not-allowed active:scale-95 cursor-pointer"
                    >
                        {(loading || uploading) && <Loader2 className="w-3 h-3 animate-spin" />}
                        {loading || uploading ? "Saving Template..." : "Save Template"}
                    </button>

                    <button
                        onClick={onClose}
                        className="rounded-xl border border-white/10 px-4 py-2.5 text-xs font-semibold text-slate-300 transition hover:bg-white/5 hover:text-white cursor-pointer"
                    >
                        Cancel
                    </button>
                </div>

                {/* Right: Toggle status + Delete */}
                {selected && (
                    <div className="flex items-center gap-2">
                        <button
                            onClick={() => onToggle(selected)}
                            disabled={togglingId === selected.id}
                            className={`flex items-center gap-1.5 rounded-xl border px-3 py-2 text-xs font-semibold transition-all cursor-pointer active:scale-95
                                ${form.active
                                    ? "border-emerald-500/30 bg-emerald-500/10 text-emerald-400 hover:bg-emerald-500/20 shadow-[0_0_12px_rgba(16,185,129,0.15)]"
                                    : "border-slate-700 bg-slate-800/40 text-slate-400 hover:bg-slate-800"
                                }`}
                        >
                            {togglingId === selected.id ? (
                                <Loader2 className="w-3 h-3 animate-spin" />
                            ) : form.active ? (
                                <Power className="w-3 h-3 text-emerald-400" />
                            ) : (
                                <PowerOff className="w-3 h-3 text-slate-400" />
                            )}
                            {form.active ? "Active" : "Inactive"}
                        </button>

                        <button
                            onClick={() => onDelete(selected)}
                            className="flex items-center gap-1.5 rounded-xl border border-rose-500/20 bg-rose-500/10 px-3 py-2 text-xs font-semibold text-rose-400 transition-all hover:bg-rose-500/20 active:scale-95 cursor-pointer"
                        >
                            <Trash2 className="w-3 h-3" />
                            Delete
                        </button>
                    </div>
                )}
            </div>
        </div>
    );
}
