import { apiClient } from "./api";

export interface CopilotCitation {
  chunk_id: string;
  document_id: string;
}

export interface CopilotSuggestion {
  confident: boolean;
  suggestion: string | null;
  citations: CopilotCitation[];
}

// Khớp backend/ai-service/app/main.py::copilot_suggest_endpoint (Epic 5.1).
// tenantId KHÔNG gửi trong body -- api-gateway/apiClient tự gắn header
// X-Tenant-Id, ai-service đọc từ đó (cùng ranh giới tin cậy mọi service
// khác, xem knowledge-frontend-plan-v0.1.md §1.1).
class KnowledgeCopilotService {
  async suggest(query: string): Promise<CopilotSuggestion> {
    const response = await apiClient.post<CopilotSuggestion>("/knowledge/ai/copilot/suggest", { query });
    return response.data;
  }
}

export const knowledgeCopilotService = new KnowledgeCopilotService();
