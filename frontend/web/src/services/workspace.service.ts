import { apiClient } from "./api";

// Maps the company size label → recommended maxAgents value sent to backend
export const COMPANY_SIZE_OPTIONS: { label: string; maxAgents: number }[] = [
    { label: "1–15 employees", maxAgents: 5 },
    { label: "16–49 employees", maxAgents: 15 },
    { label: "50–199 employees", maxAgents: 50 },
    { label: "200–1999 employees", maxAgents: 100 },
    { label: "2000–4999 employees", maxAgents: 200 },
    { label: "5000+ employees", maxAgents: 500 },
];

export interface WorkspaceRequest {
    name: string;
    maxAgents: number;
    creatorUserId?: string;
}

export interface WorkspaceResponse {
    id?: string;
    name: string;
    maxAgents?: number;
    creatorUserId?: string;
    /** ACTIVE/SUSPENDED/TRIAL_EXPIRED/DELETING/DELETED — tenant bị khoá/xoá vẫn phải hiện
     *  trong danh sách này kèm đúng trạng thái, không lọc mất (Quyết định 7,
     *  docs/admin-p2-tenant-backend-plan.md). */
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
        const response = await apiClient.post<WorkspaceResponse>("/tenant", workspace);
        return response.data;
    }

    async getWorkspacesByUserId(userId: string): Promise<WorkspaceResponse[]> {
        const response = await apiClient.get<{ status: number; message: string; data: WorkspaceResponse[] }>(`/tenant/user/${userId}`);
        return response.data.data;
    }
    async getSettings(tenantId: string): Promise<WorkspaceSettings> {
        const response = await apiClient.get<WorkspaceSettings>(`/tenant/${tenantId}/settings`);
        console.log("workspace:", response.data)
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