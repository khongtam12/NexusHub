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
  role: "OWNER" | "ADMIN" | "AGENT" | "MEMBER" | "CUSTOM";
  seatType: "FULL_SEAT" | "LITE_SEAT";
  status: "PENDING" | "ACCEPTED" | "EXPIRED";
  customRoleId?: string;
  customRoleName?: string;
  expiresAt: string;
  createdAt?: string;
}

export interface Teammate {
  id: string;
  tenantId: string;
  userId: string;
  agentId?: string;
  name: string;
  email: string;
  avatarUrl?: string;
  role: "OWNER" | "AGENT" | "CUSTOM";
  status: "ACTIVE" | "SUSPENDED";
  seatType: "FULL_SEAT" | "LITE_SEAT";
  copilotAccess: "Unlimited" | "Included" | "Off";
  permissionSummary: "Complete Access" | "Limited Access";
  teams?: string[];
  twoFactorEnabled?: boolean;
  alias?: string;
  customPermissions?: Record<string, any>;
  joinedAt?: string;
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
      { value: "INCLUDED_USAGE", label: "Included usage" },
      { value: "UNLIMITED_USAGE", label: "Unlimited usage • +$35/mo Free during trial" },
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
      { value: "ASSIGNED_TO_THEM_ONLY", label: "Conversations assigned to them only" },
      { value: "ASSIGNED_TO_THEIR_TEAMS_ONLY", label: "Conversations assigned to their teams only" },
      { value: "ALL_EXCEPT_ASSIGNED_TO", label: "All conversations except assigned to" },
      { value: "MENTIONS_OR_URL_ONLY", label: "Conversations accessed via @ mentions or URL links only" },
    ],
    permissions: [],
  },
  {
    key: "settings",
    name: "Settings",
    icon: "settings",
    controlType: "CHECKBOX_LIST",
    permissions: [
      { key: "settings:general", label: "Can manage general and security settings" },
      { key: "settings:teammates", label: "Can manage teammates, seats and permissions" },
      { key: "settings:profile_own", label: "Can edit own profile" },
      { key: "settings:profile_others", label: "Can edit other teammates' profiles" },
      { key: "settings:teams", label: "Can manage teams" },
      { key: "settings:status", label: "Can change status" },
      { key: "settings:messenger", label: "Can manage Messenger settings" },
      { key: "settings:billing", label: "Can manage Billing settings" },
      { key: "settings:usage_alerts", label: "Can manage usage alerts" },
      { key: "settings:hard_limits", label: "Can manage hard limits" },
      { key: "settings:delete_workspace", label: "Can permanently delete the workspace" },
      { key: "settings:proactive_support", label: "Can manage Proactive Support settings" },
      { key: "settings:sender_domain", label: "Can edit sender domain" },
    ],
  },
  {
    key: "data_security",
    name: "Data and security",
    icon: "lock",
    controlType: "CHECKBOX_LIST",
    permissions: [
      { key: "data:workspace", label: "Can manage workspace data" },
      { key: "data:access_lists", label: "Can access people, companies, and account lists" },
      { key: "data:profiles", label: "Can access lead and user profile pages" },
      { key: "data:export", label: "Can export Lead, User, Company data" },
      { key: "data:import", label: "Can import contacts, companies and tickets" },
      { key: "data:tags", label: "Can manage tags" },
      { key: "data:team_details", label: "Can view all teammate and team details" },
    ],
  },
  {
    key: "apps_integrations",
    name: "Apps and Integrations",
    icon: "apps",
    controlType: "CHECKBOX_LIST",
    permissions: [
      { key: "apps:dev_hub", label: "Can access Developer Hub" },
      { key: "apps:install_delete", label: "Can install, configure and delete apps" },
      { key: "apps:trigger_connectors", label: "Can trigger data connector actions" },
    ],
  },
  {
    key: "knowledge",
    name: "Knowledge",
    icon: "book",
    controlType: "CHECKBOX_LIST",
    permissions: [
      { key: "knowledge:manage_content", label: "Can create and manage content in Knowledge" },
      { key: "knowledge:draft_articles", label: "Can create and update draft Help Center articles" },
      { key: "knowledge:publish_articles", label: "Can manage and publish Help Center articles", indented: true },
      { key: "knowledge:saved_views", label: "Can manage saved views for Help Center articles" },
    ],
  },
  {
    key: "automation",
    name: "Automation",
    icon: "zap",
    controlType: "CHECKBOX_LIST",
    permissions: [
      { key: "automation:view_settings", label: "Can view Fin and Automation settings" },
      { key: "automation:manage_agent", label: "Can edit Fin prompts, policies, handoff and tests" },
      { key: "automation:release_agent", label: "Can release, disable or roll back Fin AI" },
      { key: "automation:view_quality", label: "Can inspect Fin AI quality and response traces" },
      { key: "automation:manage_workflows", label: "Can manage Automation settings and inbound Workflows" },
      { key: "automation:outbound_workflows", label: "Can manage outbound Workflows" },
    ],
  },
  {
    key: "operator",
    name: "Operator",
    icon: "bot",
    controlType: "CHECKBOX_LIST",
    permissions: [
      { key: "operator:access_fin", label: "Can access Fin Operator" },
    ],
  },
  {
    key: "outbound",
    name: "Outbound",
    icon: "send",
    controlType: "CHECKBOX_LIST",
    permissions: [
      { key: "outbound:bulk_message", label: "Can bulk message visitors, leads and users" },
      { key: "outbound:publish_news", label: "Can publish News" },
      { key: "outbound:send_emails", label: "Can send outbound emails from custom addresses" },
      { key: "outbound:export_data", label: "Can export Proactive Support data" },
      { key: "outbound:tours", label: "Can set Product Tours, Tooltips and Checklists live" },
      { key: "outbound:surveys_live", label: "Can set Surveys live" },
      { key: "outbound:surveys_data", label: "Can manage Surveys data" },
    ],
  },
  {
    key: "inbox",
    name: "Inbox",
    icon: "inbox",
    controlType: "CHECKBOX_LIST",
    permissions: [
      { key: "inbox:create_conv", label: "Can create conversations", category: "Conversations" },
      { key: "inbox:reply_conversations", label: "Can reply to customer conversations", category: "Conversations" },
      { key: "inbox:reassign_ownership", label: "Can reassign conversations and edit lead or user ownership", category: "Conversations" },
      { key: "inbox:reassign_away", label: "Can reassign conversations when going away", category: "Conversations" },
      { key: "inbox:manage_participants", label: "Can manage conversation participants", category: "Conversations" },
      { key: "inbox:merge_conv", label: "Can merge conversations", category: "Conversations" },
      { key: "inbox:undo_send_delay", label: "Can enable undo send delay", category: "Conversations" },
      { key: "inbox:delete_replies", label: "Can delete replies from a conversation", category: "Conversations" },
      { key: "inbox:delete_notes", label: "Can delete notes from a conversation", category: "Conversations" },
      { key: "inbox:remove_sla", label: "Can remove SLA from conversations", category: "Conversations" },
      { key: "inbox:export_transcripts", label: "Can export conversation transcripts", category: "Conversations" },
      { key: "inbox:change_ticket_type", label: "Can change ticket type", category: "Conversations" },
      { key: "inbox:delete_tickets", label: "Can delete tickets", category: "Conversations" },
      { key: "inbox:edit_notes", label: "Can edit notes", category: "Conversations" },
      { key: "inbox:manage_views", label: "Can manage Views", category: "Views" },
      { key: "inbox:workload_manage", label: "Can manage Balanced assignment and Workload management", category: "Workload Management" },
      { key: "inbox:round_robin", label: "Can manage Round Robin assignment", category: "Workload Management" },
      { key: "inbox:teammate_presence", label: "Can manage teammate presence", category: "Workload Management" },
      { key: "inbox:manage_rules", label: "Can manage Rules", category: "Workload Management" },
      { key: "inbox:auto_away", label: "Can manage Auto Away mode", category: "Workload Management" },
      { key: "inbox:listen_calls", label: "Can listen on calls", category: "Phone" },
      { key: "inbox:delete_recordings", label: "Can delete call recordings", category: "Phone" },
      { key: "inbox:manage_shared_macros", label: "Can manage shared Macros", category: "Macros" },
      { key: "inbox:create_macros", label: "Can create Macros", category: "Macros", indented: true },
      { key: "inbox:edit_macros", label: "Can edit Macros", category: "Macros", indented: true },
      { key: "inbox:delete_macros", label: "Can delete Macros", category: "Macros", indented: true },
      { key: "inbox:personal_macros", label: "Can use personal macros", category: "Macros" },
    ],
  },
  {
    key: "reports",
    name: "Reports",
    icon: "bar-chart",
    controlType: "CHECKBOX_LIST",
    permissions: [
      { key: "reports:access", label: "Can access Reports" },
      { key: "reports:delete", label: "Can delete Reports", indented: true },
      { key: "reports:create_edit_share", label: "Can create, edit and internally share Reports", indented: true },
      { key: "reports:download_pdfs", label: "Can schedule and download PDFs of Reports", indented: true },
      { key: "reports:export_csv", label: "Can export CSV", indented: true },
      { key: "reports:chart_drill_in", label: "Can access Chart drill-in", indented: true },
      { key: "reports:manage_folders", label: "Can manage Workspace folders", indented: true },
    ],
  },
];

