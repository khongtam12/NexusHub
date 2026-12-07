import axios from "axios";
import type { HelpCenterFeedbackReason } from "@/constants/help-center-feedback";

export interface PublicContentSummary {
  id: string;
  folderId?: string | null;
  title: string;
  locale: string;
  translationGroupId?: string | null;
  publishedAt: string | null;
  updatedAt: string | null;
  authorName?: string | null;
  authorAvatarUrl?: string | null;
  snippet?: string | null;
}

export type PublicFileKind = "pdf" | "doc" | "sheet" | "slide" | "image" | "text" | "archive" | "other";

/** A file a Help Center reader can open or download. Links are signed on demand, never embedded here. */
export interface PublicFileInfo {
  id: string;
  fileName: string;
  contentType: string;
  sizeBytes?: number | null;
  kind: PublicFileKind;
  /** Whether the browser may open it in place; everything else is download-only. */
  previewable: boolean;
}

export type PublicFileMode = "view" | "download";

export interface PublicFileUrl {
  url: string;
  expiresAt: string;
}

export interface PublicContentDetail extends PublicContentSummary {
  body: string;
  /** Set when the article was created from an uploaded file; Help Center shows the file instead of body. */
  originalFile?: PublicFileInfo | null;
  /** Files attached in the published version, matched to the attachment links in body by id. */
  attachments?: PublicFileInfo[] | null;
}

export interface PublicHelpCenterSettings {
  siteName: string;
  tagline?: string | null;
  logoUrl?: string | null;
  /** `#rrggbb`, used for the home page hero. */
  primaryColor?: string | null;
}

export interface HelpCenterCategory {
  folderId: string | null;
  name: string;
  description?: string | null;
  icon?: string | null;
  articleCount: number;
  ownerName?: string | null;
  ownerAvatarUrl?: string | null;
}

const publicApiBaseUrl = process.env.NEXT_PUBLIC_API_URL || "http://localhost:8080/api/v1";

class KnowledgePublicService {
  async getArticleImageUrls(tenantId: string, id: string, assetIds: string[]) {
    const response = await axios.post<Record<string, { url: string; expiresAt: string }>>(
      `${publicApiBaseUrl}/knowledge/public/${encodeURIComponent(tenantId)}/contents/${encodeURIComponent(id)}/image-urls`,
      { assetIds },
      { withCredentials: false },
    );
    return response.data;
  }

  async getAttachmentFileUrl(tenantId: string, id: string, assetId: string, mode: PublicFileMode) {
    const response = await axios.get<PublicFileUrl>(
      `${publicApiBaseUrl}/knowledge/public/${encodeURIComponent(tenantId)}/contents/${encodeURIComponent(id)}` +
        `/attachments/${encodeURIComponent(assetId)}/file-url`,
      { params: { mode }, withCredentials: false },
    );
    return response.data;
  }

  async getOriginalFileUrl(tenantId: string, id: string, mode: PublicFileMode, signal?: AbortSignal) {
    const response = await axios.get<PublicFileUrl>(
      `${publicApiBaseUrl}/knowledge/public/${encodeURIComponent(tenantId)}/contents/${encodeURIComponent(id)}/original-file-url`,
      { params: { mode }, withCredentials: false, signal },
    );
    return response.data;
  }

  async listContents(tenantId: string): Promise<PublicContentSummary[]> {
    const response = await axios.get<PublicContentSummary[]>(
      `${publicApiBaseUrl}/knowledge/public/${tenantId}/contents`
    );
    return response.data || [];
  }

  async searchContents(tenantId: string, query: string, signal?: AbortSignal): Promise<PublicContentSummary[]> {
    const response = await axios.get<PublicContentSummary[]>(
      `${publicApiBaseUrl}/knowledge/public/${tenantId}/contents`,
      { params: { q: query }, signal }
    );
    return response.data || [];
  }

  async recordView(tenantId: string, id: string): Promise<void> {
    await axios.post(`${publicApiBaseUrl}/knowledge/public/${tenantId}/contents/${id}/view`);
  }

  async sendFeedback(
    tenantId: string,
    id: string,
    visitorId: string,
    helpful: boolean,
    details?: { reason?: HelpCenterFeedbackReason | null; comment?: string | null },
  ): Promise<void> {
    await axios.post(`${publicApiBaseUrl}/knowledge/public/${tenantId}/contents/${id}/feedback`, {
      visitorId,
      helpful,
      reason: details?.reason ?? null,
      comment: details?.comment ?? null,
    });
  }

  /** Most viewed articles of the last 30 days, at most 5. */
  async listPopular(tenantId: string): Promise<PublicContentSummary[]> {
    const response = await axios.get<PublicContentSummary[]>(
      `${publicApiBaseUrl}/knowledge/public/${tenantId}/popular`
    );
    return response.data || [];
  }

  async getContent(tenantId: string, id: string): Promise<PublicContentDetail> {
    const response = await axios.get<PublicContentDetail>(
      `${publicApiBaseUrl}/knowledge/public/${tenantId}/contents/${id}`
    );
    return response.data;
  }

  async getSettings(tenantId: string): Promise<PublicHelpCenterSettings> {
    const response = await axios.get<PublicHelpCenterSettings>(
      `${publicApiBaseUrl}/knowledge/public/${tenantId}/settings`
    );
    return response.data;
  }

  async listCategories(tenantId: string): Promise<HelpCenterCategory[]> {
    const response = await axios.get<HelpCenterCategory[]>(
      `${publicApiBaseUrl}/knowledge/public/${tenantId}/categories`
    );
    return response.data || [];
  }
}

export const knowledgePublicService = new KnowledgePublicService();
