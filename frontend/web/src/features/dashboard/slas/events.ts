import type { ConversationSla } from "@/services/sla.service";

/** Sự kiện trình duyệt khi realtime báo SLA của một hội thoại thay đổi (để sidebar cập nhật). */
export const SLA_UPDATED_EVENT = "sla:updated";

export interface SlaUpdatedDetail {
  conversationId: string;
  sla: ConversationSla | null;
}
