import { apiClient } from "./api";

export type ContentType = "PUBLIC_ARTICLE" | "INTERNAL_ARTICLE" | "SNIPPET";
export type ContentStatus = "DRAFT" | "PUBLISHED" | "ARCHIVED";
export type ContentVisibility = "PUBLIC" | "INTERNAL" | "AGENT_ONLY";
export type AuthorityLevel = "OFFICIAL_POLICY" | "PRODUCT_DOC" | "FAQ" | "AGENT_TRANSCRIPT" | "EXTERNAL_CONTRIBUTED";
export type ReviewStatus = "NONE" | "PENDING_REVIEW" | "APPROVED";
export type ContentSource = "MANUAL" | "AGENT_ANSWER_PROMOTED" | "IMPORT";

export interface ContentResponse {
  id: string;
  tenantId: string;
  folderId?: string | null;
  type: ContentType;
  title: string;
  body: string;
  status: ContentStatus;
  visibility: ContentVisibility;
  authorityLevel: AuthorityLevel;
  finEnabled: boolean;
  copilotEnabled: boolean;
  helpcenterEnabled: boolean;
  locale: string;
  translationGroupId?: string | null;
  reviewStatus: ReviewStatus;
  source: ContentSource;
  sourceId?: string | null;
  ownerId?: string | null;
  effectiveFrom: string;
  effectiveTo?: string | null;
  authorId: string;
  createdAt: string;
  updatedAt: string;
  publishedAt?: string | null;
}

// Khớp iuh.fit.knowledgeservice.dto.response.PageResponse<T> — KHÁC shape
// Page<T> chuẩn Spring (contact.service.ts) — không dùng chung interface.
export interface KnowledgePageResponse<T> {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

// B1.0 (knowledge-b1-backend-prep-plan-v0.1.md §11.5) -- không có `visibility`
// ở request công khai: backend tự suy từ `type` lúc tạo, không đổi được sau
// đó. Field `visibility` vẫn có trên ContentResponse (chỉ để mô tả).
export interface CreateContentRequest {
  folderId?: string | null;
  type: ContentType;
  title: string;
  body: string;
  authorityLevel: AuthorityLevel;
  locale?: string;
  effectiveFrom?: string;
  effectiveTo?: string | null;
}

// B0.3 -- knuôn "field != null mới áp dụng" ở backend không xoá được giá trị
// bằng cách gửi null (bị nuốt im lặng). clearFolder/clearEffectiveTo là cờ
// đi kèm, đọc TRƯỚC field tương ứng ở KnowledgeContentService.updateContent()
// (knowledge-b0-index-sync-fix-plan-v0.1.md §4).
export interface UpdateContentRequest {
  folderId?: string | null;
  clearFolder?: boolean;
  title?: string;
  body?: string;
  authorityLevel?: AuthorityLevel;
  finEnabled?: boolean;
  copilotEnabled?: boolean;
  helpcenterEnabled?: boolean;
  locale?: string;
  effectiveFrom?: string;
  effectiveTo?: string | null;
  clearEffectiveTo?: boolean;
}

export interface SearchContentParams {
  q?: string;
  type?: ContentType;
  status?: ContentStatus;
  folderId?: string;
  authorId?: string;
  dateFrom?: string;
  dateTo?: string;
  finEnabled?: boolean;
  // B2 (knowledge-b2-content-search-channel-filters-plan-v0.1.md) -- mở
  // khoá tab Copilot/Help Center ở trang Sources (F2) lọc được khi bấm
  // vào một dòng, đúng khuôn finEnabled đã có.
  copilotEnabled?: boolean;
  helpcenterEnabled?: boolean;
  locale?: string;
  // F8 (knowledge-f8-source-content-visibility-plan-v0.1.md §2b) -- tách
  // bảng Articles (sourceNot=IMPORT) / Documents (source=IMPORT) ở
  // knowledge-page.tsx, mỗi bảng phân trang server-side độc lập.
  source?: ContentSource;
  sourceNot?: ContentSource;
  page?: number;
  size?: number;
  sort?: string;
}

export type BulkActionType = "PUBLISH" | "ARCHIVE" | "DELETE" | "MOVE" | "SET_FIN_ENABLED" | "SET_COPILOT_ENABLED";

export interface BulkContentActionRequest {
  ids: string[];
  action: BulkActionType;
  targetFolderId?: string;
  // Bắt buộc khi action = SET_FIN_ENABLED / SET_COPILOT_ENABLED (B0.4).
  channelValue?: boolean;
}

export interface BulkActionResult {
  succeeded: string[];
  failed: { id: string; reason: string }[];
}

export interface TagResponse {
  id: string;
  tenantId: string;
  entityType: string;
  name: string;
  color?: string;
}

export interface CreateTranslationRequest {
  locale: string;
  title: string;
  body: string;
}

export type VersionTrigger = "PUBLISH" | "EDIT";

export interface ContentVersionResponse {
  id: string;
  contentId: string;
  titleSnapshot: string;
  bodySnapshot: string;
  statusSnapshot: ContentStatus;
  // null = version cũ trước B0, luôn là PUBLISH.
  triggerType: VersionTrigger | null;
  editedBy: string;
  createdAt: string;
}

// Khớp backend/knowledge-service/.../controller/KnowledgeContentController.java
class KnowledgeContentService {
  async createContent(payload: CreateContentRequest): Promise<ContentResponse> {
    const response = await apiClient.post<ContentResponse>("/knowledge/contents", payload);
    return response.data;
  }

