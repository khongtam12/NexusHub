import { apiClient } from "./api";

export type EmailTemplateType =
    | "AUTO_REPLY"
    | "MANUAL_REPLY"
    | "CUSTOM";

export type AutoReplyTriggerContext =
    | "GENERAL"
    | "ALWAYS"
    | "FIRST_MESSAGE_ONLY"
    | "OUTSIDE_OFFICE_HOURS"
    | "HOLIDAY"
    | "CUSTOM_RULE";

export interface EmailTemplateVariablesSchema {
    variables: string[];
    [key: string]: unknown;
}

export interface EmailTemplateVariable {
    key: string;
    token: string;
    label: string;
    category: string;
    description?: string;
    example?: string;
    required?: boolean;
    templateTypes?: EmailTemplateType[];
    triggerTypes?: string[];
    scopeTypes?: string[];
}

export interface EmailTemplate {
    id: string;
    tenantId: string;
    name: string;
    description?: string;
    templateType: EmailTemplateType;
    triggerContext?: AutoReplyTriggerContext | null;
    language?: string;
    subject: string;
    bodyHtml?: string;
    bodyText?: string;
    variablesSchema?: EmailTemplateVariablesSchema;
    active: boolean;
    attachments?: EmailTemplateAttachment[];
    createdAt?: string;
    updatedAt?: string;
}

export interface PageResponse<T> {
    items: T[];
    totalItems: number;
    page: number;
    size: number;
    totalPages: number;
    hasNext: boolean;
    hasPrevious: boolean;
}

export interface EmailTemplateStats {
    inactive: number;
    active: number;
    total: number;
    byType: Record<EmailTemplateType, number>;
}

export interface EmailTemplateFilter {
    tenantId: string;
    templateType?: EmailTemplateType | "";
    triggerContext?: AutoReplyTriggerContext | "";
    active?: boolean | "";
    search?: string;
    page: number;
    size: number;
}

export interface EmailTemplatePayload {
    tenantId: string;
    name: string;
    description?: string;
    templateType: EmailTemplateType;
    triggerContext?: AutoReplyTriggerContext | null;
    language?: string;
    subject: string;
    bodyHtml?: string;
    bodyText?: string;
    variablesSchema?: EmailTemplateVariablesSchema;
    active?: boolean;
    actorId?: string;
    attachments?: EmailTemplateAttachment[];
}

export interface EmailTemplatePreviewPayload {
    subject: string;
    bodyHtml?: string;
    bodyText?: string;
    variables: Record<string, string>;
}

export interface EmailTemplateAttachment {
    id?: string;
    fileName: string;
    mimeType: string;
    fileSize: number;
    storageKey: string;
    fileUrl?: string;
    contentId?: string;
    inline: boolean;
}

function unwrapApiData<T>(responseData: unknown): T | undefined {
    if (
        responseData &&
        typeof responseData === "object" &&
        "data" in responseData
    ) {
        return (responseData as { data?: T }).data;
    }

    return responseData as T | undefined;
}

function emptyPage<T>(
    page: number,
    size: number
): PageResponse<T> {
    return {
        items: [],
        totalItems: 0,
        page,
        size,
        totalPages: 0,
        hasNext: false,
        hasPrevious: false,
    };
}

export const emailTemplateService = {
    async stats(tenantId: string): Promise<EmailTemplateStats> {
        const response = await apiClient.get(
            `/email/templates/stats?tenantId=${encodeURIComponent(tenantId)}`
        );
        return unwrapApiData<EmailTemplateStats>(response.data) ?? {
            inactive: 0,
            active: 0,
            total: 0,
            byType: {
                AUTO_REPLY: 0,
                MANUAL_REPLY: 0,
                CUSTOM: 0,
            },
        };
    },

    async listPage(filter: EmailTemplateFilter): Promise<PageResponse<EmailTemplate>> {
        const params = new URLSearchParams({
            tenantId: filter.tenantId,
            search: filter.search ?? "",
            page: String(filter.page),
            size: String(filter.size),
        });

        if (filter.templateType) {
            params.set("templateType", filter.templateType);
        }

        if (filter.triggerContext) {
            params.set("triggerContext", filter.triggerContext);
        }

        if (filter.active !== "") {
            params.set("active", String(filter.active));
        }

        const response = await apiClient.get(`/email/templates?${params.toString()}`);
        const page = unwrapApiData<PageResponse<EmailTemplate>>(response.data);

        return page?.items ? page : emptyPage<EmailTemplate>(filter.page, filter.size);
    },

    async create(payload: EmailTemplatePayload): Promise<EmailTemplate> {
        const response = await apiClient.post("/email/templates", payload);
        return unwrapApiData<EmailTemplate>(response.data) as EmailTemplate;
    },

    async update(id: string, payload: EmailTemplatePayload): Promise<EmailTemplate> {
        const response = await apiClient.put(`/email/templates/${id}`, payload);
        return unwrapApiData<EmailTemplate>(response.data) as EmailTemplate;
    },

    async remove(id: string, tenantId: string): Promise<void> {
        await apiClient.delete(`/email/templates/${id}?tenantId=${tenantId}`);
    },

    async toggle(id: string, tenantId: string, active: boolean): Promise<EmailTemplate> {
        const response = await apiClient.patch(
            `/email/templates/${id}/toggle?tenantId=${tenantId}&active=${active}`
        );
        return unwrapApiData<EmailTemplate>(response.data) as EmailTemplate;
    },

    /**
     * Lấy danh sách template phù hợp để chọn khi tạo / sửa Auto Reply Rule.
     * Server tự sắp xếp: exact triggerContext match trước, GENERAL sau.
     */
    async forRule(params: {
        tenantId: string;
        triggerContext?: AutoReplyTriggerContext | null;
    }): Promise<EmailTemplate[]> {
        const query = new URLSearchParams({ tenantId: params.tenantId });
        if (params.triggerContext) {
            query.set("triggerContext", params.triggerContext);
        }
        const response = await apiClient.get(`/email/templates/for-rule?${query.toString()}`);
        return unwrapApiData<EmailTemplate[]>(response.data) ?? [];
    },

    async preview(payload: EmailTemplatePreviewPayload) {
        const response = await apiClient.post("/email/templates/preview", payload);
        return unwrapApiData(response.data);
    },

    async variables(filter?: {
        templateType?: EmailTemplateType;
        triggerType?: string;
        scopeType?: string;
    }): Promise<EmailTemplateVariable[]> {
        const params = new URLSearchParams();

        if (filter?.templateType) {
            params.set("templateType", filter.templateType);
        }

        if (filter?.triggerType) {
            params.set("triggerType", filter.triggerType);
        }

        if (filter?.scopeType) {
            params.set("scopeType", filter.scopeType);
        }

        const query = params.toString();
        const response = await apiClient.get(
            `/email/templates/variables${query ? `?${query}` : ""}`
        );

        return unwrapApiData<EmailTemplateVariable[]>(response.data) ?? [];
    },
};
