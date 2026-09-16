"use client";

import { useCallback, useEffect, useState } from "react";
import {
    EmailTemplate,
    EmailTemplatePayload,
    EmailTemplateType,
    emailTemplateService,
} from "@/services/email-template.service";
import { toast } from "@/components/ui/toast";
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

    const loadTemplates = useCallback(async () => {
        try {
            setLoadingTemplates(true);
            const result = await emailTemplateService.listPage({
                tenantId,
                page: 0,
                size: 200,
                active: "",
            });
            setTemplates(result.items);
        } catch {
            toast.error("Failed to load email templates.");
        } finally {
            setLoadingTemplates(false);
        }
    }, [tenantId]);

    useEffect(() => {
        loadTemplates();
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
            active: true,
            actorId: currentUserId,
            templateType:
                activeType !== "ALL" ? (activeType as EmailTemplateType) : "AUTO_REPLY",
        });
        setEditorTab("edit");
        setEditorResetKey((key) => key + 1);
    };

    /* ── Derived: filtered list ────────────────────────────────────── */
    const filtered = templates.filter((t) => {
        const matchType = activeType === "ALL" || t.templateType === activeType;
        const matchStatus = activeStatus === "ALL" ||
            (activeStatus === "ACTIVE" && t.active) ||
            (activeStatus === "INACTIVE" && !t.active);
        const q = search.toLowerCase();
        const matchSearch =
            !q ||
            t.name.toLowerCase().includes(q) ||
            t.subject.toLowerCase().includes(q) ||
            (t.description ?? "").toLowerCase().includes(q);
        return matchType && matchStatus && matchSearch;
    });

    /* ── Open editor for an existing template ─────────────────────── */
    const handleEdit = (template: EmailTemplate) => {
        setSelected(template);
        setForm({
            tenantId,
            name: template.name,
            description: template.description ?? "",
            templateType: template.templateType,
            language: template.language ?? "en",
            subject: template.subject,
            bodyHtml: template.bodyHtml ?? "",
            bodyText: template.bodyText ?? "",
            variablesSchema: template.variablesSchema ?? { variables: [] },
            active: template.active,
            actorId: currentUserId,
        });
        setEditorTab("edit");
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
    const handleSave = async () => {
        if (!form.name.trim()) { toast.error("Template name is required."); return; }
        if (!form.subject.trim()) { toast.error("Subject is required."); return; }
        const payload: EmailTemplatePayload = {
            ...form,
            tenantId,
            name: form.name.trim(),
            description: form.description ?? "",
            language: form.language || "en",
            subject: form.subject.trim(),
            bodyHtml: form.bodyHtml ?? "",
            bodyText: form.bodyText ?? "",
            variablesSchema: buildVariablesSchema(form),
            active: form.active ?? true,
            actorId: currentUserId,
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
            } else {
                const created = await emailTemplateService.create(payload);
                setTemplates((prev) => [created, ...prev]);
                toast.success("Template created.");
                resetEditorForm();
            }
        } catch (error) {
            console.error("[EmailTemplatesPanel] save failed", error);
            toast.error("Failed to save template.");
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
        // TODO: wire up real delete API when available
        // For now: just remove from local state
        setTemplates((prev) => prev.filter((t) => t.id !== deleteTarget.id));
        if (selected?.id === deleteTarget.id) handleClose();
        toast.success("Template removed.");
        setDeleteTarget(null);
    };

    /* ── Render ──────────────────────────────────────────────────── */
    return (
        <div className="flex h-full overflow-hidden  border border-[#2A2D37] ">
            {/* Left: template list/grid */}
            <TemplateListPanel
                templates={templates}
                loadingTemplates={loadingTemplates}
                search={search}
                filtered={filtered}
                activeType={activeType}
                activeStatus={activeStatus}
                selectedId={selected?.id}
                showEditor={showEditor}
                togglingId={togglingId}
                onSearchChange={setSearch}
                onTypeChange={setActiveType}
                onStatusChange={setActiveStatus}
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
