import { apiClient } from "./api";

/**
 * Hình dạng response thật của identity-service cho nhánh /admin —
 * `{status, message, data}`, KHÔNG phải `{code, message, data}` mà `ApiResponse<T>` trong
 * ./api.ts khai (xem Đ3 trong docs/admin-frontend-plan.md). Tự khai riêng ở đây, giống cách
 * auth.service.ts đã làm với BackendResponse, để không lẫn với kiểu cũ.
 */
interface AdminApiResponse<T> {
  status: number;
  message: string;
  data: T;
}

/**
 * Khớp iuh.fit.identityservice.dto.response.PageResponse (record) — CHÚ Ý: đây là field
 * "page", không phải "number" như PageResponse trong contact.service.ts (khác endpoint,
 * khác hình dạng, dù trùng tên). Không dùng chung type đó.
 */
export interface AdminPageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export type SystemRole = "USER" | "SUPPORT_ADMIN" | "SUPER_ADMIN";
export type UserStatus = "PENDING_VERIFICATION" | "ACTIVE" | "SUSPENDED";
export type AdminAuditAction =
  | "BOOTSTRAP_SUPER_ADMIN"
  | "CREATE_ADMIN_ACCOUNT"
  | "CHANGE_SYSTEM_ROLE"
  | "SUSPEND_USER"
  | "ACTIVATE_USER"
  | "FORCE_LOGOUT"
  | "ADMIN_ACCESS_DENIED"
  | "SUSPEND_TENANT"
  | "ACTIVATE_TENANT"
  | "DELETE_TENANT"
  | "RESTORE_TENANT"
  | "UPDATE_TENANT_QUOTA"
  | "SEND_PASSWORD_RESET";
export type AdminAuditOutcome = "SUCCESS" | "DENIED" | "FAILED";

export interface AdminUserResponse {
  id: string;
  email: string;
  firstName: string | null;
  lastName: string | null;
  avatarUrl: string | null;
  systemRole: SystemRole;
  status: UserStatus;
  lastActiveTenantId: string | null;
  /** null với tài khoản tạo trước khi thêm cột — hiển thị dấu gạch, không "Invalid Date". */
  createdAt: string | null;
  updatedAt: string | null;
}

export interface TenantMembershipResponse {
  id: string;
  tenantId: string;
  role: string;
  status: string;
  joinedAt: string;
}

export interface AdminUserDetailResponse {
  user: AdminUserResponse;
  memberships: TenantMembershipResponse[];
  /** true khi membership-service không phản hồi — memberships khi đó rỗng, không phải "user
   *  không có workspace nào". Hiển thị cảnh báo suy giảm, không hiển thị rỗng như bình thường. */
  membershipsUnavailable: boolean;
}

export interface AdminAuditLogResponse {
  id: string;
  actorUserId: string | null;
  actorEmail: string | null;
  actorRole: SystemRole | null;
  action: AdminAuditAction;
  targetType: string | null;
  targetId: string | null;
  valueBefore: string | null;
  valueAfter: string | null;
  reason: string | null;
  outcome: AdminAuditOutcome;
  ipAddress: string | null;
  userAgent: string | null;
  createdAt: string;
}

/** createdLast* chỉ tính tài khoản có ngày tạo; tài khoản cũ chưa ghi ngày tạo không nằm trong đó. */
export interface AdminUserStatsResponse {
  total: number;
  byStatus: Record<UserStatus, number>;
  byRole: Record<SystemRole, number>;
  createdLast7Days: number;
  createdLast30Days: number;
}

export interface ListAdminUsersParams {
  query?: string;
  status?: UserStatus;
  systemRole?: SystemRole;
  page?: number;
  size?: number;
}

export interface ListAdminAuditLogsParams {
  actorUserId?: string;
  action?: AdminAuditAction;
  /** ISO-8601 datetime đầy đủ (vd 2026-09-19T00:00:00), backend khai ISO.DATE_TIME — gửi
   *  YYYY-MM-DD trơn sẽ bị từ chối parse. */
  from?: string;
  to?: string;
  page?: number;
  size?: number;
}

export interface ChangeSystemRoleRequest {
  systemRole: SystemRole;
  reason: string;
}

export interface ChangeUserStatusRequest {
  status: UserStatus;
  reason: string;
}

/** Tài khoản vận hành chỉ có hai vai trò admin; backend từ chối USER (ADMIN_ROLE_NOT_ADMIN). */
export interface CreateAdminAccountRequest {
  email: string;
  password: string;
  firstName?: string;
  lastName?: string;
  systemRole: Exclude<SystemRole, "USER">;
  reason: string;
}

export interface ForceLogoutRequest {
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

class AdminService {
  async getUserStats(): Promise<AdminUserStatsResponse> {
    const response = await apiClient.get<AdminApiResponse<AdminUserStatsResponse>>("/admin/users/stats");
    return response.data.data;
  }

  async listUsers(params: ListAdminUsersParams = {}): Promise<AdminPageResponse<AdminUserResponse>> {
    const qs = toQueryString({
      query: params.query,
      status: params.status,
      systemRole: params.systemRole,
      page: params.page,
      size: params.size,
    });
    const response = await apiClient.get<AdminApiResponse<AdminPageResponse<AdminUserResponse>>>(
      `/admin/users${qs}`
    );
    return response.data.data;
  }

  async getUserById(userId: string): Promise<AdminUserDetailResponse> {
    const response = await apiClient.get<AdminApiResponse<AdminUserDetailResponse>>(
      `/admin/users/${userId}`
    );
    return response.data.data;
  }

  async changeSystemRole(
    userId: string,
    payload: ChangeSystemRoleRequest
  ): Promise<AdminUserResponse> {
    const response = await apiClient.patch<AdminApiResponse<AdminUserResponse>>(
      `/admin/users/${userId}/system-role`,
      payload
    );
    return response.data.data;
  }

  async changeStatus(userId: string, payload: ChangeUserStatusRequest): Promise<AdminUserResponse> {
    const response = await apiClient.patch<AdminApiResponse<AdminUserResponse>>(
      `/admin/users/${userId}/status`,
      payload
    );
    return response.data.data;
  }

  async createAdminAccount(payload: CreateAdminAccountRequest): Promise<AdminUserResponse> {
    const response = await apiClient.post<AdminApiResponse<AdminUserResponse>>("/admin/accounts", payload);
    return response.data.data;
  }

  async forceLogout(userId: string, payload: ForceLogoutRequest): Promise<void> {
    await apiClient.post<AdminApiResponse<null>>(`/admin/users/${userId}/force-logout`, payload);
  }

  /** Mã chỉ tới hộp thư của user; admin không bao giờ thấy mã hay mật khẩu mới. */
  async sendPasswordReset(userId: string, payload: ForceLogoutRequest): Promise<void> {
    await apiClient.post<AdminApiResponse<null>>(`/admin/users/${userId}/send-password-reset`, payload);
  }

  async listAuditLogs(
    params: ListAdminAuditLogsParams = {}
  ): Promise<AdminPageResponse<AdminAuditLogResponse>> {
    const qs = toQueryString({
      actorUserId: params.actorUserId,
      action: params.action,
      from: params.from,
      to: params.to,
      page: params.page,
      size: params.size,
    });
    const response = await apiClient.get<AdminApiResponse<AdminPageResponse<AdminAuditLogResponse>>>(
      `/admin/audit-logs${qs}`
    );
    return response.data.data;
  }
}

export const adminService = new AdminService();
