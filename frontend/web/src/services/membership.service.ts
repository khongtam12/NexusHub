import { apiClient } from "./api";

export interface PermissionItem {
  key: string;
  label: string;
  category?: string; // e.g., "Conversations", "Views", "Phone", "Macros"
  indented?: boolean;
  liteAllowed?: boolean; // Tự động đánh dấu quyền tương thích với Lite Seat từ Backend/Schema API
  readOnly?: boolean;
}

export interface ModulePermissionSchema {
  key: string;
  name: string;
  description?: string;
  icon?: string;
  controlType?: string;
  options?: Array<{ value: string; label: string }>;
  permissions?: PermissionItem[];
}

export interface InvitationRequest {
  tenantId: string;
  invitedBy: string;
  email?: string;
  emails?: string[];
  primaryInbox?: string;
  secondaryInbox?: string;
  nameInvited?: string;
  seatType?: "FULL_SEAT" | "LITE_SEAT";
  role?: "OWNER" | "ADMIN" | "AGENT" | "MEMBER" | "CUSTOM";
  customRoleId?: string;
  customPermissions?: Record<string, any>;
  overrideRolePermissions?: boolean;
}

export interface AcceptInvitationResponse {
  tenantId: string;
}

export interface PendingInvitation {
  id: string;
  tenantId: string;
  email: string;
  invitedBy: string;
  invitedByName?: string | null;
  role: "OWNER" | "ADMIN" | "AGENT" | "MEMBER" | "CUSTOM";
  seatType: "FULL_SEAT" | "LITE_SEAT";
  status: "PENDING" | "ACCEPTED" | "EXPIRED";
  customRoleId?: string;
  customRoleName?: string;
  expiresAt: string;
  expired?: boolean;
  createdAt?: string;
}

export interface BulkInvitationItemPayload {
  email: string;
  name?: string;
  role?: "ADMIN" | "AGENT";
  seatType?: "FULL_SEAT" | "LITE_SEAT";
  customRoleId?: string;
}

export interface BulkInvitationResponse {
  sentCount: number;
  skippedDuplicates: string[];
  errors: Array<{ row: number; email: string; reason: string }>;
  sentInvites: Array<{ email: string; inviteLink: string }>;
}

export interface Teammate {
  id: string;
  tenantId: string;
  userId: string;
  agentId?: string;
  name: string;
  email: string;
  avatarUrl?: string;
  role: "OWNER" | "ADMIN" | "AGENT" | "MEMBER" | "CUSTOM";
  roleLabel?: string;
  customRoleId?: string | null;
  customRoleName?: string | null;
  status: "ACTIVE" | "SUSPENDED";
  seatType: "FULL_SEAT" | "LITE_SEAT";
  copilotAccess: "Unlimited" | "Off";
  permissionSummary: string;
  teams?: string[];
  teamIds?: string[];
  twoFactorEnabled?: boolean;
  alias?: string;
  customPermissions?: Record<string, any>;
  effectivePermissions?: Record<string, any>;
  joinedAt?: string;
}

export interface PagedTeammatesResponse {
  items: Teammate[];
  total: number;
  page: number;
  pageSize: number;
  activeCount: number;
  suspendedCount: number;
}

export interface GetTeammatesPagedParams {
  query?: string;
  status?: "ACTIVE" | "SUSPENDED";
  seatType?: "FULL_SEAT" | "LITE_SEAT";
  copilotAccess?: string;
  teamInboxId?: string;
  sortBy?: "name" | "joinedAt" | "role";
  sortDir?: "asc" | "desc";
  page?: number;
  pageSize?: number;
}

export interface QuickUpdateTeammatePayload {
  status?: "ACTIVE" | "SUSPENDED";
  copilotAccess?: "UNLIMITED_USAGE" | "OFF";
}

export interface TeamInboxOption {
  id: string;
  name: string;
  isArchived?: boolean;
}

export interface UserMembership {
  id: string;
  tenantId: string;
  userId: string;
  role: "OWNER" | "ADMIN" | "AGENT" | "MEMBER" | "CUSTOM";
  status: "ACTIVE" | "SUSPENDED" | "PENDING_INVITATION";
  seatType?: "FULL_SEAT" | "LITE_SEAT";
  joinedAt?: string;
  customRole?: { id: string; name: string } | null;
}

export interface GetTeammatesParams {
  query?: string;
  status?: string;
  seatType?: string;
  copilotAccess?: string;
  alias?: string;
  limit?: number;
}

