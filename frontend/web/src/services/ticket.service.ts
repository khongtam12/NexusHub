import { apiClient } from "./api";

export type TicketFieldType = "TEXT" | "NUMBER" | "SELECT" | "DATE" | "BOOLEAN";
export type TicketStatus = "SUBMITTED" | "IN_PROGRESS" | "WAITING_ON_CUSTOMER" | "RESOLVED";
export type TicketPriority = "LOW" | "NORMAL" | "HIGH" | "URGENT";
export type TicketSource = "AGENT" | "EMAIL_AUTO";

/** Trường tuỳ chỉnh của loại ticket. key do server sinh; trường mới gửi key rỗng. */
export interface TicketFieldDefinition {
  key: string;
  label: string;
  type: TicketFieldType;
  required: boolean;
  /** Chỉ dùng cho SELECT. */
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
  /** Key các trường bắt buộc chưa có giá trị (ví dụ ticket tạo tự động từ email). */
  missingRequiredFields: string[];
  source: TicketSource;
  createdBy?: string | null;
  createdAt: string;
  updatedAt?: string | null;
  resolvedAt?: string | null;
}

/** Tóm tắt ticket gắn trong danh sách/chi tiết hội thoại. */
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

/** Bộ lọc của view Tickets. status: OPEN (mặc định, các trạng thái chưa xử lý xong), ALL, hoặc một trạng thái. */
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

/** Trường nào bỏ trống thì giữ nguyên. fieldValues (nếu gửi) thay toàn bộ giá trị trường tuỳ chỉnh. */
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

class TicketService {
  /** activeOnly=true khi agent chọn loại để tạo ticket. */
  async listTypes(activeOnly = false): Promise<TicketType[]> {
    const response = await apiClient.get(typesBase, { params: activeOnly ? { activeOnly: true } : undefined });
    return unwrap<TicketType[]>(response.data) ?? [];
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

  /** null nếu hội thoại chưa là ticket. */
  async getConversationTicket(conversationId: string): Promise<Ticket | null> {
    const response = await apiClient.get(`/conversations/${encodeURIComponent(conversationId)}/ticket`);
    return unwrap<Ticket | null>(response.data) ?? null;
  }

  /** Chuyển hội thoại thành ticket (quyền inbox:reply_conversations). */
  async createTicket(conversationId: string, payload: CreateTicketPayload): Promise<Ticket> {
    const response = await apiClient.post(`/conversations/${encodeURIComponent(conversationId)}/ticket`, payload);
    return unwrap<Ticket>(response.data);
  }

  async updateTicket(ticketId: string, payload: UpdateTicketPayload): Promise<Ticket> {
    const response = await apiClient.patch(`/tickets/${encodeURIComponent(ticketId)}`, payload);
    return unwrap<Ticket>(response.data);
  }

  /** Đổi loại ticket (quyền inbox:change_ticket_type). */
  async changeTicketType(ticketId: string, typeId: string): Promise<Ticket> {
    const response = await apiClient.put(`/tickets/${encodeURIComponent(ticketId)}/type`, { typeId });
    return unwrap<Ticket>(response.data);
  }
}

/** Payload đầy đủ từ một loại ticket (API sửa cần gửi đủ trường). */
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
