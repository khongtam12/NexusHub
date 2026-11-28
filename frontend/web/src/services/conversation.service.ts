import { apiClient, ApiResponse } from "./api";
import type { SlaSummary } from "./sla.service";
import type { TicketListFilters, TicketSummary } from "./ticket.service";

export interface TeamInboxMemberResponse {
  memberId: string;
  roleInInbox: string;
  isPrimary?: boolean;
  primary?: boolean;
  name?: string;
  email?: string;
  avatarUrl?: string;
}
export interface TeamInboxDetail {
  id: string;
  name: string;
  description?: string;
  assignmentMethod: 'MANUAL' | 'ROUND_ROBIN' | 'BALANCED' | 'SKILL_BASED';
  selfAssignOnReply: boolean;
  presenceEnabled?: boolean;
  ignoreAwayStatus: boolean;
  maxAssignmentLimit: number;
  isDefault: boolean;
  isArchived?: boolean;
  archived?: boolean;
  default?: boolean;
  officeHoursEnabled?: boolean;
  workingDays?: string | null;
  startTime?: string | null;
  endTime?: string | null;
  timezone?: string | null;
  awayMessageEnabled?: boolean;
  outOfOfficeMessage?: string | null;
  members?: TeamInboxMemberResponse[];
}

export const normalizeTeamInbox = (item: any): TeamInboxDetail => {
  if (!item) return item;
  const isArchived = Boolean(item.isArchived ?? item.archived ?? false);
  const isDefault = Boolean(item.isDefault ?? item.default ?? false);
  return {
    ...item,
    isArchived,
    archived: isArchived,
    isDefault,
    default: isDefault,
  };
};

export interface InboxDeactivationImpact {
  inboxId: string;
  inboxName: string;
  isDefault: boolean;
  isArchived: boolean;
  openConversationCount: number;
  mappedChannelCount: number;
  defaultInboxId?: string | null;
  defaultInboxName?: string | null;
}

export interface DeactivateInboxPayload {
  isArchived: boolean;
  transferOpenConversations?: boolean;
  targetInboxId?: string;
}

export interface TeamInboxPageResult {
  items: TeamInboxDetail[];
  totalItems: number;
  page: number;
  size: number;
  totalPages: number;
  hasNext: boolean;
  hasPrevious: boolean;
}

export interface ConversationListItem {
  id: string;
  /** Mục tiêu SLA gấp nhất đang mở; null/undefined nếu không có. */
  sla?: SlaSummary | null;
  ticket?: TicketSummary | null;
  inboxId?: string;
  inboxName?: string;
  contactId?: string;
  contactName?: string;
  contactAvatarUrl?: string;
  channelType?: string;
  channelId?: string;
  status?: string;
  assignedAgentId?: string;
  createdAt?: string;
  updatedAt?: string;
  closedAt?: string;
  isSpam?: boolean;
  unreadCount?: number;
  lastReadMessageId?: string;
  lastHandoffAt?: string;
  outboundCampaignId?: string | null;
  lastMessageContent?: string;
  lastMessageSentAt?: string;
  lastMessageSenderType?: string;
  version?: number;
  presenceEnabled?: boolean;
}

export interface CreateTeamInboxRequest {
  userId: string;
  tenantId: string;
  name: string;
  description?: string;
  assignmentMethod: string;
  ignoreAwayStatus: boolean;
  maxAssignmentLimit: number;
  isDefault?: boolean;
  memberIds: string[];
  secondaryMemberIds?: string[];
  channelIds?: string[];
  officeHoursEnabled?: boolean;
  workingDays?: string;
  startTime?: string;
  endTime?: string;
  timezone?: string;
  outOfOfficeMessage?: string;
  replyTimeEnabled?: boolean;
  expectedReplyTime?: string;
}