class MembershipService {
  async sendInvitation(invitation: InvitationRequest): Promise<void> {
    await apiClient.post("/member/invitation/send", invitation);
  }

  async acceptInvitation(token: string): Promise<AcceptInvitationResponse> {
    const response = await apiClient.post<AcceptInvitationResponse>(
      `/member/invitation/accept?token=${encodeURIComponent(token)}`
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
      console.warn("Using fallback permission schema due to error/missing API:", err);
    }

    return DEFAULT_PERMISSION_CATALOG;
  }

  async getMembershipsByUser(userId: string): Promise<UserMembership[]> {
    const response = await apiClient.get<UserMembership[]>(`/member/user/${userId}`);
    return response.data ?? [];
  }

  async getTeammates(tenantId: string, params?: GetTeammatesParams): Promise<Teammate[]> {
    const queryParams = new URLSearchParams();
    if (params) {
      if (params.query) queryParams.append("query", params.query);
      if (params.status) queryParams.append("status", params.status);
      if (params.seatType) queryParams.append("seatType", params.seatType);
      if (params.copilotAccess) queryParams.append("copilotAccess", params.copilotAccess);
      if (params.alias) queryParams.append("alias", params.alias);
      if (params.limit !== undefined) queryParams.append("limit", params.limit.toString());
    }
    const queryString = queryParams.toString();
    const url = `/member/tenant/${tenantId}${queryString ? `?${queryString}` : ""}`;
    const response = await apiClient.get<Teammate[]>(url);
    return response.data;
  }

