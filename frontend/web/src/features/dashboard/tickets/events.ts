import type { Ticket } from "@/services/ticket.service";

/**
 * Sự kiện trình duyệt khi ticket của một hội thoại thay đổi: realtime "ticket.updated" hoặc agent
 * vừa tạo/sửa ở sidebar. Danh sách, header và sidebar cùng nghe để cập nhật.
 */
export const TICKET_UPDATED_EVENT = "ticket:updated";

export interface TicketUpdatedDetail {
  conversationId: string;
  ticket: Ticket;
}

export function dispatchTicketUpdated(ticket: Ticket) {
  window.dispatchEvent(
    new CustomEvent<TicketUpdatedDetail>(TICKET_UPDATED_EVENT, {
      detail: { conversationId: ticket.conversationId, ticket },
    }),
  );
}