export interface ConversationDetailItem extends ConversationListItem {
  outboundCampaignName?: string | null;
  contactEmail?: string;
  emailFrom?: string;
  emailSubject?: string;
  brandId?: string | null;
  contactPhone?: string;
  contactCompany?: string;
  contactType?: string;
  contactStatus?: string;
  contactLastActivityAt?: string;
  version?: number;
  selfAssignOnReply?: boolean;
  presenceEnabled?: boolean;
  emailChannelId?: string;
  emailChannelStatus?: "ACTIVE" | "PAUSED" | "DELETED" | "MISSING" | "MOVED" | "UNKNOWN" | string;
  emailChannelCanSend?: boolean;
  emailChannelUnavailableReason?: string;
  channelStatus?: "ACTIVE" | "PAUSED" | "DELETED" | "MISSING" | "UNKNOWN" | string;
  channelCanSend?: boolean;
  channelUnavailableReason?: string;
}

export interface ConversationPageResult {
  conversations: ConversationListItem[];
  hasMore: boolean;
  page: number;
  totalElements?: number;
}

export interface TeamInboxItem {
  id: string;
  name: string;
  unreadCount?: number;
}

export interface TeamInboxMemberItem {
  memberId: string;
  roleInInbox: string;
  isPrimary: boolean;
  id?: string;
  userId?: string;
  name?: string;
  email?: string;
  avatarUrl?: string;
}

export type ChannelViewKey = "messenger" | "email" | "whatsapp";

export interface SidebarSummaryResponse {
  counts: Record<string, number>;
  teamInboxes: TeamInboxItem[];
}
export interface ChangeConversationInboxRequest {
  inboxId: string;
}

export interface AgentStatus {
  status: "ONLINE" | "AWAY" | "OFFLINE";
  manualAway: boolean;
}

type ConversationPageApiResponse = {
  data: {
    conversations: ConversationListItem[];
    hasMore: boolean;
    page: number;
    size: number;
    totalElements: number;
    totalPages: number;
  } | ConversationListItem[];
};

type ConversationDetailApiResponse = {
  data: ConversationDetailItem;
};

export interface MentionResponse {
  id: string;
  messageId: string;
  mentionedAgentId: string;
  mentionedByAgentId: string;
  isRead: boolean;
  createdAt: string;
  readAt: string;
  preview: string;
  unreadMentionCount: number;
  conversation: ConvSummary;
}
export interface ConvSummary {
  id: string;
  contactId: string;
  channelType: string;
  lastMessageContent: string;
  status: string;
  inboxId: string;
  assignedAgentId: string;
  isSpam: boolean;
}
export interface TeammateInboxLimit {
  id: string;
  name: string;
  isPrimary: boolean;
  maxAssignmentLimit: number;
}

export interface TeammateWorkloadResponse {
  teammateId: string;
  name: string;
  email: string;
  avatarUrl?: string;
  inboxes: TeammateInboxLimit[];
}

export interface PaginatedTeammateWorkload {
  content: TeammateWorkloadResponse[];
  totalElements: number;
  totalPages: number;
  page: number;
  size: number;
}


export class ConversationService {
  async getAllConversationsByAgentId(agentId: string): Promise<ConversationListItem[]> {
    try {
      const res = await apiClient.get<{ data: ConversationListItem[] }>(`/conversations?agentId=${agentId}`);
      if (res.data && Array.isArray(res.data.data)) {
        return res.data.data;
      }
    } catch {
      // Keep inbox usable even if conversation service is temporarily unavailable.
    }
    return [];
  }

  async getConversationsPaged(
    agentId: string,
    page = 0,
    size = 15
  ): Promise<ConversationPageResult> {
    try {
      const res = await apiClient.get<ConversationPageApiResponse>(
        `/conversations?agentId=${agentId}&page=${page}&size=${size}`
      );

      const payload = res.data?.data;

      if (payload && !Array.isArray(payload) && Array.isArray(payload.conversations)) {
        return {
          conversations: payload.conversations,
          hasMore: payload.hasMore,
          page: payload.page,
          totalElements: payload.totalElements,
        };
      }

      if (Array.isArray(payload)) {
        return {
          conversations: payload,
          hasMore: false,
          page: 0,
        };
      }
    } catch {
      // Ignore
    }
    return { conversations: [], hasMore: false, page: 0 };
  }

