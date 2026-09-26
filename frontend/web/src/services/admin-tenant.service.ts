import { apiClient } from "./api";
import type { AdminPageResponse } from "./admin.service";

/**
 * Hình dạng response của workspace-service cho nhánh /admin/tenants — cùng shape
 * `{status, message, data}` với identity-service (xem AdminApiResponse trong admin.service.ts),
 * khai riêng ở đây vì đây là domain khác (tenant, không phải user), theo đúng quy ước "mỗi
 * domain một file" (docs/admin-frontend-plan.md mục 2).
 */
interface AdminApiResponse<T> {
  status: number;
  message: string;
  data: T;
}

export type TenantStatus = "ACTIVE" | "SUSPENDED" | "TRIAL_EXPIRED" | "DELETING" | "DELETED";
export type TenantMode = "RAG_MODE" | "WEBHOOK_MODE";

export interface AdminTenantResponse {
  id: string;
  name: string;
  slug: string;
  appId: string;
  status: TenantStatus;
  activeMode: TenantMode;
  maxAgents: number | null;
  maxChannels: number | null;
  maxKbSizeMb: number | null;
  createdAt: string | null;
  updatedAt: string | null;
  /** Mốc hết hạn khôi phục khi status=DELETING — null ở mọi trạng thái khác. */
  deletedAt: string | null;
}

export interface AdminTenantMemberResponse {
  id: string;
  userId: string;
  name: string;
  email: string;
  role: string;
  status: string;
  joinedAt: string;
}

export interface AdminTenantDetailResponse {
  tenant: AdminTenantResponse;
  members: AdminTenantMemberResponse[];
  owner: AdminTenantMemberResponse | null;
  /** true khi membership-service không phản hồi — members/owner khi đó rỗng, không phải
   *  "tenant không có thành viên nào". */
  membersUnavailable: boolean;
}

/** createdLast* chỉ tính workspace có ngày tạo; workspace cũ chưa ghi ngày tạo không nằm trong đó. */
export interface AdminTenantStatsResponse {
  total: number;
  byStatus: Record<TenantStatus, number>;
  createdLast7Days: number;
  createdLast30Days: number;
}

/** `lastInboundErrorAt` chỉ kênh TELEGRAM mới ghi; kênh khác luôn null. */
export interface AdminChannelDiagnostics {
  id: string;
  channelType: string;
  displayName: string;
  active: boolean;
  /** Khác null nghĩa là kênh đã xoá mềm — đừng tính vào số kênh đang dùng. */
  deletedAt: string | null;
  lastInboundError: string | null;
  lastInboundErrorAt: string | null;
}

/**
 * Không có trường bí mật nào (access token, refresh token, mật khẩu IMAP/SMTP) — backend lọc theo
 * danh sách trường được phép, không phải loại trừ.
 */
export interface AdminMailboxDiagnostics {
  id: string;
  provider: string;
  mailboxEmail: string;
  displayName: string | null;
  status: string;
  /** Chỉ kết nối OAuth mới có hạn token; IMAP/SMTP dùng mật khẩu nên luôn null. */
  tokenExpiresAt: string | null;
  inboundProvider: string | null;
  outboundProvider: string | null;
  channelId: string | null;
  channelActive: boolean | null;
  imapHost: string | null;
  imapPort: number | null;
  smtpHost: string | null;
  smtpPort: number | null;
  createdAt: string | null;
  updatedAt: string | null;
}

/**
 * Mỗi nguồn có cờ unavailable riêng. Khi cờ bật, danh sách rỗng nghĩa là "không đọc được", KHÔNG
 * phải "tenant không có kênh nào" — giao diện phải phân biệt hai trường hợp này.
 */
export interface AdminTenantDiagnosticsResponse {
  channels: AdminChannelDiagnostics[];
  channelsUnavailable: boolean;
  mailboxes: AdminMailboxDiagnostics[];
  mailboxesUnavailable: boolean;
}

export interface ListAdminTenantsParams {
  query?: string;
  status?: TenantStatus;
  page?: number;
  size?: number;
}

export interface ChangeTenantStatusRequest {
  status: TenantStatus;
  reason: string;
}

function toQueryString(params: Record<string, string | number | undefined>): string {
  const query = new URLSearchParams();
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== "") {
      query.append(key, String(value));
    }
  });
  const qs = query.toString();
  return qs ? `?${qs}` : "";
}

class AdminTenantService {
  async getStats(): Promise<AdminTenantStatsResponse> {
    const response = await apiClient.get<AdminApiResponse<AdminTenantStatsResponse>>("/admin/tenants/stats");
    return response.data.data;
  }

  async search(params: ListAdminTenantsParams = {}): Promise<AdminPageResponse<AdminTenantResponse>> {
    const qs = toQueryString({
      query: params.query,
      status: params.status,
      page: params.page,
      size: params.size,
    });
    const response = await apiClient.get<AdminApiResponse<AdminPageResponse<AdminTenantResponse>>>(
      `/admin/tenants${qs}`
    );
    return response.data.data;
  }

  async getById(tenantId: string): Promise<AdminTenantDetailResponse> {
    const response = await apiClient.get<AdminApiResponse<AdminTenantDetailResponse>>(
      `/admin/tenants/${tenantId}`
    );
    return response.data.data;
  }

  async getDiagnostics(tenantId: string): Promise<AdminTenantDiagnosticsResponse> {
    const response = await apiClient.get<AdminApiResponse<AdminTenantDiagnosticsResponse>>(
      `/admin/tenants/${tenantId}/diagnostics`
    );
    return response.data.data;
  }

  async changeStatus(
    tenantId: string,
    payload: ChangeTenantStatusRequest
  ): Promise<AdminTenantResponse> {
    const response = await apiClient.patch<AdminApiResponse<AdminTenantResponse>>(
      `/admin/tenants/${tenantId}/status`,
      payload
    );
    return response.data.data;
  }

  /** `reason` đi qua query param ở backend (@RequestParam), không phải body — khác 3 action còn lại. */
  async delete(tenantId: string, reason: string): Promise<AdminTenantResponse> {
    const response = await apiClient.delete<AdminApiResponse<AdminTenantResponse>>(
      `/admin/tenants/${tenantId}`,
      { params: { reason } }
    );
    return response.data.data;
  }

  async restore(tenantId: string, reason: string): Promise<AdminTenantResponse> {
    const response = await apiClient.post<AdminApiResponse<AdminTenantResponse>>(
      `/admin/tenants/${tenantId}/restore`,
      { reason }
    );
    return response.data.data;
  }
}

export const adminTenantService = new AdminTenantService();
