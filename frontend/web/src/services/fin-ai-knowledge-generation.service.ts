import { apiClient } from "@/services/api";

export type KnowledgeGenerationStatus = "VALIDATED" | "ACTIVE" | "RETIRED" | "FAILED";
export type KnowledgeGenerationChangeAction = "ADDED" | "UPDATED" | "REMOVED";

export interface KnowledgeSourceSnapshot {
  documentId: string;
  sourceContentId?: string | null;
  title: string;
  sourceType?: string | null;
  indexVersion: string;
  searchableSectionCount: number;
}

export interface KnowledgeGenerationChange {
  documentId: string;
  sourceContentId?: string | null;
  title: string;
  action: KnowledgeGenerationChangeAction;
  previousIndexVersion?: string | null;
  currentIndexVersion?: string | null;
}

export interface KnowledgeGeneration {
  id: string;
  tenantId: string;
  embeddingProfileId: string;
  vectorCollection: string;
  searchIndex: string;
  documentVersions: Record<string, string>;
  sourceSnapshots: Record<string, KnowledgeSourceSnapshot>;
  changes: KnowledgeGenerationChange[];
  status: KnowledgeGenerationStatus;
  previousGenerationId?: string | null;
  createdBy: string;
  createdAt: string;
  activatedBy?: string | null;
  activatedAt?: string | null;
  reason?: string | null;
}

export interface KnowledgeGenerationPage {
  items: KnowledgeGeneration[];
  nextCursor?: string | null;
  hasMore: boolean;
}

export interface KnowledgeSyncStatus {
  generationId?: string | null;
  sourceCount: number;
  expectedSourceCount: number;
  readySourceCount: number;
  freshnessVerified: boolean;
  missingSourceIds: string[];
  staleSourceIds: string[];
  metadataBackfillSourceIds: string[];
  unexpectedDocumentIds: string[];
  duplicateSourceGroups: string[][];
  activatedAt?: string | null;
}

export interface KnowledgeSyncFailure {
  sourceId: string;
  reason: string;
}

export interface KnowledgeReconciliationResult {
  attempted: number;
  succeeded: number;
  failures: KnowledgeSyncFailure[];
  status: KnowledgeSyncStatus;
}

export const finAiKnowledgeGenerationService = {
  async list(
    limit = 25,
    cursor?: string | null,
    signal?: AbortSignal,
  ): Promise<KnowledgeGenerationPage> {
    return (
      await apiClient.get<KnowledgeGenerationPage>("/fin-ai/knowledge-generations", {
        params: { limit, ...(cursor ? { cursor } : {}) },
        signal,
        timeout: 15_000,
      })
    ).data;
  },

  async active(signal?: AbortSignal): Promise<KnowledgeGeneration | null> {
    try {
      return (
        await apiClient.get<KnowledgeGeneration>("/fin-ai/knowledge-generations/active", {
          signal,
          timeout: 15_000,
        })
      ).data;
    } catch (error: unknown) {
      const status = (error as { response?: { status?: number } }).response?.status;
      if (status === 404) return null;
      throw error;
    }
  },

  async syncStatus(signal?: AbortSignal): Promise<KnowledgeSyncStatus> {
    return (
      await apiClient.get<KnowledgeSyncStatus>("/fin-ai/knowledge-generations/sync-status", {
        signal,
        timeout: 15_000,
      })
    ).data;
  },

  async resync(): Promise<KnowledgeReconciliationResult> {
    return (
      await apiClient.post<KnowledgeReconciliationResult>(
        "/fin-ai/knowledge-generations/resync",
        undefined,
        { timeout: 120_000 },
      )
    ).data;
  },

  async activate(generationId: string, reason: string): Promise<KnowledgeGeneration> {
    return (
      await apiClient.post<KnowledgeGeneration>(
        `/fin-ai/knowledge-generations/${generationId}/activate`,
        { reason },
      )
    ).data;
  },
};
