import { apiClient } from "./api";
import type { ContentType } from "./knowledge-content.service";

export type ConnectorKind = "PDF_UPLOAD" | "WEBSITE_CRAWL" | "GITHUB";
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
  publicErrorCode?: string | null;
  createdAt: string;
  folderId?: string | null;
  lastContentId?: string | null;
  autoPublish: boolean;
  defaultFinEnabled: boolean;
  defaultCopilotEnabled: boolean;
  pendingChangeCount: number;
}

export interface SourcePageResponse {
  items: SourceResponse[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  allSourceCount: number;
  readySourceCount: number;
  syncingSourceCount: number;
  warningSourceCount: number;
}

export interface SourcePageQuery {
  q?: string;
  connectorKind?: ConnectorKind;
  syncStatus?: SourceSyncStatus;
  page?: number;
  size?: number;
  sort?: string;
  signal?: AbortSignal;
}

export interface CreateSourceRequest {
  connectorKind: ConnectorKind;
  name: string;
  config: string;
  contentType?: ContentType;
  folderId?: string | null;
  autoPublish?: boolean;
  defaultFinEnabled?: boolean;
  defaultCopilotEnabled?: boolean;
}

export interface UpdateSourceRequest {
  name?: string;
  config?: string;
  folderId?: string | null;
  clearFolder?: boolean;
  autoPublish?: boolean;
  defaultFinEnabled?: boolean;
  defaultCopilotEnabled?: boolean;
}

export interface DeleteSourceResponse {
  orphanedContentCount: number;
  deletedContentCount: number;
}

export interface SyncStartedResponse {
  runId: string;
  message: string;
}

export type SourceSyncRunStatus = "PENDING" | "RUNNING" | "SUCCEEDED" | "PARTIAL" | "FAILED";

export interface SourceSyncRunResponse {
  id: string;
  sourceId: string;
  status: SourceSyncRunStatus;
  pagesFound: number;
  pagesCreated: number;
  pagesUpdated: number;
  pagesUnchanged: number;
  pagesSkipped: number;
  pagesChangedButSkipped: number;
  pagesFailed: number;
  pagesMissing: number;
  imagesFound: number;
  imagesMirrored: number;
  imagesSkipped: number;
  videosSkipped: number;
  pagesFlagged: number;
  skipReasons?: Record<string, number> | null;
  startedAt?: string | null;
  finishedAt?: string | null;
  lastError?: string | null;
  publicErrorCode?: string | null;
  triggeredBy: string;
  createdAt: string;
}

export type CrawlMode = "SINGLE_PAGE" | "SITEMAP" | "CRAWL";

export interface WebsiteCrawlConfig {
  url: string;
  mode?: CrawlMode;
  maxPages?: number;
  maxDepth?: number;
  includePatterns?: string[];
  excludePatterns?: string[];
  pruneMissing?: boolean;
}

export interface GithubSourceConfig {
  owner: string;
  repo: string;
  branch: string;
  includePatterns?: string[];
  excludePatterns?: string[];
  pruneMissing?: boolean;
  maxFiles?: number;
}

class KnowledgeSourceService {
  async createSource(payload: CreateSourceRequest): Promise<SourceResponse> {
    const response = await apiClient.post<SourceResponse>("/knowledge/sources", payload);
    return response.data;
  }

  async listSources(): Promise<SourceResponse[]> {
    const response = await apiClient.get<SourceResponse[]>("/knowledge/sources");
    return response.data || [];
  }

  async searchSources(query: SourcePageQuery = {}): Promise<SourcePageResponse> {
    const { signal, ...params } = query;
    const response = await apiClient.get<SourcePageResponse>("/knowledge/sources/paged", {
      params,
      signal,
      timeout: 15_000,
    });
    return response.data;
  }

  async syncSource(id: string): Promise<SyncStartedResponse> {
    const response = await apiClient.post<SyncStartedResponse>(`/knowledge/sources/${id}/sync`, {});
    return response.data;
  }

  async listRuns(id: string, limit = 10): Promise<SourceSyncRunResponse[]> {
    const response = await apiClient.get<SourceSyncRunResponse[]>(`/knowledge/sources/${id}/runs`, {
      params: { limit },
    });
    return response.data || [];
  }

  async getRun(id: string, runId: string): Promise<SourceSyncRunResponse> {
    const response = await apiClient.get<SourceSyncRunResponse>(`/knowledge/sources/${id}/runs/${runId}`);
    return response.data;
  }

  async updateSource(id: string, payload: UpdateSourceRequest): Promise<SourceResponse> {
    const response = await apiClient.patch<SourceResponse>(`/knowledge/sources/${id}`, payload);
    return response.data;
  }

  async deleteSource(id: string, deleteContents = false): Promise<DeleteSourceResponse> {
    const response = await apiClient.delete<DeleteSourceResponse>(`/knowledge/sources/${id}`, {
      params: { deleteContents },
    });
    return response.data;
  }
}

export const knowledgeSourceService = new KnowledgeSourceService();
