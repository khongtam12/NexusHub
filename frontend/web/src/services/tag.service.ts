import { apiClient } from "./api";

export type TaxonomyEntityType = "CONTACT" | "COMPANY" | "KNOWLEDGE_CONTENT";

export interface TagResponse {
  id: string;
  tenantId: string;
  entityType: string;
  name: string;
  color?: string;
  createdAt?: string;
}

export interface CreateTagRequest {
  entityType: TaxonomyEntityType;
  name: string;
  color?: string;
}

class TagService {
  async listTags(entityType: TaxonomyEntityType): Promise<TagResponse[]> {
    const response = await apiClient.get<TagResponse[]>(`/tags?entityType=${entityType}`);
    return response.data || [];
  }

  async createTag(payload: CreateTagRequest): Promise<TagResponse> {
    const response = await apiClient.post<TagResponse>("/tags", payload);
    return response.data;
  }

  async deleteTag(id: string): Promise<void> {
    await apiClient.delete(`/tags/${id}`);
  }
}

export const tagService = new TagService();