  async listContent(folderId?: string): Promise<ContentResponse[]> {
    const params = folderId ? { folderId } : {};
    const response = await apiClient.get<ContentResponse[]>("/knowledge/contents", { params });
    return response.data || [];
  }

  async searchContent(params: SearchContentParams): Promise<KnowledgePageResponse<ContentResponse>> {
    const response = await apiClient.get<KnowledgePageResponse<ContentResponse>>("/knowledge/contents/search", {
      params,
    });
    return response.data;
  }

  async getContent(id: string): Promise<ContentResponse> {
    const response = await apiClient.get<ContentResponse>(`/knowledge/contents/${id}`);
    return response.data;
  }

  async updateContent(id: string, payload: UpdateContentRequest): Promise<ContentResponse> {
    const response = await apiClient.patch<ContentResponse>(`/knowledge/contents/${id}`, payload);
    return response.data;
  }

  async publishContent(id: string): Promise<ContentResponse> {
    const response = await apiClient.post<ContentResponse>(`/knowledge/contents/${id}/publish`, {});
    return response.data;
  }

  async archiveContent(id: string): Promise<ContentResponse> {
    const response = await apiClient.post<ContentResponse>(`/knowledge/contents/${id}/archive`, {});
    return response.data;
  }

  async deleteContent(id: string): Promise<void> {
    await apiClient.delete(`/knowledge/contents/${id}`);
  }

  async listVersions(id: string): Promise<ContentVersionResponse[]> {
    const response = await apiClient.get<ContentVersionResponse[]>(`/knowledge/contents/${id}/versions`);
    return response.data || [];
  }

  async bulkAction(payload: BulkContentActionRequest): Promise<BulkActionResult> {
    const response = await apiClient.post<BulkActionResult>("/knowledge/contents/bulk", payload);
    return response.data;
  }

  async assignTag(contentId: string, tagId: string): Promise<TagResponse> {
    const response = await apiClient.post<TagResponse>(`/knowledge/contents/${contentId}/tags/${tagId}`, {});
    return response.data;
  }

  async unassignTag(contentId: string, tagId: string): Promise<void> {
    await apiClient.delete(`/knowledge/contents/${contentId}/tags/${tagId}`);
  }

  async listTags(contentId: string): Promise<TagResponse[]> {
    const response = await apiClient.get<TagResponse[]>(`/knowledge/contents/${contentId}/tags`);
    return response.data || [];
  }

  async createTranslation(contentId: string, payload: CreateTranslationRequest): Promise<ContentResponse> {
    const response = await apiClient.post<ContentResponse>(`/knowledge/contents/${contentId}/translations`, payload);
    return response.data;
  }

  async listTranslations(contentId: string): Promise<ContentResponse[]> {
    const response = await apiClient.get<ContentResponse[]>(`/knowledge/contents/${contentId}/translations`);
    return response.data || [];
  }
}

export const knowledgeContentService = new KnowledgeContentService();
