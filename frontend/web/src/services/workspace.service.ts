import { apiClient } from "./api";

// Maps the company size label → recommended maxAgents value sent to backend
export const COMPANY_SIZE_OPTIONS: { label: string; maxAgents: number }[] = [
    { label: "1–15 employees",      maxAgents: 5   },
    { label: "16–49 employees",     maxAgents: 15  },
    { label: "50–199 employees",    maxAgents: 50  },
    { label: "200–1999 employees",  maxAgents: 100 },
    { label: "2000–4999 employees", maxAgents: 200 },
    { label: "5000+ employees",     maxAgents: 500 },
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
}

export const workspaceService = new WorkspaceService();