export const DEFAULT_PERMISSION_CATALOG: ModulePermissionSchema[] = [
  {
    key: "copilot",
    name: "Copilot",
    icon: "bot",
    controlType: "BOOLEAN",
    options: [
      { value: "OFF", label: "Off" },
      {
        value: "UNLIMITED_USAGE",
        label: "Unlimited usage",
      },
    ],
    permissions: [],
  },
  {
    key: "conversation_access",
    name: "Conversation access",
    icon: "inbox",
    controlType: "SCOPE_SELECT",
    options: [
      { value: "ALL_CONVERSATIONS", label: "All conversations" },
      {
        value: "ASSIGNED_TO_THEM_ONLY",
        label: "Conversations assigned to them only",
      },
      {
        value: "ASSIGNED_TO_THEIR_TEAMS_ONLY",
        label: "Their teams + directly assigned",
      },
      {
        value: "MENTIONS_OR_URL_ONLY",
        label: "Mentioned conversations only",
      },
    ],
    permissions: [],
  },
  {
    key: "settings",
    name: "Settings",
    icon: "settings",
    controlType: "CHECKBOX_LIST",
    permissions: [
      {
        key: "settings:general",
        label: "Can manage Workspace settings (General, Brands & Security)",
      },
      {
        key: "settings:teammates",
        label: "Can manage teammates, seats and permissions",
      },
      { key: "settings:profile_own", label: "Can edit own profile" },
      {
        key: "settings:teams",
        label: "Can manage Team Inboxes & Office hours",
      },
      { key: "settings:status", label: "Can change status" },
      {
        key: "settings:messenger",
        label: "Can manage Channels (Web Widget, Facebook, Telegram, Email)",
      },
      { key: "settings:billing", label: "Can manage Billing settings" },
      {
        key: "settings:delete_workspace",
        label: "Can permanently delete the workspace",
      },
    ],
  },
  {
    key: "data_security",
    name: "Contacts & CRM",
    icon: "lock",
    controlType: "CHECKBOX_LIST",
    permissions: [
      {
        key: "data:workspace",
        label: "Can create, edit and delete CRM data, segments & attributes",
        liteAllowed: false,
      },
      {
        key: "data:access_lists",
        label: "Can view contacts, companies, segments & tags",
        liteAllowed: true,
      },
      { key: "data:profiles", label: "Can view custom attribute definitions", liteAllowed: true },
      { key: "data:export", label: "Can export contacts to CSV", liteAllowed: false },
      { key: "data:import", label: "Can create and import contacts", liteAllowed: false },
      { key: "data:tags", label: "Can manage tags", liteAllowed: false },
    ],
  },
  {
    key: "knowledge",
    name: "Knowledge",
    icon: "book",
    controlType: "CHECKBOX_LIST",
    permissions: [
      {
        key: "knowledge:manage_content",
        label: "Can create Knowledge content and manage gap suggestions",
        liteAllowed: false,
      },
      {
        key: "knowledge:draft_articles",
        label: "Can edit Knowledge content, tags, and translations",
        liteAllowed: false,
      },
      {
        key: "knowledge:publish_articles",
        label: "Can publish, archive articles and manage Help Center settings",
        liteAllowed: false,
      },
      {
        key: "knowledge:delete_content",
        label: "Can delete Knowledge content",
        liteAllowed: false,
      },
      {
        key: "knowledge:manage_folders",
        label: "Can create, move and delete Knowledge folders",
        liteAllowed: false,
      },
      {
        key: "knowledge:manage_sources",
        label: "Can manage external Knowledge sources (Website, GitHub, PDF...)",
        liteAllowed: false,
      },
      {
        key: "knowledge:view_analytics",
        label: "Can view Knowledge content performance analytics",
        liteAllowed: true,
      },
      {
        key: "knowledge:saved_views",
        label: "Can create and delete Knowledge saved views",
        liteAllowed: false,
      },
    ],
  },
  {
    key: "automation",
    name: "Fin AI Agent",
    icon: "zap",
    controlType: "CHECKBOX_LIST",
    permissions: [
      {
        key: "automation:view_settings",
        label: "Can view Fin AI settings and API/MCP tools",
        liteAllowed: true,
      },
      {
        key: "automation:manage_agent",
        label: "Can edit Fin AI instructions, policies, handoff, tests, and API/MCP tools",
        indented: true,
        liteAllowed: false,
      },
      {
        key: "automation:release_agent",
        label: "Can release, disable or roll back Fin AI",
        indented: true,
        liteAllowed: false,
      },
      {
        key: "automation:view_quality",
        label: "Can inspect Fin AI quality and response traces",
        indented: true,
        liteAllowed: true,
      },
    ],
  },
  {
    key: "outbound",
    name: "Outbound",
    icon: "send",
    controlType: "CHECKBOX_LIST",
    permissions: [
      {
        key: "outbound:bulk_message",
        label: "Can create, edit and send Outbound campaigns",
        liteAllowed: false,
      },
      {
        key: "outbound:send_emails",
        label: "Can send outbound emails from custom addresses",
        indented: true,
        liteAllowed: false,
      },
      {
        key: "outbound:export_data",
        label: "Can export Outbound campaign recipients (CSV)",
        liteAllowed: false,
      },
    ],
  },
  {
    key: "inbox",
    name: "Inbox",
    icon: "inbox",
    controlType: "CHECKBOX_LIST",
    permissions: [
      {
        key: "inbox:view_service_queue",
        label: "Can view Service Queue (Unassigned, Needs input, Escalated, Tickets)",
        category: "Conversations",
        liteAllowed: true,
      },
      {
        key: "inbox:view_management",
        label: "Can view Management dashboard (SLA Warning, Resolved & Archived, Spam & Trash)",
        category: "Conversations",
        liteAllowed: true,
      },
      {
        key: "inbox:view_team_inboxes",
        label: "Show Team Inboxes in sidebar",
        category: "Conversations",
        liteAllowed: true,
      },
      {
        key: "inbox:reply_conversations",
        label: "Can reply to customer conversations",
        category: "Conversations",
        liteAllowed: false,
      },
      {
        key: "inbox:reassign_ownership",
        label: "Can reassign conversations and edit lead or user ownership",
        category: "Conversations",
        liteAllowed: false,
      },
      {
        key: "inbox:remove_sla",
        label: "Can remove SLA from conversations",
        category: "Conversations",
        liteAllowed: false,
      },
      {
        key: "inbox:change_ticket_type",
        label: "Can change ticket type",
        category: "Conversations",
        liteAllowed: false,
      },
      {
        key: "inbox:delete_tickets",
        label: "Can delete tickets",
        category: "Conversations",
        liteAllowed: false,
      },
      {
        key: "inbox:edit_notes",
        label: "Can add and edit customer notes",
        category: "Conversations",
        liteAllowed: true,
      },
      {
        key: "inbox:workload_manage",
        label: "Can manage Balanced assignment and Workload management",
        category: "Workload Management",
        liteAllowed: false,
      },
      {
        key: "inbox:round_robin",
        label: "Can manage Round Robin assignment",
        category: "Workload Management",
        liteAllowed: false,
      },
      {
        key: "inbox:manage_rules",
        label: "Can manage Email Auto-reply Rules & Templates",
        category: "Workload Management",
        liteAllowed: false,
      },
      {
        key: "inbox:manage_tickets_slas",
        label: "Can manage Ticket types & SLA policies",
        category: "Workload Management",
        liteAllowed: false,
      },
      {
        key: "inbox:manage_shared_macros",
        label: "Can manage shared Macros",
        category: "Macros",
        liteAllowed: false,
      },
      {
        key: "inbox:create_macros",
        label: "Can create Macros",
        category: "Macros",
        indented: true,
        liteAllowed: false,
      },
      {
        key: "inbox:edit_macros",
        label: "Can edit Macros",
        category: "Macros",
        indented: true,
        liteAllowed: false,
      },
      {
        key: "inbox:delete_macros",
        label: "Can delete Macros",
        category: "Macros",
        indented: true,
        liteAllowed: false,
      },
      {
        key: "inbox:personal_macros",
        label: "Can use personal macros",
        category: "Macros",
        liteAllowed: false,
      },
    ],
  },
  {
    key: "reports",
    name: "Reports",
    icon: "bar-chart",
    controlType: "CHECKBOX_LIST",
    permissions: [
      { key: "reports:access", label: "Can access Reports", liteAllowed: true },
      { key: "reports:export_csv", label: "Can export CSV", indented: true, liteAllowed: false },
    ],
  },
];

