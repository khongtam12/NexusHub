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
