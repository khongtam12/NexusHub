import { apiClient } from "./api";

export interface ConversationListItem {
  id: string;
  contactId?: string;
  contactName?: string;
  contactAvatarUrl?: string;
  channelType?: string;
  status?: string;
  assignedAgentId?: string;
  createdAt?: string;
  updatedAt?: string;
  closedAt?: string;
  isSpam?: boolean;
  unreadCount?: number;
  lastReadMessageId?: string;
  lastHandoffAt?: string;
  lastMessageContent?: string;
  lastMessageSentAt?: string;
  lastMessageSenderType?: string;

}

export interface CreateTeamInboxRequest {
  userId: string;
  tenantId: string;
  name: string;
  description: string;
  assignmentMethod: string;
  ignoreAwayStatus: boolean;
  maxAssignmentLimit: number;
  isDefault: boolean;
  memberIds: string[];
  secondaryMemberIds?: string[];
  channelIds: string[];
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
  contactEmail?: string;
  contactPhone?: string;
  contactCompany?: string;
  contactType?: string;
  contactStatus?: string;
  contactLastActivityAt?: string;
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

export class ConversationService {
  async getAllConversationsByAgentId(agentId: string): Promise<ConversationListItem[]> {
    try {
      const res = await apiClient.get<{ data: ConversationListItem[] }>(`/conversations?agentId=${agentId}`);
      if (res.data && Array.isArray(res.data.data)) {
        console.log("Data:", res.data.data);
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
    return response.data;
  }


}

export const conversationService = new ConversationService();
