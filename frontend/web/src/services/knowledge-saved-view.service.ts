import { apiClient } from "./api";

export interface SavedViewResponse {
  id: string;
  tenantId: string;
  ownerId: string;
  name: string;
  filterJson: string;
  shared: boolean;
  createdAt: string;
}

export interface CreateSavedViewRequest {
  name: string;
  filterJson: string;
  shared?: boolean;
}

// Khớp backend/knowledge-service/.../controller/KnowledgeSavedViewController.java
class KnowledgeSavedViewService {
  async listSavedViews(): Promise<SavedViewResponse[]> {
    const response = await apiClient.get<SavedViewResponse[]>("/knowledge/saved-views");
    return response.data || [];
  }

  async createSavedView(payload: CreateSavedViewRequest): Promise<SavedViewResponse> {
    const response = await apiClient.post<SavedViewResponse>("/knowledge/saved-views", payload);
    return response.data;
  }

  async deleteSavedView(id: string): Promise<void> {
    await apiClient.delete(`/knowledge/saved-views/${id}`);
  }
}

export const knowledgeSavedViewService = new KnowledgeSavedViewService();