class MembershipService {
  async sendInvitation(invitation: InvitationRequest): Promise<void> {
    await apiClient.post("/member/invitation/send", invitation);
  }

  async acceptInvitation(token: string): Promise<AcceptInvitationResponse> {
    const response = await apiClient.post<AcceptInvitationResponse>(
      `/member/invitation/accept?token=${encodeURIComponent(token)}`,
    );
    return response.data;
  }

  async getPermissionSchema(): Promise<ModulePermissionSchema[]> {
    try {
      const response = await apiClient.get<any>("/permissions/schema");
      const resData = response.data;
      if (Array.isArray(resData) && resData.length > 0) {
        return resData;
      }
      if (resData && Array.isArray(resData.data) && resData.data.length > 0) {
        return resData.data;
      }
    } catch (err) {
      console.warn(
        "Using fallback permission schema due to error/missing API:",
        err,
      );
    }

    return DEFAULT_PERMISSION_CATALOG;
  }

  async getMembershipsByUser(userId: string): Promise<UserMembership[]> {
    const response = await apiClient.get<UserMembership[]>(
      `/member/user/${userId}`,
    );
    return response.data ?? [];
  }

  async getTeammates(
    tenantId: string,
    params?: GetTeammatesParams,
  ): Promise<Teammate[]> {
    const queryParams = new URLSearchParams();
    if (params) {
      if (params.query) queryParams.append("query", params.query);
      if (params.status) queryParams.append("status", params.status);
      if (params.seatType) queryParams.append("seatType", params.seatType);
      if (params.copilotAccess)
        queryParams.append("copilotAccess", params.copilotAccess);
      if (params.alias) queryParams.append("alias", params.alias);
      if (params.limit !== undefined)
        queryParams.append("limit", params.limit.toString());
    }
    const queryString = queryParams.toString();
    const url = `/member/tenant/${tenantId}${queryString ? `?${queryString}` : ""}`;
    const response = await apiClient.get<Teammate[]>(url);
    return response.data;
  }