  async getConversationById(conversationId: string): Promise<ConversationDetailItem | null> {
    try {
      const res = await apiClient.get<ConversationDetailApiResponse>(`/conversations/${conversationId}`);
      return res.data?.data ?? null;
    } catch {
      return null;
    }
  }
  // Đánh dấu đã đọc
  async markAsRead(conversationId: string): Promise<void> {
    await apiClient.put(`/conversations/${conversationId}/read`);
  }
  // Đánh dấu chưa đọc
  async markAsUnread(conversationId: string): Promise<void> {
    await apiClient.put(`/conversations/${conversationId}/unread`);
  }
  async createTeamInbox(request: CreateTeamInboxRequest): Promise<void> {
    await apiClient.post("/team-inboxes", request);

  }
  async getInboxesByTenant(tenantId: string): Promise<TeamInboxItem[]> {
    const response = await apiClient.get(`/team-inboxes/tenant/${tenantId}`);
    return Array.isArray(response.data) ? response.data : [];
  }
  async getAllInboxesByMemberId(agentId: string): Promise<TeamInboxItem[]> {
    const response = await apiClient.get(`/team-inboxes/members/${agentId}`);
    return Array.isArray(response.data) ? response.data : [];
  }

  async getUnassignedConversations(tenantId: string): Promise<ConversationListItem[]> {
    try {
      const res = await apiClient.get<{ data: ConversationListItem[] }>(`/conversations/tenant/${tenantId}/unassigned`);
      if (res.data && Array.isArray(res.data.data)) {
        return res.data.data;
      }
    } catch {
      // Keep inbox usable
    }
    return [];
  }

  async getUnassignedConversationsPaged(
    tenantId: string,
    page = 0,
    size = 15
  ): Promise<ConversationPageResult> {
    try {
      const url = `/conversations/tenant/${tenantId}/unassigned?page=${page}&size=${size}`;

      const res = await apiClient.get<ConversationPageApiResponse>(url);
      const payload = res.data?.data;
      if (payload) {
        const isArray = Array.isArray(payload);
        const list = isArray ? payload : (payload.conversations || []);
        const hasMore = !isArray && payload.hasMore !== undefined ? payload.hasMore : false;
        const pageNum = !isArray && payload.page !== undefined ? payload.page : 0;

        return {
          conversations: list,
          hasMore: hasMore,
          page: pageNum,
          totalElements: !isArray ? payload.totalElements : list.length,
        };
      }
    } catch (err) {
      console.error("Error fetching unassigned conversations:", err);
    }
    return { conversations: [], hasMore: false, page: 0 };
  }


  async getResolvedConversationsPaged(
    tenantId: string,
    page = 0,
    size = 15
  ): Promise<ConversationPageResult> {
    try {
      const res = await apiClient.get<ConversationPageApiResponse>(
        `/conversations/tenant/${tenantId}/resolved?page=${page}&size=${size}`
      );

      const payload = res.data?.data;
      if (payload) {
        const isArray = Array.isArray(payload);
        const list = isArray ? payload : (payload.conversations || []);
        const hasMore = !isArray && payload.hasMore !== undefined ? payload.hasMore : false;
        const pageNum = !isArray && payload.page !== undefined ? payload.page : 0;

        return {
          conversations: list,
          hasMore: hasMore,
          page: pageNum,
          totalElements: !isArray ? payload.totalElements : list.length,
        };
      }
    } catch (err) {
      console.error("Error fetching resolved conversations:", err);
    }
    return { conversations: [], hasMore: false, page: 0 };
  }

