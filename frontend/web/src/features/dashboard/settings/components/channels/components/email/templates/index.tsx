"use client";

import { useCallback, useEffect, useState } from "react";
import {
    EmailTemplate,
    EmailTemplatePayload,
    EmailTemplateType,
    emailTemplateService,
} from "@/services/email-template.service";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { TemplateListPanel } from "./TemplateListPanel";
import { TemplateEditor } from "./TemplateEditor";
import { DeleteConfirmModal } from "./DeleteConfirmModal";
import { DEFAULT_TEMPLATE } from "./constants";
import type { ActiveStatusFilter, ActiveTypeFilter, EditorTab } from "./types";

type Props = { tenantId: string; currentUserId?: string };

const buildVariablesSchema = (template: EmailTemplatePayload) => {
    const source = [
        template.subject,
        template.bodyHtml,
        template.bodyText,
    ].filter(Boolean).join("\n");

    const variables = Array.from(
        new Set(
            [...source.matchAll(/\{\{\s*([a-zA-Z_][a-zA-Z0-9_]*)\s*\}\}/g)]
                .map((match) => match[1])
        )
    );

    return {
        ...(template.variablesSchema ?? {}),
        variables,
    };
};

export function EmailTemplatesPanel({ tenantId, currentUserId }: Props) {
    const [templates, setTemplates] = useState<EmailTemplate[]>([]);
    const [loadingTemplates, setLoadingTemplates] = useState(false);
    const [loadingMoreTemplates, setLoadingMoreTemplates] = useState(false);
    const [templatePage, setTemplatePage] = useState({
        totalItems: 0,
        page: 0,
        size: 15,
        totalPages: 0,
        hasNext: false,
        hasPrevious: false,
    });

    const [search, setSearch] = useState("");
    const [activeType, setActiveType] = useState<ActiveTypeFilter>("ALL");
    const [activeStatus, setActiveStatus] = useState<ActiveStatusFilter>("ALL");

    const [selected, setSelected] = useState<EmailTemplate | null>(null);
    const [showEditor, setShowEditor] = useState(false);
    const [editorTab, setEditorTab] = useState<EditorTab>("edit");
    const [editorResetKey, setEditorResetKey] = useState(0);
    const [form, setForm] = useState<EmailTemplatePayload>({
        ...DEFAULT_TEMPLATE,
        tenantId,
    });
    const [saving, setSaving] = useState(false);
    const [togglingId, setTogglingId] = useState<string | null>(null);

    const [deleteTarget, setDeleteTarget] = useState<EmailTemplate | null>(null);

    const loadTemplates = useCallback(async (page = 0) => {
        const isLoadMore = page > 0;
        try {
            if (isLoadMore) {
                setLoadingMoreTemplates(true);
            } else {
                setLoadingTemplates(true);
            }
            const active =
                activeStatus === "ACTIVE"
                    ? true
                    : activeStatus === "INACTIVE"
                        ? false
                        : "";
            const result = await emailTemplateService.listPage({
                tenantId,
                templateType: activeType !== "ALL" ? activeType : "",
                search,
                page,
                size: 10,
                active,
            });
            setTemplates((prev) => {
                const nextItems = result?.items ?? [];
                if (!isLoadMore) return nextItems;

                const merged = new Map(prev.map((template) => [template.id, template]));
                nextItems.forEach((template) => merged.set(template.id, template));
                return Array.from(merged.values());
            });
            setTemplatePage({
                totalItems: result.totalItems ?? 0,
                page: result.page ?? page,
                size: result.size ?? templatePage.size,
                totalPages: result.totalPages ?? 0,
                hasNext: Boolean(result.hasNext),
                hasPrevious: Boolean(result.hasPrevious),
            });
        } catch {
            toast.error("Failed to load email templates.");
        } finally {
            if (isLoadMore) {
                setLoadingMoreTemplates(false);
            } else {
                setLoadingTemplates(false);
            }
        }
    }, [activeStatus, activeType, search, templatePage.size, tenantId]);

    const handleLoadMoreTemplates = useCallback(() => {
        if (loadingTemplates || loadingMoreTemplates || !templatePage.hasNext) return;
        loadTemplates(templatePage.page + 1);
    }, [
        loadTemplates,
        loadingMoreTemplates,
        loadingTemplates,
        templatePage.hasNext,
        templatePage.page,
    ]);

    useEffect(() => {
        const timeoutId = window.setTimeout(() => {
            loadTemplates();
        }, 250);

        return () => window.clearTimeout(timeoutId);
    }, [loadTemplates]);

    const resetEditorForm = () => {
        setSelected(null);
        setForm({
            ...DEFAULT_TEMPLATE,
            tenantId,
            name: "",
            description: "",
            subject: "",
            bodyHtml: "",
            bodyText: "",
            variablesSchema: { variables: [] },
            attachments: [],
            active: true,
            actorId: currentUserId,
            templateType:
                activeType !== "ALL" ? (activeType as EmailTemplateType) : "AUTO_REPLY",
            triggerContext: "GENERAL",
        });
        setEditorTab("edit");
        setEditorResetKey((key) => key + 1);
    };

    /* ── Open editor for an existing template ─────────────────────── */
    const handleEdit = (template: EmailTemplate) => {
        setSelected(template);
        setForm({
            tenantId,
            name: template.name,
            description: template.description ?? "",
            templateType: template.templateType,
            triggerContext: template.triggerContext ?? (template.templateType === "AUTO_REPLY" ? "GENERAL" : null),
            language: template.language ?? "en",
            subject: template.subject,
            bodyHtml: template.bodyHtml ?? "",
            bodyText: template.bodyText ?? "",
            variablesSchema: template.variablesSchema ?? { variables: [] },
            attachments: template.attachments ?? [],
            active: template.active,
            actorId: currentUserId,
        });
        setEditorTab("edit");
        setEditorResetKey((key) => key + 1);
        setShowEditor(true);
    };

    /* ── Open editor for a new template ──────────────────────────────*/
    const handleCreate = () => {
        resetEditorForm();
        setShowEditor(true);
    };

    /* ── Close editor ─────────────────────────────────────────────── */
    const handleClose = () => {
        setShowEditor(false);
        setSelected(null);
    };

    /* ── Save (create or update) ──────────────────────────────────── */
    const handleSave = async (patch?: Partial<EmailTemplatePayload>) => {
        const nextForm = { ...form, ...patch };
        if (!nextForm.name.trim()) { toast.error("Template name is required."); return false; }
        if (!nextForm.subject.trim()) { toast.error("Subject is required."); return false; }
        const payload: EmailTemplatePayload = {
            ...nextForm,
            tenantId,
            name: nextForm.name.trim(),
            description: nextForm.description ?? "",
            language: nextForm.language || "en",
            subject: nextForm.subject.trim(),
            bodyHtml: nextForm.bodyHtml ?? "",
            bodyText: nextForm.bodyText ?? "",
            variablesSchema: buildVariablesSchema(nextForm),
            active: nextForm.active ?? true,
            actorId: currentUserId,
            attachments: nextForm.attachments ?? [],
            triggerContext: nextForm.templateType === "AUTO_REPLY" ? (nextForm.triggerContext ?? "GENERAL") : null,
        };

        try {
            setSaving(true);
            if (selected) {
                const updated = await emailTemplateService.update(selected.id, payload);
                setTemplates((prev) =>
                    prev.map((t) => (t.id === updated.id ? updated : t))
                );
                toast.success("Template updated.");
                resetEditorForm();
                return true;
            } else {
                const created = await emailTemplateService.create(payload);
                setTemplates((prev) => [created, ...prev]);
                toast.success("Template created.");
                resetEditorForm();
                return true;
            }
        } catch (error) {
            console.error("[EmailTemplatesPanel] save failed", error);
            toast.error("Failed to save template.");
            return false;
        } finally {
            setSaving(false);
        }
    };

    /* ── Toggle active/inactive ───────────────────────────────────── */
    const handleToggle = async (template: EmailTemplate) => {
        try {
            setTogglingId(template.id);
            const updated = await emailTemplateService.toggle(
                template.id,
                tenantId,
                !template.active
            );
            setTemplates((prev) =>
                prev.map((t) => (t.id === updated.id ? updated : t))
            );
            if (selected?.id === updated.id) {
                setSelected(updated);
                setForm((f) => ({ ...f, active: updated.active }));
            }
            toast.success(
                updated.active ? "Template enabled." : "Template disabled."
            );
        } catch {
            toast.error("Failed to toggle template.");
        } finally {
            setTogglingId(null);
        }
    };

    /* ── Delete ──────────────────────────────────────────────────── */
    const handleDeleteConfirm = async () => {
        if (!deleteTarget) return;
        try {
            await emailTemplateService.remove(deleteTarget.id, tenantId);
            setTemplates((prev) => prev.filter((t) => t.id !== deleteTarget.id));
            if (selected?.id === deleteTarget.id) handleClose();
            toast.success("Template deleted.");
            setDeleteTarget(null);
        } catch (error) {
            toast.error(error instanceof ApiError ? error.message : "Failed to delete template.");
        }
    };

    /* ── Render ──────────────────────────────────────────────────── */
    return (
        <div
            className={`flex overflow-hidden ${
                showEditor ? "h-[700px] max-h-[78vh]" : ""
            }`}
        >
            {/* Left: template list/grid */}
            <TemplateListPanel
                templates={templates}
                loadingTemplates={loadingTemplates}
                loadingMoreTemplates={loadingMoreTemplates}
                search={search}
                filtered={templates}
                activeType={activeType}
                activeStatus={activeStatus}
                totalItems={templatePage.totalItems}
                hasNext={templatePage.hasNext}
                selectedId={selected?.id}
                showEditor={showEditor}
                togglingId={togglingId}
                onSearchChange={setSearch}
                onTypeChange={setActiveType}
                onStatusChange={setActiveStatus}
                onLoadMore={handleLoadMoreTemplates}
                onEdit={handleEdit}
                onToggle={handleToggle}
                onDelete={(t) => setDeleteTarget(t)}
                onCreate={handleCreate}
            />

            {/* Right: editor panel (slides in) */}
            {showEditor && (
                <TemplateEditor
                    selected={selected}
                    form={form}
                    editorTab={editorTab}
                    editorResetKey={editorResetKey}
                    loading={saving}
                    togglingId={togglingId}
                    onTabChange={setEditorTab}
                    onFormChange={(patch) => setForm((f) => ({ ...f, ...patch }))}
                    onSave={handleSave}
                    onClose={handleClose}
                    onToggle={handleToggle}
                    onDelete={(t) => setDeleteTarget(t)}
                />
            )}

            {/* Delete confirm modal */}
            {deleteTarget && (
                <DeleteConfirmModal
                    templateName={deleteTarget.name}
                    onConfirm={handleDeleteConfirm}
                    onCancel={() => setDeleteTarget(null)}
                />
            )}
        </div>
    );
}