  async getTeammatesPaged(
    tenantId: string,
    params?: GetTeammatesPagedParams,
  ): Promise<PagedTeammatesResponse> {
    const query: Record<string, string | number> = {};
    if (params?.query) query.query = params.query;
    if (params?.status) query.status = params.status;
    if (params?.seatType) query.seatType = params.seatType;
    if (params?.copilotAccess) query.copilotAccess = params.copilotAccess;
    if (params?.teamInboxId) query.teamInboxId = params.teamInboxId;
    if (params?.sortBy) query.sortBy = params.sortBy;
    if (params?.sortDir) query.sortDir = params.sortDir;
    if (params?.page) query.page = params.page;
    if (params?.pageSize) query.pageSize = params.pageSize;
    const response = await apiClient.get<PagedTeammatesResponse>(
      `/member/tenant/${tenantId}/paged`,
      { params: query },
    );
    return response.data;
  }

  async quickUpdateTeammate(
    memberId: string,
    payload: QuickUpdateTeammatePayload,
  ): Promise<Teammate> {
    const response = await apiClient.patch<Teammate>(
      `/member/${memberId}/quick-update`,
      payload,
    );
    return response.data;
  }

  async updateMemberPermissions(
    memberId: string,
    payload: {
      role?: "ADMIN" | "AGENT" | "CUSTOM";
      customRoleId?: string | null;
      seatType?: "FULL_SEAT" | "LITE_SEAT";
      customPermissions?: Record<string, any> | null;
    },
  ): Promise<void> {
    await apiClient.patch(`/member/${memberId}/permissions`, payload);
  }

  async syncMemberInboxes(
    memberId: string,
    inboxIds: string[],
  ): Promise<Teammate> {
    const response = await apiClient.put<Teammate>(
      `/member/${memberId}/inboxes`,
      { inboxIds },
    );
    return response.data;
  }

  async removeMember(memberId: string): Promise<void> {
    await apiClient.delete(`/member/${memberId}`);
  }

  async getTeamInboxes(tenantId: string): Promise<TeamInboxOption[]> {
    const response = await apiClient.get<TeamInboxOption[]>(
      `/team-inboxes/tenant/${tenantId}/summaries`,
    );
    return (response.data ?? []).filter((inbox) => !inbox.isArchived);
  }

  async resolveTeammates(
    tenantId: string,
    actorIds: string[],
  ): Promise<Teammate[]> {
    const uniqueIds = Array.from(new Set(actorIds.filter(Boolean))).slice(
      0,
      100,
    );
    if (!tenantId || uniqueIds.length === 0) return [];
    const response = await apiClient.get<Teammate[]>(
      `/member/tenant/${tenantId}`,
      {
        params: {
          actorIds: uniqueIds.join(","),
          limit: uniqueIds.length,
        },
      },
    );
    return response.data;
  }