  async getSpamConversationsPaged(
    tenantId: string,
    page = 0,
    size = 15
  ): Promise<ConversationPageResult> {
    try {
      const res = await apiClient.get<ConversationPageApiResponse>(
        `/conversations/tenant/${tenantId}/spam?page=${page}&size=${size}`
      );

      const payload = res.data?.data;
      if (payload) {
        const isArray = Array.isArray(payload);
        const list = isArray ? payload : (payload.conversations || []);
        const hasMore = !isArray && payload.hasMore !== undefined ? payload.hasMore : false;
        const pageNum = !isArray && payload.page !== undefined ? payload.page : 0;

        return {
          conversations: list,
          hasMore: hasMore,
          page: pageNum,
          totalElements: !isArray ? payload.totalElements : list.length,
        };
      }
    } catch (err) {
      console.error("Error fetching spam conversations:", err);
    }
    return { conversations: [], hasMore: false, page: 0 };
  }

  async getActiveConversationsPaged(
    tenantId: string,
    page = 0,
    size = 15
  ): Promise<ConversationPageResult> {
    try {
      const res = await apiClient.get<ConversationPageApiResponse>(
        `/conversations/tenant/${tenantId}/active?page=${page}&size=${size}`
      );

      const payload = res.data?.data;
      if (payload) {
        const isArray = Array.isArray(payload);
        const list = isArray ? payload : (payload.conversations || []);
        const hasMore = !isArray && payload.hasMore !== undefined ? payload.hasMore : false;
        const pageNum = !isArray && payload.page !== undefined ? payload.page : 0;

        return {
          conversations: list,
          hasMore: hasMore,
          page: pageNum,
          totalElements: !isArray ? payload.totalElements : list.length,
        };
      }
    } catch (err) {
      console.error("Error fetching active conversations:", err);
    }
    return { conversations: [], hasMore: false, page: 0 };
  }

  async getTicketConversationsPaged(filters: TicketListFilters, page = 0, size = 15): Promise<ConversationPageResult> {
    try {
      const res = await apiClient.get<ConversationPageApiResponse>("/tickets", {
        params: {
          status: filters.status,
          typeId: filters.typeId || undefined,
          priority: filters.priority || undefined,
          page,
          size,
        },
      });
      const payload = res.data?.data;
      if (payload && !Array.isArray(payload)) {
        return {
          conversations: payload.conversations || [],
          hasMore: payload.hasMore ?? false,
          page: payload.page ?? page,
          totalElements: payload.totalElements,
        };
      }
    } catch (err) {
      console.error("Error fetching ticket conversations:", err);
    }
    return { conversations: [], hasMore: false, page: 0 };
  }

  /** View SLA Warning: hội thoại có mục tiêu sắp trễ hoặc đã trễ, hạn sớm nhất trước. */
  async getSlaWarningConversationsPaged(
    tenantId: string,
    page = 0,
    size = 15
  ): Promise<ConversationPageResult> {
    try {
      const res = await apiClient.get<ConversationPageApiResponse>(
        `/conversations/tenant/${tenantId}/sla-warning?page=${page}&size=${size}`
      );
      const payload = res.data?.data;
      if (payload && !Array.isArray(payload)) {
        return {
          conversations: payload.conversations || [],
          hasMore: payload.hasMore ?? false,
          page: payload.page ?? page,
          totalElements: payload.totalElements,
        };
      }
    } catch (err) {
      console.error("Error fetching SLA warning conversations:", err);
    }
    return { conversations: [], hasMore: false, page: 0 };
  }

  async getServiceQueueViewConversationsPaged(
    view: "needs-input" | "escalated",
    page = 0,
    size = 15
  ): Promise<ConversationPageResult> {
    try {
      const res = await apiClient.get<ConversationPageApiResponse>(`/conversations/${view}`, {
        params: { page, size },
      });
      const payload = res.data?.data;
      if (payload && !Array.isArray(payload)) {
        return {
          conversations: payload.conversations || [],
          hasMore: payload.hasMore ?? false,
          page: payload.page ?? page,
          totalElements: payload.totalElements,
        };
      }
    } catch (err) {
      console.error("Error fetching service queue view conversations:", err);
    }
    return { conversations: [], hasMore: false, page: 0 };
  }

