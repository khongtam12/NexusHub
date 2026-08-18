import { apiClient } from "./api";

export type ContactType = "GUEST" | "IDENTIFIED";
export type ContactStatus = "ACTIVE" | "MERGED" | "BLOCKED";
export type ChannelType = "WEB_WIDGET" | "TELEGRAM" | "FB_MESSENGER" | "ZALO" | "EMAIL";

export interface ContactResponse {
  id: string;
  tenantId: string;
  name?: string;
  email?: string;
  phone?: string;
  avatarUrl?: string;
  company?: string;
  type: ContactType;
  status: ContactStatus;
  lastActivityAt?: string | null;
}

export interface ContactChannelResponse {
  id: string;
  channelType: ChannelType;
  externalUserId: string;
}

export interface ContactNoteResponse {
  id: string;
  authorId: string;
  content: string;
  createdAt: string;
}

export interface PageResponse<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
  numberOfElements: number;
  first: boolean;
  last: boolean;
}

export interface ListContactsParams {
  tenantId: string;
  status?: ContactStatus;
  type?: ContactType;
  q?: string;
  page?: number;
  size?: number;
}

export interface UpdateContactRequest {
  name?: string;
  email?: string;
  phone?: string;
  avatarUrl?: string;
  company?: string;
}

export interface IdentifyContactRequest {
  name?: string;
  email?: string;
  phone?: string;
}

export interface CreateContactNoteRequest {
  authorId: string;
  content: string;
}

class ContactService {
  async listContacts(params: ListContactsParams): Promise<PageResponse<ContactResponse>> {
    const query = new URLSearchParams();
    query.append("tenantId", params.tenantId);
    if (params.status) query.append("status", params.status);
    if (params.type) query.append("type", params.type);
    if (params.q) query.append("q", params.q);
    if (params.page !== undefined) query.append("page", String(params.page));
    if (params.size !== undefined) query.append("size", String(params.size));

    const response = await apiClient.get<PageResponse<ContactResponse>>(
      `/contacts?${query.toString()}`
    );
    return response.data;
  }

  async getContactById(id: string): Promise<ContactResponse> {
    const response = await apiClient.get<ContactResponse>(`/contacts/${id}`);
    return response.data;
  }

  async getContactChannels(id: string): Promise<ContactChannelResponse[]> {
    const response = await apiClient.get<ContactChannelResponse[]>(`/contacts/${id}/channels`);
    return response.data || [];
  }

  async getContactNotes(id: string): Promise<ContactNoteResponse[]> {
    const response = await apiClient.get<ContactNoteResponse[]>(`/contacts/${id}/notes`);
    return response.data || [];
  }

  async addContactNote(id: string, payload: CreateContactNoteRequest): Promise<ContactNoteResponse> {
    const response = await apiClient.post<ContactNoteResponse>(`/contacts/${id}/notes`, payload);
    return response.data;
  }

  async updateContact(id: string, payload: UpdateContactRequest): Promise<ContactResponse> {
    const response = await apiClient.patch<ContactResponse>(`/contacts/${id}`, payload);
    return response.data;
  }

  async identifyContact(id: string, payload: IdentifyContactRequest): Promise<ContactResponse> {
    const response = await apiClient.post<ContactResponse>(`/contacts/${id}/identify`, payload);
    return response.data;
  }

  async deleteContact(id: string): Promise<void> {
    await apiClient.delete(`/contacts/${id}`);
  }
}

export const contactService = new ContactService();
