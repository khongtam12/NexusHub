import { apiClient, ApiError } from "./api";

export interface CopilotCitation {
  chunk_id: string;
  document_id: string;
}

export interface CopilotSuggestion {
  tool?: "get_current_conversation_ticket_details" | null;
  confident: boolean;
  suggestion: string | null;
  citations: CopilotCitation[];
}

// Khớp backend/ai-service/app/main.py::copilot_suggest_endpoint (Epic 5.1).
// tenantId KHÔNG gửi trong body -- api-gateway/apiClient tự gắn header
// X-Tenant-Id, ai-service đọc từ đó (cùng ranh giới tin cậy mọi service
// khác, xem knowledge-frontend-plan-v0.1.md §1.1).
class KnowledgeCopilotService {
  async suggest(query: string, conversationId?: string, assigneeName?: (id: string) => string | undefined): Promise<CopilotSuggestion> {
    const response = await apiClient.post<CopilotSuggestion>("/knowledge/ai/copilot/suggest", { query, conversation_id: conversationId });
    if (response.data.tool === "get_current_conversation_ticket_details" && conversationId) {
      const reply = (suggestion: string, confident = false): CopilotSuggestion => ({
        tool: "get_current_conversation_ticket_details", confident, suggestion, citations: [],
      });
      try {
        const details = await apiClient.get<{number: number; status: string; priority: string; assigneeId: string | null}>(
          `/conversations/${encodeURIComponent(conversationId)}/copilot/ticket-details`
        );
        if (details.status === 204) return reply("Cuộc trò chuyện này chưa có phiếu hỗ trợ.", true);
        const {number, status, priority, assigneeId} = details.data;
        const owner = assigneeId ? assigneeName?.(assigneeId) || assigneeId : "Chưa phân công";
        const priorities: Record<string, string> = { LOW: "Thấp", NORMAL: "Bình thường", HIGH: "Cao", URGENT: "Khẩn cấp" };
        const statuses: Record<string, string> = { SUBMITTED: "Đã tiếp nhận", IN_PROGRESS: "Đang xử lý",
          WAITING_ON_CUSTOMER: "Chờ khách phản hồi", RESOLVED: "Đã giải quyết" };
        return reply(`Phiếu #${number} · Trạng thái: ${statuses[status] ?? status} · Ưu tiên: ${priorities[priority] ?? priority} · Người phụ trách hội thoại: ${owner}.`, true);
      } catch (error) {
        if (error instanceof ApiError && [403, 404].includes(error.status)) {
          return reply("Bạn không có quyền xem phiếu hoặc hội thoại không còn khả dụng.");
        }
        return reply("Hiện chưa tra cứu được phiếu. Vui lòng thử lại.");
      }
    }
    return response.data;
  }
}

export const knowledgeCopilotService = new KnowledgeCopilotService();