  async getChannelViewConversationsPaged(
    view: ChannelViewKey,
    agentId: string,
    page = 0,
    size = 15
  ): Promise<ConversationPageResult> {
    try {
      const res = await apiClient.get<ConversationPageApiResponse>(`/conversations/channel-view/${view}`, {
        params: { agentId, page, size },
      });
      const payload = res.data?.data;
      if (payload && !Array.isArray(payload)) {
        return {
          conversations: payload.conversations || [],
          hasMore: payload.hasMore ?? false,
          page: payload.page ?? page,
          totalElements: payload.totalElements,
        };
      }
    } catch (err) {
      console.error("Error fetching channel view conversations:", err);
    }
    return { conversations: [], hasMore: false, page: 0 };
  }

  async getSidebarSummary(memberId: string, tenantId?: string): Promise<SidebarSummaryResponse> {
    const url = tenantId
      ? `/conversations/sidebar-summary/members/${memberId}?tenantId=${tenantId}`
      : `/conversations/sidebar-summary/members/${memberId}`;
    const response = await apiClient.get(url);
    return response.data;
  }

  async getRecentConversations(conversationId: string, page = 0, size = 5): Promise<ConversationPageResult> {
    const res = await apiClient.get<{ data: ConversationPageResult }>(
      `/conversations/${conversationId}/recent?page=${page}&size=${size}`
    );
    return res.data.data;
  }

  async getConversationsByInboxPaged(
    inboxId: string,
    tenantId: string,
    page = 0,
    size = 15
  ): Promise<ConversationPageResult> {
    try {
      const res = await apiClient.get<ConversationPageApiResponse>(
        `/conversations/inbox/${inboxId}?tenantId=${tenantId}&page=${page}&size=${size}`
      );

      const payload = res.data?.data;
      if (payload) {
        const isArray = Array.isArray(payload);
        const list = isArray ? payload : (payload.conversations || []);
        const hasMore = !isArray && payload.hasMore !== undefined ? payload.hasMore : false;
        const pageNum = !isArray && payload.page !== undefined ? payload.page : 0;

        return {
          conversations: list,
          hasMore: hasMore,
          page: pageNum,
          totalElements: !isArray ? payload.totalElements : list.length,
        };
      }
    } catch (err) {
      console.error("Error fetching conversations by inbox:", err);
    }
    return { conversations: [], hasMore: false, page: 0 };
  }


  async assignAgent(
    conversationId: string,
    agentId: string | null,
    version?: number
  ): Promise<ConversationDetailItem | null> {
    try {
      const res = await apiClient.put<ApiResponse<ConversationDetailItem>>(
        `/conversations/${conversationId}/assign`,
        { agentId, version }
      );
      return res.data?.data || null;
    } catch (err) {
      console.warn("Lỗi gán nhân viên xử lý cuộc hội thoại:", err);
      throw err;
    }
  }

  async getMembersByInboxId(inboxId: string, memberId?: string): Promise<TeamInboxMemberItem[]> {
    try {
      if (!inboxId) return [];
      const query = memberId ? `?memberId=${encodeURIComponent(memberId)}` : "";
      const res = await apiClient.get<TeamInboxMemberItem[]>(`/team-inboxes/${inboxId}/members${query}`);
      return res.data || [];
    } catch (err) {
      console.error("Lỗi lấy danh sách thành viên theo inbox:", err);
      return [];
    }
  }
  async changeConversationInbox(
    conversationId: string,
    inboxId: string
  ): Promise<ConversationDetailItem | null> {
    try {
      const res = await apiClient.put<ApiResponse<ConversationDetailItem>>(
        `/conversations/${conversationId}/inbox`,
        { inboxId } satisfies ChangeConversationInboxRequest
      );
      return res.data?.data || null;
    } catch (err) {
      console.error("Lỗi đổi team inbox của cuộc hội thoại:", err);
      return null;
    }
  }

