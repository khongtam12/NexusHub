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
  askedSinceDismissed?: number;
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
  handoffsFailed: number;
  clustersSkippedAsDismissed: number;
  clustersSkippedAsPromoted: number;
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

  async runDetection(): Promise<GapDetectionRun> {
    const response = await apiClient.post<GapDetectionRun>("/knowledge/ai/gap-detection/run", {});
    return response.data;
  }

  async getLastRun(): Promise<GapDetectionRun | null> {
    const response = await apiClient.get<GapDetectionRun | "">("/knowledge/ai/gap-detection/last-run");
    return response.data || null;
  }

  async promoteSuggestion(id: string, folderId?: string | null): Promise<GapSuggestionResponse> {
    const response = await apiClient.post<GapSuggestionResponse>(`/knowledge/gap-suggestions/${id}/promote`, {
      folderId: folderId ?? null,
    });
    return response.data;
  }

  async bulkDismiss(ids: string[]): Promise<number> {
    const response = await apiClient.post<{ dismissedCount: number }>("/knowledge/gap-suggestions/bulk-dismiss", {
      ids,
    });
    return response.data.dismissedCount;
  }

  async restoreSuggestion(id: string): Promise<GapSuggestionResponse> {
    const response = await apiClient.post<GapSuggestionResponse>(`/knowledge/gap-suggestions/${id}/restore`, {});
    return response.data;
  }

  async countSuggestions(status: GapSuggestionStatus = "NEW"): Promise<number> {
    const response = await apiClient.get<{ count: number }>("/knowledge/gap-suggestions/count", {
      params: { status },
    });
    return response.data.count;
  }
}

export const knowledgeGapSuggestionService = new KnowledgeGapSuggestionService();

export const GAP_SUGGESTIONS_CHANGED_EVENT = "knowledge:gap-suggestions-changed";

export function notifyGapSuggestionsChanged(): void {
  if (typeof window !== "undefined") window.dispatchEvent(new Event(GAP_SUGGESTIONS_CHANGED_EVENT));
}
