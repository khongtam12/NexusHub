import { apiClient } from "./api";

export interface FolderResponse {
  id: string;
  tenantId: string;
  parentId?: string | null;
  name: string;
  /** Shown under the collection name on the Help Center. */
  description?: string | null;
  /** Help Center icon key, see `HELP_CENTER_ICONS`. */
  icon?: string | null;
  sortOrder: number;
  depth: number;
  createdBy: string;
  createdAt: string;
  updatedAt: string;
}

export interface CreateFolderRequest {
  parentId?: string | null;
  name: string;
  sortOrder?: number;
}

export interface UpdateFolderRequest {
  name?: string;
  /** Empty string clears it. */
  description?: string;
  /** Empty string clears it. */
  icon?: string;
  sortOrder?: number;
}

export interface MoveFolderRequest {
  newParentId?: string | null;
}

export interface DeleteFolderResponse {
  deletedFolderCount: number;
  deletedContentCount: number;
}

class KnowledgeFolderService {
  async createFolder(payload: CreateFolderRequest): Promise<FolderResponse> {
    const response = await apiClient.post<FolderResponse>("/knowledge/folders", payload);
    return response.data;
  }

  async listFolders(parentId?: string | null): Promise<FolderResponse[]> {
    const params = parentId !== undefined && parentId !== null ? { parentId } : {};
    const response = await apiClient.get<FolderResponse[]>("/knowledge/folders", { params });
    return response.data || [];
  }

  async getFolder(id: string): Promise<FolderResponse> {
    const response = await apiClient.get<FolderResponse>(`/knowledge/folders/${id}`);
    return response.data;
  }

  async updateFolder(id: string, payload: UpdateFolderRequest): Promise<FolderResponse> {
    const response = await apiClient.patch<FolderResponse>(`/knowledge/folders/${id}`, payload);
    return response.data;
  }

  async moveFolder(id: string, payload: MoveFolderRequest): Promise<FolderResponse> {
    const response = await apiClient.post<FolderResponse>(`/knowledge/folders/${id}/move`, payload);
    return response.data;
  }

  async deleteFolder(id: string, cascade = false): Promise<DeleteFolderResponse> {
    const response = await apiClient.delete<DeleteFolderResponse>(`/knowledge/folders/${id}`, {
      params: cascade ? { cascade: true } : undefined,
    });
    return response.data;
  }
}

export const knowledgeFolderService = new KnowledgeFolderService();
