import { apiClient } from "./api";

export type TicketFieldType = "TEXT" | "NUMBER" | "SELECT" | "DATE" | "BOOLEAN";
export type TicketStatus = "SUBMITTED" | "IN_PROGRESS" | "WAITING_ON_CUSTOMER" | "RESOLVED";
export type TicketPriority = "LOW" | "NORMAL" | "HIGH" | "URGENT";
export type TicketSource = "AGENT" | "EMAIL_AUTO" | "FIN_AI";

export interface TicketFieldDefinition {
  key: string;
  label: string;
  type: TicketFieldType;
  required: boolean;
  options: string[];
}

export interface TicketType {
  id: string;
  name: string;
  icon?: string | null;
  description?: string | null;
  active: boolean;
  fields: TicketFieldDefinition[];
  createdAt?: string;
  updatedAt?: string;
}

export interface TicketTypePayload {
  name: string;
  icon: string | null;
  description: string | null;
  active: boolean;
  fields: TicketFieldDefinition[];
}

export type TicketFieldValue = string | number | boolean;

export interface Ticket {
  id: string;
  conversationId: string;
  number: number;
  typeId: string;
  typeName?: string | null;
  typeIcon?: string | null;
  title: string;
  description?: string | null;
  status: TicketStatus;
  priority: TicketPriority;
  fieldValues: Record<string, TicketFieldValue>;
  missingRequiredFields: string[];
  source: TicketSource;
  createdBy?: string | null;
  createdAt: string;
  updatedAt?: string | null;
  resolvedAt?: string | null;
}

export interface TicketSummary {
  id: string;
  number: number;
  status: TicketStatus;
  priority: TicketPriority;
  typeId: string;
  typeName?: string | null;
  typeIcon?: string | null;
  title: string;
}

export interface TicketListFilters {
  status: "OPEN" | "ALL" | TicketStatus;
  typeId?: string | null;
  priority?: TicketPriority | null;
}

export const DEFAULT_TICKET_FILTERS: TicketListFilters = { status: "OPEN", typeId: null, priority: null };

export function toTicketSummary(ticket: Ticket): TicketSummary {
  return {
    id: ticket.id,
    number: ticket.number,
    status: ticket.status,
    priority: ticket.priority,
    typeId: ticket.typeId,
    typeName: ticket.typeName,
    typeIcon: ticket.typeIcon,
    title: ticket.title,
  };
}

export interface CreateTicketPayload {
  typeId: string;
  title: string;
  description?: string | null;
  priority?: TicketPriority;
  status?: TicketStatus;
  fieldValues: Record<string, TicketFieldValue>;
}

export interface UpdateTicketPayload {
  title?: string;
  description?: string;
  priority?: TicketPriority;
  status?: TicketStatus;
  fieldValues?: Record<string, TicketFieldValue>;
}

function unwrap<T>(responseData: unknown): T {
  if (responseData && typeof responseData === "object" && "data" in responseData) {
    return (responseData as { data: T }).data;
  }
  return responseData as T;
}

const typesBase = "/ticket-types";

export interface FinTicketDefaultResponse {
  typeId: string | null;
  typeName: string | null;
  eligible: boolean;
  warning: string | null;
}

class TicketService {
  async listTypes(activeOnly = false): Promise<TicketType[]> {
    const response = await apiClient.get(typesBase, { params: activeOnly ? { activeOnly: true } : undefined });
    return unwrap<TicketType[]>(response.data) ?? [];
  }

  async getFinDefault(): Promise<FinTicketDefaultResponse> {
    const response = await apiClient.get(`${typesBase}/fin-default`);
    return unwrap<FinTicketDefaultResponse>(response.data) ?? {
      typeId: null,
      typeName: null,
      eligible: false,
      warning: null,
    };
  }

  async setFinDefault(payload: { typeId?: string | null; createDefault?: boolean }): Promise<FinTicketDefaultResponse> {
    const response = await apiClient.put(`${typesBase}/fin-default`, payload);
    return unwrap<FinTicketDefaultResponse>(response.data);
  }

  async createType(payload: TicketTypePayload): Promise<TicketType> {
    const response = await apiClient.post(typesBase, payload);
    return unwrap<TicketType>(response.data);
  }

  async updateType(id: string, payload: TicketTypePayload): Promise<TicketType> {
    const response = await apiClient.put(`${typesBase}/${encodeURIComponent(id)}`, payload);
    return unwrap<TicketType>(response.data);
  }

  async deleteType(id: string): Promise<void> {
    await apiClient.delete(`${typesBase}/${encodeURIComponent(id)}`);
  }

  async getConversationTicket(conversationId: string): Promise<Ticket | null> {
    const response = await apiClient.get(`/conversations/${encodeURIComponent(conversationId)}/ticket`);
    const ticket = unwrap<Ticket | null>(response.data);
    return ticket && ticket.id ? ticket : null;
  }

  async createTicket(conversationId: string, payload: CreateTicketPayload): Promise<Ticket> {
    const response = await apiClient.post(`/conversations/${encodeURIComponent(conversationId)}/ticket`, payload);
    return unwrap<Ticket>(response.data);
  }

  async updateTicket(ticketId: string, payload: UpdateTicketPayload): Promise<Ticket> {
    const response = await apiClient.patch(`/tickets/${encodeURIComponent(ticketId)}`, payload);
    return unwrap<Ticket>(response.data);
  }

  async deleteTicket(ticketId: string): Promise<void> {
    await apiClient.delete(`/tickets/${encodeURIComponent(ticketId)}`);
  }

  async changeTicketType(ticketId: string, typeId: string): Promise<Ticket> {
    const response = await apiClient.put(`/tickets/${encodeURIComponent(ticketId)}/type`, { typeId });
    return unwrap<Ticket>(response.data);
  }
}

export function toTicketTypePayload(type: TicketType, overrides: Partial<TicketTypePayload> = {}): TicketTypePayload {
  return {
    name: type.name,
    icon: type.icon ?? null,
    description: type.description ?? null,
    active: type.active,
    fields: type.fields,
    ...overrides,
  };
}

export const ticketService = new TicketService();
