import { apiClient } from "./api";

export interface TenantChannelSettingsResponse {
    id?: string;
    tenantId: string;
    channelType: string;
    settings: Record<string, unknown>;
    createdAt?: string;
    updatedAt?: string;
}

export const channelSettingsService = {
    async getSettings(tenantId: string, channelType: string) {
        const res = await apiClient.get<TenantChannelSettingsResponse>(
            `/channel-settings/${tenantId}/${channelType}`
        );
        return res.data;
    },

    async updateSettings(
        tenantId: string,
        channelType: string,
        settings: Record<string, unknown>
    ) {
        const res = await apiClient.patch<TenantChannelSettingsResponse>(
            `/channel-settings/${tenantId}/${channelType}`,
            { settings }
        );
        return res.data;
    },

    async updateAutoReplyEnabled(
        tenantId: string,
        channelType: string,
        enabled: boolean
    ) {
        const res = await apiClient.patch<TenantChannelSettingsResponse>(
            `/channel-settings/${tenantId}/${channelType}/auto-reply`,
            { enabled }
        );
        return res.data;
    },
};