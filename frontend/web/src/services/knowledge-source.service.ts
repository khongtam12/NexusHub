import { apiClient } from "./api";
import type { ContentType } from "./knowledge-content.service";

export type ConnectorKind = "PDF_UPLOAD" | "WEBSITE_CRAWL" | "CONFLUENCE" | "NOTION" | "GURU" | "ZENDESK";
export type SourceSyncStatus = "ACTIVE" | "BROKEN" | "UNVERIFIED";

export interface SourceResponse {
  id: string;
  tenantId: string;
  connectorKind: ConnectorKind;
  name: string;
  config: string;
  contentType: ContentType;
  syncStatus: SourceSyncStatus;
  lastSyncedAt?: string | null;
  lastError?: string | null;
  createdAt: string;
  // F7 (knowledge-f7-source-folder-assignment-plan-v0.1.md §1 mục 5).
  folderId?: string | null;
  lastContentId?: string | null;
}

export interface CreateSourceRequest {
  connectorKind: ConnectorKind;
  name: string;
  config: string;
  contentType?: ContentType;
  // F7 -- folder đích cho content sinh ra lúc sync lần đầu.
  folderId?: string | null;
}

export type SyncOutcome = "CREATED" | "UPDATED" | "SKIPPED_ALREADY_PUBLISHED" | "FAILED";

export interface SyncResultResponse {
  outcome: SyncOutcome;
  contentId?: string | null;
  message: string;
}

// Khớp backend/knowledge-service/.../controller/KnowledgeSourceController.java
class KnowledgeSourceService {
  async createSource(payload: CreateSourceRequest): Promise<SourceResponse> {
    const response = await apiClient.post<SourceResponse>("/knowledge/sources", payload);
    return response.data;
  }

  async listSources(): Promise<SourceResponse[]> {
    const response = await apiClient.get<SourceResponse[]>("/knowledge/sources");
    return response.data || [];
  }

  async syncSource(id: string): Promise<SyncResultResponse> {
    const response = await apiClient.post<SyncResultResponse>(`/knowledge/sources/${id}/sync`, {});
    return response.data;
  }

  async deleteSource(id: string): Promise<void> {
    await apiClient.delete(`/knowledge/sources/${id}`);
  }
}

export const knowledgeSourceService = new KnowledgeSourceService();