  async bulkInviteTeammates(
    tenantId: string,
    items: BulkInvitationItemPayload[],
  ): Promise<BulkInvitationResponse> {
    const response = await apiClient.post<BulkInvitationResponse>(
      "/member/invitation/bulk",
      { tenantId, items },
    );
    return response.data;
  }

  async getPendingInvitations(
    tenantId: string,
    options?:
      | string
      | {
          agentId?: string;
          query?: string;
          state?: "ALL" | "PENDING" | "EXPIRED";
        },
  ): Promise<PendingInvitation[]> {
    const params: Record<string, string> = {};
    if (typeof options === "string") {
      if (options) params.agentId = options;
    } else if (options) {
      if (options.agentId) params.agentId = options.agentId;
      if (options.query) params.query = options.query;
      if (options.state && options.state !== "ALL")
        params.state = options.state;
    }
    const response = await apiClient.get<PendingInvitation[]>(
      `/member/invitation/tenant/${tenantId}/pending`,
      { params },
    );
    return response.data || [];
  }

  async resendInvitation(
    invitationId: string,
  ): Promise<{ message: string; inviteLink?: string }> {
    const response = await apiClient.post<{
      message: string;
      inviteLink?: string;
    }>(`/member/invitation/${invitationId}/resend`);
    return response.data || { message: "Invitation resent" };
  }

  async revokeInvitation(invitationId: string): Promise<void> {
    await apiClient.delete(`/member/invitation/${invitationId}`);
  }

  async getCustomRoles(tenantId: string): Promise<CustomRole[]> {
    const response = await apiClient.get<CustomRole[]>(
      `/member/roles/tenant/${tenantId}`,
    );
    return response.data || [];
  }

  async createCustomRole(
    tenantId: string,
    payload: CreateCustomRolePayload,
  ): Promise<CustomRole> {
    const response = await apiClient.post<CustomRole>(
      `/member/roles/tenant/${tenantId}`,
      payload,
    );
    return response.data;
  }

  async updateCustomRole(
    roleId: string,
    payload: CreateCustomRolePayload,
  ): Promise<CustomRole> {
    const response = await apiClient.put<CustomRole>(
      `/member/roles/${roleId}`,
      payload,
    );
    return response.data;
  }

  async deleteCustomRole(roleId: string): Promise<void> {
    await apiClient.delete(`/member/roles/${roleId}`);
  }

  async getWorkspaceOwners(tenantId: string): Promise<WorkspaceOwner[]> {
    const response = await apiClient.get<WorkspaceOwner[]>(
      `/member/tenant/${tenantId}/owners`,
    );
    return response.data;
  }

  async getWorkspaceOwnerHistory(tenantId: string): Promise<OwnerEvent[]> {
    const response = await apiClient.get<OwnerEvent[]>(
      `/member/tenant/${tenantId}/owners/history`,
    );
    return response.data;
  }

  async addWorkspaceOwner(tenantId: string, memberId: string): Promise<void> {
    await apiClient.post(`/member/tenant/${tenantId}/owners`, { memberId });
  }

  async removeWorkspaceOwner(
    tenantId: string,
    memberId: string,
  ): Promise<void> {
    await apiClient.delete(`/member/tenant/${tenantId}/owners/${memberId}`);
  }

  async transferWorkspaceOwnership(
    tenantId: string,
    memberId: string,
  ): Promise<void> {
    await apiClient.post(`/member/tenant/${tenantId}/owners/transfer`, {
      memberId,
    });
  }
}

export interface WorkspaceOwner {
  memberId: string;
  userId: string;
  name: string;
  email: string | null;
  avatarUrl: string | null;
  status: string;
  joinedAt: string | null;
}

export interface OwnerEvent {
  id: string;
  action: "PROMOTED" | "REMOVED" | "TRANSFERRED";
  actorName: string;
  targetName: string;
  createdAt: string;
}

export interface CustomRole {
  id: string;
  name: string;
  description?: string;
  permissions?: Record<string, any>;
  memberCount?: number;
  isSystem?: boolean;
  createdAt?: string;
}

export interface CreateCustomRolePayload {
  name: string;
  description?: string;
  permissions?: Record<string, any>;
}

export const membershipService = new MembershipService();
