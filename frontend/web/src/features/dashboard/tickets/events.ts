import type { Ticket } from "@/services/ticket.service";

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
