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
  createdAt: string;
  // F7 (knowledge-f7-source-folder-assignment-plan-v0.1.md §1 mục 5).
  folderId?: string | null;
  lastContentId?: string | null;
  // Giai đoạn G1 (knowledge-w1-master-execution-plan-v1.0.md, §DEC-1).
  autoPublish: boolean;
  defaultFinEnabled: boolean;
  defaultCopilotEnabled: boolean;
  // Giai đoạn G0.3 (knowledge-w1-master-execution-plan-v1.0.md §DEC-1) --
  // badge "N trang đã thay đổi trên nguồn" ở trang chi tiết nguồn (E6).
  pendingChangeCount: number;
}

export interface CreateSourceRequest {
  connectorKind: ConnectorKind;
  name: string;
  config: string;
  contentType?: ContentType;
  // F7 -- folder đích cho content sinh ra lúc sync lần đầu.
  folderId?: string | null;
  // Giai đoạn G1 -- optional, không gửi coi như false.
  autoPublish?: boolean;
  defaultFinEnabled?: boolean;
  defaultCopilotEnabled?: boolean;
}

// Giai đoạn C2 (knowledge-w1-master-execution-plan-v1.0.md, N7) -- KHÔNG có
// contentType, nhất quán luật `type` của content không đổi được sau khi tạo.
export interface UpdateSourceRequest {
  name?: string;
  config?: string;
  folderId?: string | null;
  clearFolder?: boolean;
  // Giai đoạn G1 -- cho phép bật/tắt sau khi tạo.
  autoPublish?: boolean;
  defaultFinEnabled?: boolean;
  defaultCopilotEnabled?: boolean;
}

// Giai đoạn C3 (N8) -- response mới của DELETE /sources/{id}, thay 204 cũ.
export interface DeleteSourceResponse {
  orphanedContentCount: number;
  deletedContentCount: number;
}

// Giai đoạn D6 (knowledge-w1-master-execution-plan-v1.0.md) -- POST /sync
// giờ trả 202 + runId (crawl chạy nền), KHÔNG còn kết quả ngay như trước.
export interface SyncStartedResponse {
  runId: string;
  message: string;
}

export type SourceSyncRunStatus = "PENDING" | "RUNNING" | "SUCCEEDED" | "PARTIAL" | "FAILED";

// Bất biến: pagesFound = created + updated + unchanged + skipped + failed.
export interface SourceSyncRunResponse {
  id: string;
  sourceId: string;
  status: SourceSyncRunStatus;
  pagesFound: number;
  pagesCreated: number;
  pagesUpdated: number;
  pagesUnchanged: number;
  pagesSkipped: number;
  // Giai đoạn G0.1 -- tập con của pagesSkipped: trang đã đổi thật trên site
  // nhưng bị bỏ qua vì content đang PUBLISHED.
  pagesChangedButSkipped: number;
  pagesFailed: number;
  pagesMissing: number;
  startedAt?: string | null;
  finishedAt?: string | null;
  lastError?: string | null;
  triggeredBy: string;
  createdAt: string;
}

// Giai đoạn D (§4.2 v0.1) -- hình dạng của KnowledgeSource.config với
// connectorKind=WEBSITE_CRAWL. Nguồn tạo trước D chỉ có `url` (mode mặc
// định SINGLE_PAGE, giữ nguyên hành vi cũ).
export type CrawlMode = "SINGLE_PAGE" | "SITEMAP" | "CRAWL";

export interface WebsiteCrawlConfig {
  url: string;
  mode?: CrawlMode;
  /** Trần cứng backend: 1..200, vượt là 400 chứ không tự cắt. */
  maxPages?: number;
  /** Trần cứng backend: 0..5. */
  maxDepth?: number;
  includePatterns?: string[];
  excludePatterns?: string[];
  pruneMissing?: boolean;
}

// Giai đoạn B4 (knowledge-b4-github-connector-plan-v0.1.md §2) -- hình dạng
// config với connectorKind=GITHUB. v1 chỉ repo CÔNG KHAI (D1) -- cố ý KHÔNG
// có field token, xem lý do trong tài liệu (KnowledgeSource.config là TEXT
// plaintext, chưa có hạ tầng mã hoá at-rest).
export interface GithubSourceConfig {
  owner: string;
  repo: string;
  branch: string;
  /** So khớp bằng "contains" (không phải glob thật) -- khớp UrlNormalizer.matchesPatterns() backend. Mặc định [".md", ".mdx"] nếu bỏ trống. */
  includePatterns?: string[];
  excludePatterns?: string[];
  pruneMissing?: boolean;
  /** Giai đoạn B7 -- trần cứng backend: 1..200 (GithubConfig.MAX_ALLOWED_FILES), vượt là 400 chứ không tự cắt. Bỏ trống = dùng thẳng trần. */
  maxFiles?: number;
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

  // Giai đoạn D6 -- trả 202 + runId ngay, KHÔNG chờ crawl xong. Gọi
  // getRun(runId) để theo dõi tiến độ (UI ở Giai đoạn E2).
  async syncSource(id: string): Promise<SyncStartedResponse> {
    const response = await apiClient.post<SyncStartedResponse>(`/knowledge/sources/${id}/sync`, {});
    return response.data;
  }

  // Giai đoạn D7 -- lịch sử run, mới nhất trước.
  async listRuns(id: string, limit = 10): Promise<SourceSyncRunResponse[]> {
    const response = await apiClient.get<SourceSyncRunResponse[]>(`/knowledge/sources/${id}/runs`, {
      params: { limit },
    });
    return response.data || [];
  }

  // Giai đoạn D7 -- UI poll mỗi 2s khi status là PENDING/RUNNING.
  async getRun(id: string, runId: string): Promise<SourceSyncRunResponse> {
    const response = await apiClient.get<SourceSyncRunResponse>(`/knowledge/sources/${id}/runs/${runId}`);
    return response.data;
  }

  // Giai đoạn C2 (N7).
  async updateSource(id: string, payload: UpdateSourceRequest): Promise<SourceResponse> {
    const response = await apiClient.patch<SourceResponse>(`/knowledge/sources/${id}`, payload);
    return response.data;
  }

  // Giai đoạn C3 (N8) -- deleteContents mặc định false, giữ đúng hành vi cũ
  // (chỉ xoá source, content mồ côi) cho caller chưa cập nhật (Giai đoạn E3
  // mới thêm hộp thoại xác nhận đọc orphanedContentCount).
  async deleteSource(id: string, deleteContents = false): Promise<DeleteSourceResponse> {
    const response = await apiClient.delete<DeleteSourceResponse>(`/knowledge/sources/${id}`, {
      params: { deleteContents },
    });
    return response.data;
  }
}

export const knowledgeSourceService = new KnowledgeSourceService();