  async getMentionedConversationsPaged(
    tenantId: string,
    agentId: string,
    page = 0,
    size = 15
  ): Promise<ConversationPageResult> {
    try {
      const res = await apiClient.get<ApiResponse<any>>(
        `/conversations/mentions?tenantId=${encodeURIComponent(tenantId)}&agentId=${encodeURIComponent(agentId)}&page=${page}&size=${size}`
      );
      const pageData = res.data?.data;
      const content = pageData?.content || [];
      const hasMore = pageData ? !pageData.last : false;

      const seenIds = new Set<string>();
      const conversations: ConversationListItem[] = [];

      for (const m of content) {
        const conv = m.conversation;
        if (!conv || seenIds.has(conv.id)) continue;
        seenIds.add(conv.id);

        conversations.push({
          id: conv.id,
          contactName: conv.contactName || conv.contactId || "Khách hàng",
          contactAvatarUrl: conv.contactAvatarUrl || conv.contactAvatar,
          channelType: conv.channelType || "messenger",
          lastMessageContent: m.preview || "",
          lastMessageSentAt: conv.lastMessageSentAt || m.createdAt,
          lastMessageSenderType: conv.lastMessageSenderType || "AGENT",
          unreadCount: m.unreadMentionCount !== undefined ? m.unreadMentionCount : (m.isRead ? 0 : 1),
          status: conv.status,
          inboxId: conv.inboxId || conv.inbox?.id,
          inboxName: conv.inboxName || conv.inbox?.name,
          assignedAgentId: conv.assignedAgentId,
          isSpam: conv.isSpam,
        });
      }

      return { conversations, hasMore, page };
    } catch (err) {
      console.error("Lỗi lấy danh sách đề cập (mentions):", err);
      return { conversations: [], hasMore: false, page: 0 };
    }
  }

  async getUnreadMentionCount(tenantId: string, agentId: string): Promise<number> {
    try {
      const res = await apiClient.get<ApiResponse<number>>(
        `/conversations/mentions/unread-count?tenantId=${encodeURIComponent(tenantId)}&agentId=${encodeURIComponent(agentId)}`
      );
      return res.data?.data || 0;
    } catch (err) {
      console.error("Lỗi lấy số lượng mention chưa đọc:", err);
      return 0;
    }
  }

  async markMentionAsRead(mentionId: string): Promise<void> {
    try {
      await apiClient.put(`/conversations/mentions/${encodeURIComponent(mentionId)}/read`);
    } catch (err) {
      console.error("Lỗi đánh dấu mention đã đọc:", err);
    }
  }
  async markConversationMentionsAsRead(conversationId: string, agentId: string): Promise<void> {
    try {
      await apiClient.put(`/conversations/${encodeURIComponent(conversationId)}/mentions/read?agentId=${encodeURIComponent(agentId)}`);
    } catch (err) {
      console.error("Lỗi đánh dấu tất cả mention của cuộc hội thoại đã đọc:", err);
    }
  }

  async getTeamInboxById(inboxId: string): Promise<TeamInboxDetail> {
    const response = await apiClient.get<TeamInboxDetail>(`/team-inboxes/${inboxId}`);
    return normalizeTeamInbox(response.data);
  }

  async updateTeamInbox(
    inboxId: string,
    data: Partial<TeamInboxDetail> & {
      memberIds?: string[];
      secondaryMemberIds?: string[];
      managerId?: string;
    }
  ): Promise<TeamInboxDetail> {
    const response = await apiClient.patch<TeamInboxDetail>(`/team-inboxes/${inboxId}`, data);
    return normalizeTeamInbox(response.data);
  }
  async getDetailedInboxesByTenant(tenantId: string): Promise<TeamInboxDetail[]> {
    const response = await apiClient.get<TeamInboxDetail[]>(`/team-inboxes/tenant/${tenantId}/detailed`);
    return Array.isArray(response.data) ? response.data.map(normalizeTeamInbox) : response.data;
  }

