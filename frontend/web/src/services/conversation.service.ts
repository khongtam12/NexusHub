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
  lastReadMessageId?: string;
  lastHandoffAt?: string;
  lastMessageContent?: string;
  lastMessageSentAt?: string;
  lastMessageSenderType?: string;

}

export interface ConversationDetailItem extends ConversationListItem {
  contactEmail?: string;
  contactPhone?: string;
  contactCompany?: string;
  contactType?: string;
  contactStatus?: string;
  contactLastActivityAt?: string;
}

type ConversationListApiResponse = {
  data: ConversationListItem[];
};

type ConversationDetailApiResponse = {
  data: ConversationDetailItem;
};

export class ConversationService {
  async getAllConversationsByAgentId(agentId: string): Promise<ConversationListItem[]> {
    try {
      const res = await apiClient.get<ConversationListApiResponse>(`/conversations?agentId=${agentId}`);
      if (res.data && Array.isArray(res.data.data)) {
        console.log("Data:", res.data.data)
        return res.data.data;
      }
    } catch {
      // Keep inbox usable even if conversation service is temporarily unavailable.
    }
    return [];
  }

  async getConversationById(conversationId: string): Promise<ConversationDetailItem | null> {
    try {
      const res = await apiClient.get<ConversationDetailApiResponse>(`/conversations/${conversationId}`);
      return res.data?.data ?? null;
    } catch {
      return null;
    }
  }
}

export const conversationService = new ConversationService();
