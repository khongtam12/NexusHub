import { apiClient } from "./api";
import type { AdminPageResponse } from "./admin.service";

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
  planCode: string | null;
  planName: string | null;
  subscriptionStatus: string | null;
  maxAgents: number | null;
  maxChannels: number | null;
  maxKbSizeMb: number | null;
  createdAt: string | null;
  updatedAt: string | null;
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
  membersUnavailable: boolean;
}

export interface AdminTenantStatsResponse {
  total: number;
  byStatus: Record<TenantStatus, number>;
  createdLast7Days: number;
  createdLast30Days: number;
}

export interface AdminChannelDiagnostics {
  id: string;
  channelType: string;
  displayName: string;
  active: boolean;
  deletedAt: string | null;
  lastInboundError: string | null;
  lastInboundErrorAt: string | null;
}

export interface AdminMailboxDiagnostics {
  id: string;
  provider: string;
  mailboxEmail: string;
  displayName: string | null;
  status: string;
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

export interface AdminSubscriptionQuotaItem {
  quotaKey: string;
  label: string;
  unit: string;
  used: number | null;
  limit: number | null;
  unlimited: boolean;
  available: boolean;
  exceeded: boolean;
}

export interface AdminTenantSubscriptionOverview {
  subscriptionId: string;
  tenantId: string;
  planCode: string;
  planName: string;
  planVersion: number;
  storedStatus: string;
  effectiveStatus: string;
  suspendedFromStatus: string | null;
  billingCycle: "MONTHLY" | "ANNUAL" | null;
  trialStartedAt: string | null;
  trialEndsAt: string | null;
  trialConsumedAt: string | null;
  currentPeriodStart: string | null;
  currentPeriodEnd: string | null;
  cancelAtPeriodEnd: boolean;
  scheduledPlanCode: string | null;
}

export interface AdminTenantSubscriptionChange {
  id: string;
  targetPlanCode: string;
  targetPlanVersion: number;
  targetBillingCycle: "MONTHLY" | "ANNUAL";
  changeType: string;
  status: string;
  effectiveAt: string;
  requestedByUserId: string | null;
  requestedAt: string;
}

export interface AdminTenantSubscriptionResponse {
  configured: boolean;
  tenantId: string;
  effectiveStatus: string;
  accessMode: "FULL" | "EXPIRED_RECOVERY" | "SUSPENDED_LOCKED" | "NOT_CONFIGURED";
  overview: AdminTenantSubscriptionOverview | null;
  scheduledChange: AdminTenantSubscriptionChange | null;
  quotas: AdminSubscriptionQuotaItem[];
}

export interface AdminTenantDiagnosticsResponse {
  channels: AdminChannelDiagnostics[];
  channelsUnavailable: boolean;
  mailboxes: AdminMailboxDiagnostics[];
  mailboxesUnavailable: boolean;
}

export type DiagnosticsConnectionType = "CHANNEL" | "MAILBOX";

export interface AdminGlobalDiagnosticsItem {
  id: string;
  tenantId: string;
  tenantName: string;
  type: DiagnosticsConnectionType;
  name: string;
  provider: string;
  status: string;
  hasIssue: boolean;
  issueSeverity: "ERROR" | "WARNING" | null;
  issueMessage: string | null;
  issueAt: string | null;
}

export interface AdminGlobalDiagnosticsResponse {
  items: AdminGlobalDiagnosticsItem[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  totalConnections: number;
  issueCount: number;
  totalChannels: number;
  activeChannels: number;
  totalMailboxes: number;
  connectedMailboxes: number;
  partialFailures: number;
  availableProviders: string[];
}

export interface ListGlobalDiagnosticsParams {
  query?: string;
  type?: DiagnosticsConnectionType;
  provider?: string;
  issuesOnly?: boolean;
  page?: number;
  size?: number;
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

export interface UpdateTenantQuotaRequest {
  activeMode: TenantMode;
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

  async getSubscription(tenantId: string): Promise<AdminTenantSubscriptionResponse> {
    const response = await apiClient.get<AdminApiResponse<AdminTenantSubscriptionResponse>>(
      `/admin/tenants/${tenantId}/subscription`
    );
    return response.data.data;
  }

  async suspendSubscription(
    tenantId: string,
    reason: string
  ): Promise<AdminTenantSubscriptionResponse> {
    const response = await apiClient.post<AdminApiResponse<AdminTenantSubscriptionResponse>>(
      `/admin/tenants/${tenantId}/subscription/suspend`,
      { reason }
    );
    return response.data.data;
  }

  async liftSubscriptionSuspension(
    tenantId: string,
    reason: string
  ): Promise<AdminTenantSubscriptionResponse> {
    const response = await apiClient.post<AdminApiResponse<AdminTenantSubscriptionResponse>>(
      `/admin/tenants/${tenantId}/subscription/lift-suspension`,
      { reason }
    );
    return response.data.data;
  }

  async getGlobalDiagnostics(
    params: ListGlobalDiagnosticsParams = {}
  ): Promise<AdminGlobalDiagnosticsResponse> {
    const qs = toQueryString({
      query: params.query,
      type: params.type,
      provider: params.provider,
      issuesOnly: params.issuesOnly ? "true" : undefined,
      page: params.page,
      size: params.size,
    });
    const response = await apiClient.get<AdminApiResponse<AdminGlobalDiagnosticsResponse>>(
      `/admin/diagnostics${qs}`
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

  async updateQuota(
    tenantId: string,
    payload: UpdateTenantQuotaRequest
  ): Promise<AdminTenantResponse> {
    const response = await apiClient.patch<AdminApiResponse<AdminTenantResponse>>(
      `/admin/tenants/${tenantId}/quota`,
      payload
    );
    return response.data.data;
  }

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
