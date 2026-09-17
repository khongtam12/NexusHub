import { apiClient } from "./api";

export type EmailTemplateType =
    | "AUTO_REPLY"
    | "MANUAL_REPLY"
    | "CLOSED_CONVERSATION"
    | "HOLIDAY"
    | "HIGH_VOLUME"
    | "CUSTOM";

export interface EmailTemplateVariablesSchema {
    variables: string[];
    [key: string]: unknown;
}

export interface EmailTemplate {
    id: string;
    tenantId: string;
    name: string;
    description?: string;
    templateType: EmailTemplateType;
    language?: string;
    subject: string;
    bodyHtml?: string;
    bodyText?: string;
    variablesSchema?: EmailTemplateVariablesSchema;
    active: boolean;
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
    language?: string;
    subject: string;
    bodyHtml?: string;
    bodyText?: string;
    variablesSchema?: EmailTemplateVariablesSchema;
    active?: boolean;
    actorId?: string;
}

export interface EmailTemplatePreviewPayload {
    subject: string;
    bodyHtml?: string;
    bodyText?: string;
    variables: Record<string, string>;
}

export const emailTemplateService = {
    async stats(tenantId: string): Promise<EmailTemplateStats> {
        const response = await apiClient.get(
            `/email/templates/stats?tenantId=${encodeURIComponent(tenantId)}`
        );
        return response.data?.data;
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

        if (filter.active !== "") {
            params.set("active", String(filter.active));
        }

        const response = await apiClient.get(`/email/templates?${params.toString()}`);
        return response.data?.data;
    },

    async create(payload: EmailTemplatePayload): Promise<EmailTemplate> {
        const response = await apiClient.post("/email/templates", payload);
        return response.data?.data;
    },

    async update(id: string, payload: EmailTemplatePayload): Promise<EmailTemplate> {
        const response = await apiClient.put(`/email/templates/${id}`, payload);
        return response.data?.data;
    },

    async toggle(id: string, tenantId: string, active: boolean): Promise<EmailTemplate> {
        const response = await apiClient.patch(
            `/email/templates/${id}/toggle?tenantId=${tenantId}&active=${active}`
        );
        return response.data?.data;
    },

    async preview(payload: EmailTemplatePreviewPayload) {
        const response = await apiClient.post("/email/templates/preview", payload);
        return response.data?.data;
    },
};