  async getDetailedInboxesByTenantPaged(
    tenantId: string,
    params: { query?: string; status?: "ALL" | "ACTIVE" | "ARCHIVED"; page?: number; size?: number } = {}
  ): Promise<TeamInboxPageResult> {
    const queryParams = new URLSearchParams();
    if (params.query && params.query.trim()) {
      queryParams.append("query", params.query.trim());
    }
    if (params.status && params.status !== "ALL") {
      queryParams.append("status", params.status);
    }
    queryParams.append("page", (params.page ?? 0).toString());
    queryParams.append("size", (params.size ?? 6).toString());

    const response = await apiClient.get<TeamInboxPageResult>(
      `/team-inboxes/tenant/${tenantId}/detailed/paged?${queryParams.toString()}`
    );
    const data = response.data;
    if (data && Array.isArray(data.items)) {
      data.items = data.items.map(normalizeTeamInbox);
    }
    return data;
  }

  async getDeactivationImpact(inboxId: string): Promise<InboxDeactivationImpact> {
    const response = await apiClient.get<InboxDeactivationImpact>(`/team-inboxes/${inboxId}/deactivation-impact`);
    const data = response.data as any;
    if (data) {
      data.isDefault = Boolean(data.isDefault ?? data.default ?? false);
      data.isArchived = Boolean(data.isArchived ?? data.archived ?? false);
    }
    return data;
  }

  async toggleInboxStatus(inboxId: string, payload: DeactivateInboxPayload): Promise<TeamInboxDetail> {
    const response = await apiClient.patch<TeamInboxDetail>(`/team-inboxes/${inboxId}/status`, payload);
    return normalizeTeamInbox(response.data);
  }

  async getTeammateWorkloadsPaged(
    tenantId: string,
    params: { query?: string; inboxId?: string; page: number; size: number }
  ): Promise<PaginatedTeammateWorkload> {
    const queryParams = new URLSearchParams();
    if (params.query) queryParams.append("query", params.query);
    if (params.inboxId && params.inboxId !== "all") queryParams.append("inboxId", params.inboxId);
    queryParams.append("page", params.page.toString());
    queryParams.append("size", params.size.toString());

    const response = await apiClient.get<PaginatedTeammateWorkload>(
      `/team-inboxes/tenant/${tenantId}/teammate-workloads?${queryParams.toString()}`
    );
    return response.data;
  }


  async getOwnAgentStatus(): Promise<AgentStatus> {
    const response = await apiClient.get<ApiResponse<AgentStatus>>("/conversations/agent-status/me");
    return response.data.data;
  }

  async updateAgentStatus(status: "ONLINE" | "AWAY"): Promise<AgentStatus> {
    const response = await apiClient.put<ApiResponse<AgentStatus>>(
      `/conversations/agent-status?status=${encodeURIComponent(status)}`
    );
    return response.data.data;
  }


  async updateConversationStatus(
    conversationId: string,
    status: "BOT_HANDLED" | "PENDING_AGENT" | "AGENT_HANDLED" | "RESOLVED",
    reason?: string
  ): Promise<any> {
    let trigger = "AGENT_TAKE_OVER";
    if (status === "RESOLVED") {
      trigger = "AGENT_RESOLVE";
    } else if (status === "BOT_HANDLED") {
      trigger = "AGENT_RETURN_TO_BOT";
    } else if (status === "PENDING_AGENT") {
      trigger = "AGENT_RETURN_TO_QUEUE";
    }

    const response = await apiClient.patch(`/conversations/${conversationId}/status`, {
      toStatus: status,
      trigger,
      reason: reason || (status === "RESOLVED" ? "Agent resolved conversation" : "Agent updated conversation status")
    });
    return response.data;
  }



}

export const conversationService = new ConversationService();