  async resolveTeammates(tenantId: string, actorIds: string[]): Promise<Teammate[]> {
    const uniqueIds = Array.from(new Set(actorIds.filter(Boolean))).slice(0, 100);
    if (!tenantId || uniqueIds.length === 0) return [];
    const response = await apiClient.get<Teammate[]>(`/member/tenant/${tenantId}`, {
      params: {
        actorIds: uniqueIds.join(","),
        limit: uniqueIds.length,
      },
    });
    return response.data;
  }

  async getPendingInvitations(tenantId: string, agentId?: string): Promise<PendingInvitation[]> {
    const query = agentId ? `?agentId=${encodeURIComponent(agentId)}` : "";
    const response = await apiClient.get<PendingInvitation[]>(
      `/member/invitation/tenant/${tenantId}/pending${query}`
    );
    return response.data || [];
  }

  async resendInvitation(invitationId: string): Promise<void> {
    await apiClient.post(`/member/invitation/${invitationId}/resend`);
  }

  async revokeInvitation(invitationId: string): Promise<void> {
    await apiClient.delete(`/member/invitation/${invitationId}`);
  }

  async getCustomRoles(tenantId: string): Promise<CustomRole[]> {
    const response = await apiClient.get<CustomRole[]>(`/member/roles/tenant/${tenantId}`);
    return response.data || [];
  }

  async createCustomRole(tenantId: string, payload: CreateCustomRolePayload): Promise<CustomRole> {
    const response = await apiClient.post<CustomRole>(`/member/roles/tenant/${tenantId}`, payload);
    return response.data;
  }

  async deleteCustomRole(roleId: string): Promise<void> {
    await apiClient.delete(`/member/roles/${roleId}`);
  }

  async getWorkspaceOwners(tenantId: string): Promise<WorkspaceOwner[]> {
    const response = await apiClient.get<WorkspaceOwner[]>(`/member/tenant/${tenantId}/owners`);
    return response.data;
  }

  async getWorkspaceOwnerHistory(tenantId: string): Promise<OwnerEvent[]> {
    const response = await apiClient.get<OwnerEvent[]>(`/member/tenant/${tenantId}/owners/history`);
    return response.data;
  }

  async addWorkspaceOwner(tenantId: string, memberId: string): Promise<void> {
    await apiClient.post(`/member/tenant/${tenantId}/owners`, { memberId });
  }

  async removeWorkspaceOwner(tenantId: string, memberId: string): Promise<void> {
    await apiClient.delete(`/member/tenant/${tenantId}/owners/${memberId}`);
  }

  async transferWorkspaceOwnership(tenantId: string, memberId: string): Promise<void> {
    await apiClient.post(`/member/tenant/${tenantId}/owners/transfer`, { memberId });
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
