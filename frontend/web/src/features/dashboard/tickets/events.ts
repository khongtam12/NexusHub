import type { Ticket } from "@/services/ticket.service";

export const TICKET_UPDATED_EVENT = "ticket:updated";

export interface TicketUpdatedDetail {
  conversationId: string;
  ticket: Ticket | null;
}

function dispatch(detail: TicketUpdatedDetail) {
  window.dispatchEvent(new CustomEvent<TicketUpdatedDetail>(TICKET_UPDATED_EVENT, { detail }));
}

export function dispatchTicketUpdated(ticket: Ticket) {
  dispatch({ conversationId: ticket.conversationId, ticket });
}

export function dispatchTicketDeleted(conversationId: string) {
  dispatch({ conversationId, ticket: null });
}
