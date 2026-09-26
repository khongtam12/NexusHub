import type { EmailTemplate, EmailTemplatePayload, EmailTemplateType } from "@/services/email-template.service";

export type EditorTab = "edit" | "preview";

export type ActiveTypeFilter = "ALL" | EmailTemplateType;

export type ActiveStatusFilter = "ALL" | "ACTIVE" | "INACTIVE";

export interface TemplatesPanelProps {
    tenantId: string;
    currentUserId?: string;
}

export interface TemplateCardProps {
    template: EmailTemplate;
    isSelected: boolean;
    compact: boolean;
    togglingId: string | null;
    onEdit: () => void;
    onToggle: () => void;
    onDelete: () => void;
}

export interface TemplateListPanelProps {
    templates: EmailTemplate[];
    loadingTemplates: boolean;
    loadingMoreTemplates: boolean;
    search: string;
    filtered: EmailTemplate[];
    activeType: ActiveTypeFilter;
    activeStatus: ActiveStatusFilter;
    totalItems: number;
    hasNext: boolean;
    selectedId: string | undefined;
    showEditor: boolean;
    togglingId: string | null;
    onSearchChange: (v: string) => void;
    onTypeChange: (type: ActiveTypeFilter) => void;
    onStatusChange: (status: ActiveStatusFilter) => void;
    onLoadMore: () => void;
    onEdit: (t: EmailTemplate) => void;
    onToggle: (t: EmailTemplate) => void;
    onDelete: (t: EmailTemplate) => void;
    onCreate: () => void;
}

export interface TemplateEditorProps {
    selected: EmailTemplate | null;
    form: EmailTemplatePayload;
    editorTab: EditorTab;
    editorResetKey: number;
    loading: boolean;
    togglingId: string | null;
    onTabChange: (tab: EditorTab) => void;
    onFormChange: (patch: Partial<EmailTemplatePayload>) => void;
    onSave: (patch?: Partial<EmailTemplatePayload>) => boolean | Promise<boolean>;
    onClose: () => void;
    onToggle: (t: EmailTemplate) => void;
    onDelete: (t: EmailTemplate) => void;
}

export interface DeleteConfirmModalProps {
    templateName: string;
    onConfirm: () => Promise<void>;
    onCancel: () => void;
}

export interface TemplateEmptyStateProps {
    hasSearch: boolean;
    hasTypeFilter: boolean;
    compact: boolean;
    onClear: () => void;
    onClearType: () => void;
    onCreate: () => void;
}
