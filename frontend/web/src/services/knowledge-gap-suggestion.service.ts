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
  questionCount: number;
  lastSeenAt?: string | null;
  conversationIds: string[];
}

export type GapDetectionRunStatus = "RUNNING" | "SUCCEEDED" | "FAILED";

export interface GapDetectionRun {
  id: string;
  trigger: "SCHEDULED" | "MANUAL" | "INTERNAL";
  status: GapDetectionRunStatus;
  startedAt: string;
  finishedAt?: string | null;
  handoffsProcessed: number;
  handoffsWaitingForReply: number;
  suggestionsCreated: number;
  suggestionsMerged: number;
  error?: string | null;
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

  // Khớp backend/ai-service/app/api/routers/knowledge_ai.py -- 202 kèm bản RUNNING,
  // phần quét chạy nền; 409 nếu đang có lần chạy khác.
  async runDetection(): Promise<GapDetectionRun> {
    const response = await apiClient.post<GapDetectionRun>("/knowledge/ai/gap-detection/run", {});
    return response.data;
  }

  // 204 (chưa chạy lần nào) → null.
  async getLastRun(): Promise<GapDetectionRun | null> {
    const response = await apiClient.get<GapDetectionRun | "">("/knowledge/ai/gap-detection/last-run");
    return response.data || null;
  }

  async promoteSuggestion(id: string): Promise<GapSuggestionResponse> {
    const response = await apiClient.post<GapSuggestionResponse>(`/knowledge/gap-suggestions/${id}/promote`, {});
    return response.data;
  }
}

export const knowledgeGapSuggestionService = new KnowledgeGapSuggestionService();
