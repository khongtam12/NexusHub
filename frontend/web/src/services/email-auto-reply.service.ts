import { apiClient } from "./api";
import type { EmailTemplateType } from "./email-template.service";

export type AutoReplyScopeType = "WORKSPACE" | "INBOX" | "CHANNEL";
export type AutoReplyTriggerType =
    | "ALWAYS"
    | "FIRST_MESSAGE_ONLY"
    | "OUTSIDE_OFFICE_HOURS"
    | "HOLIDAY"
    | "CUSTOM_RULE";

export type AutoReplySendPolicy =
    | "ONCE_PER_CONVERSATION"
    | "ONCE_PER_CUSTOMER_PER_DAY"
    | "COOLDOWN"
    | "EVERY_INBOUND";

export interface EmailAutoReplyRule {
    id: string;
    tenantId: string;
    name: string;
    enabled: boolean;
    priority: number;
    scopeType: AutoReplyScopeType;
    inboxId?: string;
    inboxName?: string;
    channelId?: string;
    triggerType: AutoReplyTriggerType;
    templateId: string;
    templateName: string;
    sendPolicy: AutoReplySendPolicy;
    cooldownMinutes?: number;
    conditions?: Record<string, unknown>;
    createdAt?: string;
    updatedAt?: string;
}

export interface EmailAutoReplyRulePayload {
    tenantId: string;
    name: string;
    enabled?: boolean;
    priority?: number;
    scopeType: AutoReplyScopeType;
    inboxId?: string;
    channelId?: string;
    triggerType: AutoReplyTriggerType;
    templateId: string;
    sendPolicy: AutoReplySendPolicy;
    cooldownMinutes?: number;
    conditions?: Record<string, unknown>;
}

export interface EmailAutoReplyRulePage {
    items: EmailAutoReplyRule[];
    totalItems: number;
    page: number;
    size: number;
    totalPages: number;
    hasNext: boolean;
    hasPrevious: boolean;
}

export interface EmailAutoReplyRuleFilter {
    tenantId: string;
    search?: string;
    enabled?: boolean | "";
    page?: number;
    size?: number;
}

const emptyRulePage = (page = 0, size = 20): EmailAutoReplyRulePage => ({
    items: [],
    totalItems: 0,
    page,
    size,
    totalPages: 0,
    hasNext: false,
    hasPrevious: false,
});

const normalizeRulePage = (
    payload: unknown,
    fallbackPage: number,
    fallbackSize: number
): EmailAutoReplyRulePage => {
    if (!payload || typeof payload !== "object") {
        return emptyRulePage(fallbackPage, fallbackSize);
    }

    const maybeWrapped = payload as { data?: unknown };
    const pagePayload =
        maybeWrapped.data && typeof maybeWrapped.data === "object"
            ? maybeWrapped.data
            : payload;

    const page = pagePayload as Partial<EmailAutoReplyRulePage>;

    return {
        items: Array.isArray(page.items) ? page.items : [],
        totalItems: Number(page.totalItems ?? 0),
        page: Number(page.page ?? fallbackPage),
        size: Number(page.size ?? fallbackSize),
        totalPages: Number(page.totalPages ?? 0),
        hasNext: Boolean(page.hasNext),
        hasPrevious: Boolean(page.hasPrevious),
    };
};

export const emailAutoReplyService = {
    async list(filter: EmailAutoReplyRuleFilter): Promise<EmailAutoReplyRulePage> {
        const page = filter.page ?? 0;
        const size = filter.size ?? 20;
        const params = new URLSearchParams({
            tenantId: filter.tenantId,
            search: filter.search ?? "",
            page: String(page),
            size: String(size),
        });

        if (filter.enabled !== undefined && filter.enabled !== "") {
            params.set("enabled", String(filter.enabled));
        }

        const response = await apiClient.get(`/email/auto-reply-rules?${params.toString()}`);
        return normalizeRulePage(response.data, page, size);
    },

    async create(payload: EmailAutoReplyRulePayload): Promise<EmailAutoReplyRule> {
        const response = await apiClient.post("/email/auto-reply-rules", payload);
        return response.data?.data;
    },

    async update(id: string, payload: EmailAutoReplyRulePayload): Promise<EmailAutoReplyRule> {
        const response = await apiClient.put(`/email/auto-reply-rules/${id}`, payload);
        return response.data?.data;
    },

    async toggle(id: string, tenantId: string, enabled: boolean): Promise<EmailAutoReplyRule> {
        const response = await apiClient.patch(
            `/email/auto-reply-rules/${id}/toggle?tenantId=${tenantId}&enabled=${enabled}`
        );
        return response.data?.data;
    },

    async delete(id: string, tenantId: string): Promise<void> {
        await apiClient.delete(`/email/auto-reply-rules/${id}?tenantId=${encodeURIComponent(tenantId)}`);
    },
};
