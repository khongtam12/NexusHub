import { apiClient } from "./api";

export type GapSuggestionStatus = "NEW" | "DISMISSED" | "PROMOTED";

export interface GapSuggestionResponse {
  id: string;
  tenantId: string;
  suggestedTopic: string;
  sampleQueries: string[];
  impactScore: number;
  status: GapSuggestionStatus;
  promotedContentId?: string | null;
  detectedAt: string;
}

// Khớp backend/knowledge-service/.../controller/KnowledgeGapSuggestionController.java
class KnowledgeGapSuggestionService {
  async listSuggestions(status?: GapSuggestionStatus): Promise<GapSuggestionResponse[]> {
    const response = await apiClient.get<GapSuggestionResponse[]>("/knowledge/gap-suggestions", {
      params: status ? { status } : undefined,
    });
    return response.data || [];
  }

  async dismissSuggestion(id: string): Promise<GapSuggestionResponse> {
    const response = await apiClient.post<GapSuggestionResponse>(`/knowledge/gap-suggestions/${id}/dismiss`, {});
    return response.data;
  }

  async promoteSuggestion(id: string): Promise<GapSuggestionResponse> {
    const response = await apiClient.post<GapSuggestionResponse>(`/knowledge/gap-suggestions/${id}/promote`, {});
    return response.data;
  }
}

export const knowledgeGapSuggestionService = new KnowledgeGapSuggestionService();
