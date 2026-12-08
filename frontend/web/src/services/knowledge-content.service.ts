import { apiClient } from "./api";
import { putSignedFile } from "./storage.service";
import type { ConnectorKind } from "./knowledge-source.service";

export type ContentType = "PUBLIC_ARTICLE" | "INTERNAL_ARTICLE" | "SNIPPET";
export type ContentStatus = "DRAFT" | "PUBLISHED" | "ARCHIVED";
export type ContentVisibility = "PUBLIC" | "INTERNAL" | "AGENT_ONLY";
export type AuthorityLevel = "OFFICIAL_POLICY" | "PRODUCT_DOC" | "FAQ" | "AGENT_TRANSCRIPT" | "EXTERNAL_CONTRIBUTED";
export type ReviewStatus = "NONE" | "PENDING_REVIEW" | "APPROVED";
export type QualityReason =
  | "LOGIN_REQUIRED"
  | "JS_REQUIRED"
  | "BOT_CHALLENGE"
  | "THIN_CONTENT"
  | "LINK_HEAVY"
  | "DUPLICATE"
  | "VIDEO_ONLY";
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
  helpcenterEnabledBy?: string | null;
  helpcenterEnabledAt?: string | null;
  locale: string;
  translationGroupId?: string | null;
  reviewStatus: ReviewStatus;
  source: ContentSource;
  sourceId?: string | null;
  connectorKind?: ConnectorKind | null;
  externalRef?: string | null;
  hasPendingChange: boolean;
  qualityFlag?: QualityReason | null;
  ownerId?: string | null;
  effectiveFrom: string;
  effectiveTo?: string | null;
  authorId: string;
  createdAt: string;
  updatedAt: string;
  publishedAt?: string | null;
}

export type ContentSummaryResponse = Omit<ContentResponse, "body">;

export interface KnowledgePageResponse<T> {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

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
  copilotEnabled?: boolean;
  helpcenterEnabled?: boolean;
  locale?: string;
  source?: ContentSource;
  sourceNot?: ContentSource;
  reviewStatus?: ReviewStatus;
  sourceId?: string;
  connectorKind?: ConnectorKind;
  hasPendingChange?: boolean;
  /** Only crawled pages held back by the quality check (true) or only the rest (false). */
  qualityFlagged?: boolean;
  /** Content carrying any of these tags. */
  tagIds?: string[];
  page?: number;
  size?: number;
  sort?: string;
}

export type BulkActionType =
  | "PUBLISH"
  | "ARCHIVE"
  | "DELETE"
  | "MOVE"
  | "SET_FIN_ENABLED"
  | "SET_COPILOT_ENABLED"
  | "SET_HELPCENTER_ENABLED";

export interface BulkContentActionRequest {
  ids: string[];
  action: BulkActionType;
  targetFolderId?: string;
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

export type VersionTrigger = "PUBLISH" | "EDIT" | "RESTORE";

export interface ContentVersionResponse {
  id: string;
  contentId: string;
  titleSnapshot: string;
  bodySnapshot: string;
  statusSnapshot: ContentStatus;
  triggerType: VersionTrigger | null;
  editedBy: string;
  createdAt: string;
}

class KnowledgeContentService {
  async createContent(payload: CreateContentRequest): Promise<ContentResponse> {
    const response = await apiClient.post<ContentResponse>("/knowledge/contents", payload);
    return response.data;
  }

  async listContent(folderId?: string): Promise<ContentSummaryResponse[]> {
    const params = folderId ? { folderId } : {};
    const response = await apiClient.get<ContentSummaryResponse[]>("/knowledge/contents", { params });
    return response.data || [];
  }

  async searchContent(params: SearchContentParams): Promise<KnowledgePageResponse<ContentSummaryResponse>> {
    const { tagIds, ...rest } = params;
    const response = await apiClient.get<KnowledgePageResponse<ContentSummaryResponse>>("/knowledge/contents/search", {
      // The server reads repeated ?tagId=a&tagId=b, not axios's default tagId[]=a.
      params: { ...rest, tagId: tagIds && tagIds.length > 0 ? tagIds : undefined },
      paramsSerializer: { indexes: null },
    });
    return response.data;
  }

  async getContent(id: string): Promise<ContentResponse> {
    const response = await apiClient.get<ContentResponse>(`/knowledge/contents/${id}`);
    return response.data;
  }

  async getPreviewImageUrls(id: string, assetIds: string[]): Promise<Record<string, { url: string; expiresAt: string }>> {
    const response = await apiClient.post<Record<string, { url: string; expiresAt: string }>>(
      `/knowledge/contents/${encodeURIComponent(id)}/preview-image-urls`,
      { assetIds },
    );
    return response.data;
  }

  async uploadArticleFile(id: string, kind: "image" | "attachment", file: File, onProgress: (percent: number) => void): Promise<string> {
    const form = new FormData();
    form.append("file", file);
    const response = await apiClient.post<{ reference: string }>(
      `/knowledge/contents/${encodeURIComponent(id)}/${kind === "image" ? "images" : "attachments"}`,
      form,
      { onUploadProgress: ({ total, loaded }) => {
        if (total) onProgress(Math.min(99, Math.round((loaded / total) * 100)));
      } },
    );
    onProgress(100);
    return response.data.reference;
  }

  async getAttachmentDownloadUrl(contentId: string, assetId: string): Promise<string> {
    const response = await apiClient.get<{ url: string; expiresAt: string }>(
      `/knowledge/contents/${encodeURIComponent(contentId)}/attachments/${encodeURIComponent(assetId)}/download-url`,
    );
    return response.data.url;
  }

  async uploadArticleVideo(contentId: string, file: File, report: (percent: number) => void): Promise<string> {
    const base = `/knowledge/contents/${encodeURIComponent(contentId)}/videos`;
    const { data: grant } = await apiClient.post<{
      assetId: string; uploadUrl: string; requiredHeaders: Record<string, string[]>;
    }>(`${base}/upload-url`, { size: file.size });
    await putSignedFile(grant.uploadUrl, grant.requiredHeaders, "video/mp4", file);
    report(95);
    const { data } = await apiClient.post<{ reference: string }>(
      `${base}/${encodeURIComponent(grant.assetId)}/complete`,
    );
    report(100);
    return data.reference;
  }

  async getArticleVideoUrl(contentId: string, assetId: string, signal?: AbortSignal) {
    const { data } = await apiClient.get<{ url: string; expiresAt: string }>(
      `/knowledge/contents/${encodeURIComponent(contentId)}/videos/${encodeURIComponent(assetId)}/playback-url`,
      { signal },
    );
    return data;
  }

  async getOriginalFileUrl(id: string, signal?: AbortSignal): Promise<{ url: string; expiresAt: string }> {
    const response = await apiClient.get<{ url: string; expiresAt: string }>(
      `/knowledge/contents/${encodeURIComponent(id)}/original-file-url`,
      { signal },
    );
    return response.data;
  }

  async updateContent(id: string, payload: UpdateContentRequest): Promise<ContentResponse> {
    const response = await apiClient.patch<ContentResponse>(`/knowledge/contents/${id}`, payload);
    return response.data;
  }

  async publishContent(id: string, edits?: UpdateContentRequest): Promise<ContentResponse> {
    const response = await apiClient.post<ContentResponse>(`/knowledge/contents/${id}/publish`, edits ?? {});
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

  async restoreVersion(id: string, versionId: string): Promise<ContentResponse> {
    const response = await apiClient.post<ContentResponse>(`/knowledge/contents/${id}/versions/${versionId}/restore`, {});
    return response.data;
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
