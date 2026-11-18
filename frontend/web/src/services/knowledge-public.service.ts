import axios from "axios";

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
  // Chỉ có trong kết quả tìm kiếm: đoạn nội dung quanh chỗ khớp từ khoá.
  snippet?: string | null;
}

export interface PublicContentDetail extends PublicContentSummary {
  body: string;
}

export interface PublicHelpCenterSettings {
  siteName: string;
  tagline?: string | null;
}

export interface HelpCenterCategory {
  folderId: string | null;
  name: string;
  articleCount: number;
  ownerName?: string | null;
  ownerAvatarUrl?: string | null;
}

const publicApiBaseUrl = process.env.NEXT_PUBLIC_API_URL || "http://localhost:8080/api/v1";

class KnowledgePublicService {
  async listContents(tenantId: string): Promise<PublicContentSummary[]> {
    const response = await axios.get<PublicContentSummary[]>(
      `${publicApiBaseUrl}/knowledge/public/${tenantId}/contents`
    );
    return response.data || [];
  }

  // Tìm theo tiêu đề + nội dung phía server (knowledge-service, tối đa 50 bài,
  // khớp tiêu đề xếp trước). Từ khoá dưới 2 ký tự trả về rỗng.
  async searchContents(tenantId: string, query: string, signal?: AbortSignal): Promise<PublicContentSummary[]> {
    const response = await axios.get<PublicContentSummary[]>(
      `${publicApiBaseUrl}/knowledge/public/${tenantId}/contents`,
      { params: { q: query }, signal }
    );
    return response.data || [];
  }

  // Server gộp lượt xem theo ngày; FE chỉ gọi một lần cho mỗi bài trong một phiên.
  async recordView(tenantId: string, id: string): Promise<void> {
    await axios.post(`${publicApiBaseUrl}/knowledge/public/${tenantId}/contents/${id}/view`);
  }

  async sendFeedback(tenantId: string, id: string, visitorId: string, helpful: boolean): Promise<void> {
    await axios.post(`${publicApiBaseUrl}/knowledge/public/${tenantId}/contents/${id}/feedback`, {
      visitorId,
      helpful,
    });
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
