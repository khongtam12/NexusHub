import { apiClient } from "./api";

// Onboarding information only. Subscription entitlements—not this selection—own quotas.
export const COMPANY_SIZE_OPTIONS = [
    { label: "1–15 employees", value: "1_15", expectedAgents: 5 },
    { label: "16–49 employees", value: "16_49", expectedAgents: 15 },
    { label: "50–199 employees", value: "50_199", expectedAgents: 50 },
    { label: "200–1999 employees", value: "200_1999", expectedAgents: 100 },
    { label: "2000–4999 employees", value: "2000_4999", expectedAgents: 200 },
    { label: "5000+ employees", value: "5000_PLUS", expectedAgents: 500 },
];

export interface WorkspaceRequest {
    name: string;
    companySizeBand?: string;
    expectedAgents?: number;
    creatorUserId?: string;
}

export interface WorkspaceResponse {
    id?: string;
    name: string;
    maxAgents?: number;
    creatorUserId?: string;
    status?: string;
}

export interface WorkspaceSettings {
    id: string;
    name: string;
    customerFacingName?: string;
    appId: string;
    timezone: string;
    enableCompanies: boolean;
    preventCompanyUpdates: boolean;
    enableTestWorkspace: boolean;
    showAttribution: boolean;
    disableTeamMentions: boolean;
    hideCsatScores: boolean;
}
export interface UpdateWorkspaceSettingsPayload {
    name?: string;
    customerFacingName?: string;
    timezone?: string;
    enableCompanies?: boolean;
    preventCompanyUpdates?: boolean;
    enableTestWorkspace?: boolean;
    showAttribution?: boolean;
    disableTeamMentions?: boolean;
    hideCsatScores?: boolean;
}
class WorkspaceService {
    async createWorkspace(workspace: WorkspaceRequest): Promise<WorkspaceResponse> {
        const response = await apiClient.post<{ data: WorkspaceResponse }>("/tenant", workspace);
        if (!response.data?.data?.id) {
            throw new Error("The workspace was created but the server didn't return a valid ID. Check the workspace list before trying again.");
        }
        return response.data.data;
    }

    async getWorkspacesByUserId(userId: string): Promise<WorkspaceResponse[]> {
        const response = await apiClient.get<{ status: number; message: string; data: WorkspaceResponse[] }>(`/tenant/user/${userId}`);
        return response.data.data;
    }
    async getSettings(tenantId: string): Promise<WorkspaceSettings> {
        const response = await apiClient.get<WorkspaceSettings>(`/tenant/${tenantId}/settings`);
        return response.data;
    }
    async updateSettings(tenantId: string, payload: UpdateWorkspaceSettingsPayload): Promise<WorkspaceSettings> {
        const response = await apiClient.put<WorkspaceSettings>(`/tenant/${tenantId}/settings`, payload);
        return response.data;
    }
    async deleteWorkspace(tenantId: string, confirmName: string): Promise<void> {
        await apiClient.delete(`/tenant/${tenantId}?confirmName=${encodeURIComponent(confirmName)}`);
    }
}

export const workspaceService = new WorkspaceService();
