import { apiClient } from "./api";

export interface ChannelConfig {
  title?: string;
  domain?: string;
  targetInboxId?: string;
  primaryColor?: string;
  logoUrl?: string;
  welcomeMessage?: string;

  // ── Email Channel fields (mới thêm) ──
  email?: string;
  displayName?: string;
  autoForward?: boolean;
  autoReplyEnabled?: boolean;
  autoReplyMessage?: string;
  markAutoresponderAsSpam?: boolean;
  createConvOnClosedReply?: boolean;
  includeConversationHistory?: boolean;
  replyToSenderOnly?: boolean;
  convertToTickets?: boolean;
  defaultTicketType?: string;
  detectForwardedCustomers?: boolean;
  splitOnSubjectChange?: boolean;
  defaultSignature?: string;
  emailNotifConversationUpdates?: boolean;
  emailNotifTicketUpdates?: boolean;
  fileHostingMode?: "HOSTED" | "ATTACHED";
  mailProvider?: "GMAIL" | "MICROSOFT_GRAPH" | "IMAP" | "SMTP";
  mailboxEmail?: string;
  fromName?: string;
  replyTo?: string;
  autoForwardEnabled?: boolean;
  oauthConnectionId?: string;
  connectionStatus?: "DISCONNECTED" | "CONNECTING" | "CONNECTED";
  imapHost?: string;
  imapPort?: number;
  imapUsername?: string;
  imapFolder?: string;
  imapSslEnabled?: boolean;
}

export interface CreateChannelPayload {
  tenantId?: string;
  channelType: "WEB_WIDGET" | "TELEGRAM" | "FB_MESSENGER" | "EMAIL";
  displayName: string;
  domain?: string;
  targetInboxId?: string;
  config: ChannelConfig;
}

export interface ChannelResponse {
  id: string;
  tenantId: string;
  channelType: "WEB_WIDGET" | "TELEGRAM" | "FB_MESSENGER" | "EMAIL";
  displayName: string;
  config: ChannelConfig | Record<string, unknown>;
  isActive: boolean;
  embedScriptSnippet: string;
}

export class ChannelService {

  async createChannel(payload: CreateChannelPayload): Promise<ChannelResponse> {
    const response = await apiClient.post<ChannelResponse>("/channels", payload);

    return response.data;
  }


  async getChannelsByTenant(tenantId: string): Promise<ChannelResponse[]> {
    const response = await apiClient.get<ChannelResponse[]>(`/channels/tenant/${tenantId}`);
    console.log("Channels:", response.data);
    return response.data;
  }
  async getActiveEmailChannelsByTenant(tenantId: string): Promise<ChannelResponse[]> {
    const response = await apiClient.get<ChannelResponse[]>(`/channels/tenant/email/${tenantId}`);
    return response.data;
  }


  async toggleChannelStatus(id: string): Promise<ChannelResponse> {
    const response = await apiClient.patch<ChannelResponse>(`/channels/${id}/toggle`);
    return response.data;
  }

  async updateChannel(id: string, payload: { displayName?: string; domain?: string; targetInboxId?: string; config?: ChannelConfig; isActive?: boolean }): Promise<ChannelResponse> {
    const response = await apiClient.put<ChannelResponse>(`/channels/${id}`, payload);
    return response.data;
  }

  async deleteChannel(id: string): Promise<void> {
    await apiClient.delete(`/channels/${id}`);
  }


  async startMailboxOAuth(
    provider: "GMAIL" | "MICROSOFT_GRAPH",
    payload: { tenantId: string; displayName?: string; redirectUri: string }
  ) {
    const response = await apiClient.post<{ provider: string; authUrl: string; state: string }>(
      `/mailboxes/oauth/${provider}/start`,
      payload
    );
    return response.data;
  }

  async connectImapMailbox(payload: {
    tenantId: string;
    mailboxEmail: string;
    displayName?: string;
    imapHost: string;
    imapPort?: number;
    imapUsername?: string;
    imapPassword: string;
    imapFolder?: string;
    imapSslEnabled?: boolean;
  }): Promise<void> {
    await apiClient.post("/mailboxes/imap/connect", payload);
  }
}

export const channelService = new ChannelService();
