import axios from "axios";

// knowledge-helpcenter-ui-polish-plan-v0.1.md §4 D36 -- nhanh danh sach
// KHONG con tra `body`: sau khi thiet ke lai, ca trang chu lan trang category
// deu khong hien doan trich nua. Chi endpoint chi tiet co body
// (PublicContentDetail).
//
// authorName la TEN DA QUY DOI o backend (TeammateDirectory) -- authorId thô
// va email khong bao gio di ra route public (D28).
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
}

export interface PublicContentDetail extends PublicContentSummary {
  body: string;
}

// knowledge-helpcenter-admin-plan-v0.1.md §3.2 -- KHONG co updatedBy (chi
// admin GET moi co, xem help-center-settings.service.ts).
//
// D18 -- da bo logoUrl/primaryColor: mau dai hero gio la hang so trong
// help-center-shell.tsx, khong con tuy bien theo tenant.
export interface PublicHelpCenterSettings {
  siteName: string;
  tagline?: string | null;
}

// folderId null = nhom ao "Uncategorized" (D3).
export interface HelpCenterCategory {
  folderId: string | null;
  name: string;
  articleCount: number;
  // D26 -- quy doi tu folder.createdBy; luon null voi nhom Uncategorized.
  ownerName?: string | null;
  ownerAvatarUrl?: string | null;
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
