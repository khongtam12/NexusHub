import { apiClient } from "./api";
import type { TagResponse } from "./tag.service";

export type ContactType = "GUEST" | "IDENTIFIED";
export type ContactStatus = "ACTIVE" | "ARCHIVED" | "MERGED" | "BLOCKED";
export type ChannelType = "WEB_WIDGET" | "TELEGRAM" | "FB_MESSENGER" | "INSTAGRAM" | "ZALO" | "ZALO_BOT" | "EMAIL";
export type AttributeValue = string | number | boolean | null;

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

export interface ContactResponse {
  id: string;
  tenantId: string;
  name?: string;
  email?: string;
  phone?: string;
  avatarUrl?: string;
  companyId?: string | null;
  companyName?: string | null;
  type: ContactType;
  status: ContactStatus;
  emailSubscribed: boolean;
  createdAt?: string;
  lastActivityAt?: string | null;
  customAttributes?: Record<string, AttributeValue>;
  channels?: ContactChannelResponse[];
  tags?: TagResponse[];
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

/** Optional list/export filters; they combine with AND. */
export interface ContactFilterParams {
  status?: ContactStatus;
  type?: ContactType;
  q?: string;
  /** Contacts carrying any of these tags. */
  tagIds?: string[];
  /** Contacts created within the last N days (server clock). */
  createdWithinDays?: number;
  /** Contacts with activity within the last N days (server clock). */
  activeWithinDays?: number;
}

export interface ListContactsParams extends ContactFilterParams {
  tenantId: string;
  page?: number;
  size?: number;
}

export interface UpdateContactRequest {
  name?: string;
  email?: string;
  phone?: string;
  avatarUrl?: string;
  emailSubscribed?: boolean;
}

export interface CreateContactRequest {
  name?: string;
  email?: string;
  phone?: string;
  companyId?: string;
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

export interface BulkTargetRequest {
  contactIds?: string[];
  segmentId?: string;
}

export interface BulkActionResult {
  affected: number;
}

export interface ImportRowResult {
  rowIndex: number;
  name?: string;
  email?: string;
  phone?: string;
  companyName?: string;
  /** Doc tu cot "status"/"type" trong CSV (co the undefined) - chi duoc ap dung khi decision = CREATE. */
  contactStatus?: string;
  contactType?: string;
  status: "NEW" | "DUPLICATE" | "DUPLICATE_IN_FILE" | "INVALID";
  matchedContactId?: string;
  matchedContactName?: string;
  matchedContactEmail?: string;
  matchedContactPhone?: string;
  matchedContactCompanyName?: string;
  duplicateOfRowIndex?: number;
  errors?: string[];
}

export interface ImportPreviewResponse {
  rows: ImportRowResult[];
  newCount: number;
  duplicateCount: number;
  duplicateInFileCount: number;
  invalidCount: number;
}

export interface ImportCommitRow {
  rowIndex: number;
  name?: string;
  email?: string;
  phone?: string;
  companyName?: string;
  contactStatus?: string;
  contactType?: string;
  decision: "CREATE" | "UPDATE" | "SKIP";
  matchedContactId?: string;
  fieldsToUpdate?: string[];
}

export interface ImportCommitResult {
  created: number;
  updated: number;
  skipped: number;
  failed: number;
  errors: { rowIndex: number; message: string }[];
}

export interface ExportContactsParams extends ContactFilterParams {
  segmentId?: string;
}

function appendFilterParams(query: URLSearchParams, params: ContactFilterParams): void {
  if (params.status) query.append("status", params.status);
  if (params.type) query.append("type", params.type);
  if (params.q) query.append("q", params.q);
  params.tagIds?.forEach((tagId) => query.append("tagId", tagId));
  if (params.createdWithinDays !== undefined) query.append("createdWithinDays", String(params.createdWithinDays));
  if (params.activeWithinDays !== undefined) query.append("activeWithinDays", String(params.activeWithinDays));
}

class ContactService {
  async listContacts(params: ListContactsParams): Promise<PageResponse<ContactResponse>> {
    const query = new URLSearchParams();
    query.append("tenantId", params.tenantId);
    appendFilterParams(query, params);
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

  async getContactsByIds(ids: string[]): Promise<ContactResponse[]> {
    const response = await apiClient.post<ContactResponse[]>("/contacts/batch", ids);
    return response.data || [];
  }

  async createContact(payload: CreateContactRequest): Promise<ContactResponse> {
    const response = await apiClient.post<ContactResponse>("/contacts", payload);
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

  async linkCompany(id: string, companyId: string | null): Promise<ContactResponse> {
    const response = await apiClient.put<ContactResponse>(`/contacts/${id}/company`, { companyId });
    return response.data;
  }

  async updateAttributes(id: string, attributes: Record<string, AttributeValue>): Promise<ContactResponse> {
    const response = await apiClient.patch<ContactResponse>(`/contacts/${id}/attributes`, attributes);
    return response.data;
  }

  async assignTag(id: string, tagId: string, createdBy?: string): Promise<TagResponse> {
    const query = createdBy ? `?createdBy=${encodeURIComponent(createdBy)}` : "";
    const response = await apiClient.post<TagResponse>(`/contacts/${id}/tags/${tagId}${query}`);
    return response.data;
  }

  async unassignTag(id: string, tagId: string): Promise<void> {
    await apiClient.delete(`/contacts/${id}/tags/${tagId}`);
  }

  async listContactTags(id: string): Promise<TagResponse[]> {
    const response = await apiClient.get<TagResponse[]>(`/contacts/${id}/tags`);
    return response.data || [];
  }

  async bulkArchive(payload: BulkTargetRequest): Promise<BulkActionResult> {
    const response = await apiClient.post<BulkActionResult>("/contacts/bulk/archive", payload);
    return response.data;
  }

  async bulkUnarchive(payload: BulkTargetRequest): Promise<BulkActionResult> {
    const response = await apiClient.post<BulkActionResult>("/contacts/bulk/unarchive", payload);
    return response.data;
  }

  async bulkSubscribe(payload: BulkTargetRequest): Promise<BulkActionResult> {
    const response = await apiClient.post<BulkActionResult>("/contacts/bulk/subscribe", payload);
    return response.data;
  }

  async bulkUnsubscribe(payload: BulkTargetRequest): Promise<BulkActionResult> {
    const response = await apiClient.post<BulkActionResult>("/contacts/bulk/unsubscribe", payload);
    return response.data;
  }

  async bulkAssignTag(tagId: string, payload: BulkTargetRequest, createdBy?: string): Promise<BulkActionResult> {
    const query = createdBy ? `?createdBy=${encodeURIComponent(createdBy)}` : "";
    const response = await apiClient.post<BulkActionResult>(`/contacts/bulk/tags/${tagId}${query}`, payload);
    return response.data;
  }

  async bulkUnassignTag(tagId: string, payload: BulkTargetRequest): Promise<BulkActionResult> {
    const response = await apiClient.delete<BulkActionResult>(`/contacts/bulk/tags/${tagId}`, { data: payload });
    return response.data;
  }

  async previewImport(file: File): Promise<ImportPreviewResponse> {
    const formData = new FormData();
    formData.append("file", file);
    const response = await apiClient.post<ImportPreviewResponse>("/contacts/import/preview", formData);
    return response.data;
  }

  async commitImport(rows: ImportCommitRow[]): Promise<ImportCommitResult> {
    const response = await apiClient.post<ImportCommitResult>("/contacts/import/commit", { rows });
    return response.data;
  }

  /** Tra ve Blob de UI tu tao link tai file (backend can X-Tenant-Id header, khong the dung <a href> tho). */
  async exportContacts(params: ExportContactsParams): Promise<Blob> {
    const query = new URLSearchParams();
    appendFilterParams(query, params);
    if (params.segmentId) query.append("segmentId", params.segmentId);

    const response = await apiClient.get(`/contacts/export?${query.toString()}`, {
      responseType: "blob",
    });
    return response.data;
  }
}

export const contactService = new ContactService();
