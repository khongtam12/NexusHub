import { apiClient } from "./api";
import type { ConnectorKind } from "./knowledge-source.service";
import type { ContentType } from "./knowledge-content.service";

// B1.1 (knowledge-b1-backend-prep-plan-v0.1.md §3) -- khớp
// backend/knowledge-service/.../controller/KnowledgeStatsController.java.
// Dùng bởi trang Sources (F2, chưa xây trong B1) để hiện số đếm mỗi thẻ.
export type ContentOrigin = "MANUAL" | "IMPORT";

export interface ContentCountResponse {
  type: ContentType;
  origin: ContentOrigin;
  sourceId?: string | null;
  sourceName?: string | null;
  connectorKind?: ConnectorKind | null;
  totalActive: number;
  finCount: number;
  copilotCount: number;
  helpcenterCount: number;
}

export interface StorageUsageResponse {
  usedBytes: number;
}

export interface KnowledgeQuotaStatusResponse {
  usedBytes: number;
  limitBytes: number | null;
  unlimited: boolean;
  overQuota: boolean;
}

class KnowledgeStatsService {
  async contentCounts(): Promise<ContentCountResponse[]> {
    const response = await apiClient.get<ContentCountResponse[]>("/knowledge/stats/content-counts");
    return response.data || [];
  }

  async storageUsage(): Promise<StorageUsageResponse> {
    const response = await apiClient.get<StorageUsageResponse>("/knowledge/stats/storage-usage");
    return response.data ?? { usedBytes: 0 };
  }

  async quotaStatus(): Promise<KnowledgeQuotaStatusResponse> {
    const response = await apiClient.get<KnowledgeQuotaStatusResponse>(
      "/knowledge/stats/quota-status",
      { suppressPlanUpgrade: true } as Record<string, unknown>,
    );
    return (
      response.data ?? {
        usedBytes: 0,
        limitBytes: null,
        unlimited: true,
        overQuota: false,
      }
    );
  }
}

export const knowledgeStatsService = new KnowledgeStatsService();
