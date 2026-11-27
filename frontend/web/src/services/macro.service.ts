import { apiClient } from "./api";

export type MacroVisibility = "SHARED" | "PERSONAL";

export type MacroActionType = "ASSIGN_TEAMMATE" | "ASSIGN_TEAM_INBOX" | "ADD_TAG" | "SET_STATUS";

export interface MacroAction {
  type: MacroActionType;
  params: Record<string, string>;
}

export interface Macro {
  id: string;
  name: string;
  /** Plain text, biến dạng token {{key}} hoặc {{key|fallback}}. */
  body?: string | null;
  visibility: MacroVisibility;
  ownerId?: string | null;
  actions: MacroAction[];
  /** Chỉ có ý nghĩa với macro SHARED. Rỗng nghĩa là dùng được ở mọi team inbox. */
  inboxIds: string[];
  usageCount: number;
  lastUsedAt?: string | null;
  createdBy?: string | null;
  updatedBy?: string | null;
  createdAt?: string;
  updatedAt?: string;
}

export interface MacroVariable {
  key: string;
  label: string;
  description: string;
}

export interface MacroPayload {
  name: string;
  body?: string | null;
  actions?: MacroAction[];
  /** Bị backend bỏ qua với macro PERSONAL. */
  inboxIds?: string[];
}

export interface MacroListFilter {
  /** true khi gọi từ composer: lọc macro shared theo phạm vi inboxId. */
  scoped?: boolean;
  inboxId?: string | null;
  visibility?: MacroVisibility;
  search?: string;
}

function unwrap<T>(responseData: unknown): T {
  if (responseData && typeof responseData === "object" && "data" in responseData) {
    return (responseData as { data: T }).data;
  }
  return responseData as T;
}

const base = "/macros";

class MacroService {
  async list(filter: MacroListFilter = {}): Promise<Macro[]> {
    const params: Record<string, string> = {};
    if (filter.scoped) params.scoped = "true";
    if (filter.inboxId) params.inboxId = filter.inboxId;
    if (filter.visibility) params.visibility = filter.visibility;
    if (filter.search?.trim()) params.search = filter.search.trim();
    const response = await apiClient.get(base, { params });
    return unwrap<Macro[]>(response.data) ?? [];
  }

  async get(id: string): Promise<Macro> {
    const response = await apiClient.get(`${base}/${encodeURIComponent(id)}`);
    return unwrap<Macro>(response.data);
  }

  async listVariables(): Promise<MacroVariable[]> {
    const response = await apiClient.get(`${base}/variables`);
    return unwrap<MacroVariable[]>(response.data) ?? [];
  }

  async create(visibility: MacroVisibility, payload: MacroPayload): Promise<Macro> {
    const response = await apiClient.post(`${base}/${segment(visibility)}`, payload);
    return unwrap<Macro>(response.data);
  }

  async update(visibility: MacroVisibility, id: string, payload: MacroPayload): Promise<Macro> {
    const response = await apiClient.put(`${base}/${segment(visibility)}/${encodeURIComponent(id)}`, payload);
    return unwrap<Macro>(response.data);
  }

  async remove(visibility: MacroVisibility, id: string): Promise<void> {
    await apiClient.delete(`${base}/${segment(visibility)}/${encodeURIComponent(id)}`);
  }

  async recordUsage(id: string): Promise<void> {
    await apiClient.post(`${base}/${encodeURIComponent(id)}/usage`);
  }
}

/** Path tách /shared và /personal để api-gateway kiểm tra đúng permission. */
function segment(visibility: MacroVisibility): "shared" | "personal" {
  return visibility === "SHARED" ? "shared" : "personal";
}

export const macroService = new MacroService();
