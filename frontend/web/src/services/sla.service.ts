import { apiClient } from "./api";

export interface SlaPolicy {
  id: string;
  name: string;
  /** Áp dụng cho team inbox không có policy riêng; không gắn inbox nào. */
  defaultPolicy: boolean;
  /** Đơn vị phút; null là không áp dụng mục tiêu đó. */
  firstResponseMinutes: number | null;
  nextResponseMinutes: number | null;
  resolutionMinutes: number | null;
  businessHoursOnly: boolean;
  active: boolean;
  inboxIds: string[];
  createdBy?: string | null;
  updatedBy?: string | null;
  createdAt?: string;
  updatedAt?: string;
}

export type SlaMetric = "FIRST_RESPONSE" | "NEXT_RESPONSE" | "RESOLUTION";
export type SlaTargetStatus = "ACTIVE" | "MET" | "BREACHED" | "CANCELLED";

/** Mục tiêu gấp nhất đang mở của một hội thoại (có trong danh sách và chi tiết hội thoại). */
export interface SlaSummary {
  metric: SlaMetric;
  status: SlaTargetStatus;
  startedAt: string;
  warnAt: string;
  dueAt: string;
}

export interface ConversationSlaTarget extends SlaSummary {
  id: string;
  targetMinutes: number;
  businessHoursOnly: boolean;
  completedAt?: string | null;
}

/** SLA đã gắn cho hội thoại (snapshot policy lúc gắn) và các mục tiêu. */
export interface ConversationSla {
  conversationId: string;
  policyId?: string | null;
  policyName?: string | null;
  removed: boolean;
  attachedAt: string;
  removedAt?: string | null;
  targets: ConversationSlaTarget[];
}

export interface SlaPolicyPayload {
  name: string;
  defaultPolicy: boolean;
  firstResponseMinutes: number | null;
  nextResponseMinutes: number | null;
  resolutionMinutes: number | null;
  businessHoursOnly: boolean;
  active: boolean;
  inboxIds: string[];
}

function unwrap<T>(responseData: unknown): T {
  if (responseData && typeof responseData === "object" && "data" in responseData) {
    return (responseData as { data: T }).data;
  }
  return responseData as T;
}

const base = "/sla-policies";

class SlaService {
  async listPolicies(): Promise<SlaPolicy[]> {
    const response = await apiClient.get(base);
    return unwrap<SlaPolicy[]>(response.data) ?? [];
  }

  async createPolicy(payload: SlaPolicyPayload): Promise<SlaPolicy> {
    const response = await apiClient.post(base, payload);
    return unwrap<SlaPolicy>(response.data);
  }

  async updatePolicy(id: string, payload: SlaPolicyPayload): Promise<SlaPolicy> {
    const response = await apiClient.put(`${base}/${encodeURIComponent(id)}`, payload);
    return unwrap<SlaPolicy>(response.data);
  }

  async deletePolicy(id: string): Promise<void> {
    await apiClient.delete(`${base}/${encodeURIComponent(id)}`);
  }

  /** null nếu hội thoại chưa từng được gắn SLA. */
  async getConversationSla(conversationId: string): Promise<ConversationSla | null> {
    const response = await apiClient.get(`/conversations/${encodeURIComponent(conversationId)}/sla`);
    const sla = unwrap<ConversationSla | null>(response.data);
    return sla && Array.isArray(sla.targets) ? sla : null;
  }

  /** Gỡ SLA khỏi hội thoại (quyền inbox:remove_sla). */
  async removeConversationSla(conversationId: string): Promise<ConversationSla> {
    const response = await apiClient.delete(`/conversations/${encodeURIComponent(conversationId)}/sla`);
    return unwrap<ConversationSla>(response.data);
  }
}

/** Payload đầy đủ từ một policy (API sửa cần gửi đủ trường). */
export function toSlaPayload(policy: SlaPolicy, overrides: Partial<SlaPolicyPayload> = {}): SlaPolicyPayload {
  return {
    name: policy.name,
    defaultPolicy: policy.defaultPolicy,
    firstResponseMinutes: policy.firstResponseMinutes,
    nextResponseMinutes: policy.nextResponseMinutes,
    resolutionMinutes: policy.resolutionMinutes,
    businessHoursOnly: policy.businessHoursOnly,
    active: policy.active,
    inboxIds: policy.inboxIds,
    ...overrides,
  };
}

export const slaService = new SlaService();
