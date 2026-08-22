import { apiClient } from "./api";

export interface ContentCitationRow {
  documentId: string;
  contentId: string | null;
  title: string | null;
  totalCitations: number;
  supportedRatio: number;
  unsupportedCount: number;
  conflictingCount: number;
}

// Khớp backend/ai-service/app/main.py::content_citations -- route MỚI qua
// api-gateway (/api/v1/knowledge/ai/**, xem application.properties), KHÔNG
// phải path "/internal/**" cũ (chưa từng lộ ra ngoài, giờ đổi tên hẳn vì
// không có caller nào khác dùng, xem knowledge-frontend-plan-v0.1.md §1.1).
class KnowledgeAnalyticsService {
  async getContentCitations(): Promise<ContentCitationRow[]> {
    const response = await apiClient.get<ContentCitationRow[]>("/knowledge/ai/analytics/content-citations");
    return response.data || [];
  }
}

export const knowledgeAnalyticsService = new KnowledgeAnalyticsService();
