import axios from "axios";

export interface PublicContentSummary {
  id: string;
  folderId?: string | null;
  title: string;
  body: string;
  locale: string;
  translationGroupId?: string | null;
  publishedAt: string | null;
}

// Route CÔNG KHAI (không cần đăng nhập, không có X-Tenant-Id/JWT) -- cố ý
// KHÔNG dùng `apiClient` từ services/api.ts (nó gắn Authorization/tenant từ
// auth-store, và interceptor 401 redirect về /login -- cả 2 đều sai cho
// trang public, người xem có thể chưa từng đăng nhập). Instance axios trần,
// baseURL trùng apiClient nhưng không interceptor nào.
const publicApiBaseUrl = process.env.NEXT_PUBLIC_API_URL || "http://localhost:8080/api/v1";

class KnowledgePublicService {
  async listContents(tenantId: string): Promise<PublicContentSummary[]> {
    const response = await axios.get<PublicContentSummary[]>(
      `${publicApiBaseUrl}/knowledge/public/${tenantId}/contents`
    );
    return response.data || [];
  }

  async getContent(tenantId: string, id: string): Promise<PublicContentSummary> {
    const response = await axios.get<PublicContentSummary>(
      `${publicApiBaseUrl}/knowledge/public/${tenantId}/contents/${id}`
    );
    return response.data;
  }
}

export const knowledgePublicService = new KnowledgePublicService();
