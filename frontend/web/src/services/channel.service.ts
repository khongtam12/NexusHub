import { ApiError, apiClient } from "./api";

export type ChannelType = "WEB_WIDGET" | "TELEGRAM" | "FB_MESSENGER" | "INSTAGRAM" | "EMAIL" | "ZALO_BOT";

export interface ChannelConfig {
  title?: string;
  domain?: string;
  enforceDomain?: boolean;
  targetInboxId?: string;
  primaryColor?: string;
  logoUrl?: string;
  welcomeMessage?: string;
  preChatForm?: "OFF" | "OPTIONAL" | "REQUIRED";
  /** Telegram: chỉ nhận giá trị thật khi gửi lên; server luôn trả về dạng đã che. */
  botToken?: string;
  /** Telegram: username của bot, không kèm @. */
  botUsername?: string;
  /** Zalo Bot: tên hiển thị của bot, lấy từ getMe. */
  botName?: string;
  botId?: string;
  accountType?: string;
  pageAccessToken?: string;
  pageId?: string;
  appSecret?: string;
  verifyToken?: string;

  // ── Email Channel fields (mới thêm) ──
  email?: string;
  displayName?: string;
  autoForward?: boolean;
  autoReplyEnabled?: boolean;
  autoReplyMessage?: string;
  convertToTickets?: boolean;
  defaultTicketType?: string;
  defaultSignature?: string;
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
  channelType: ChannelType;
  displayName: string;
  domain?: string;
  targetInboxId?: string;
  config: ChannelConfig;
}

export interface TelegramBrandSyncResult {
  brandId: string;
  brandName: string;
  nameUpdated: boolean;
  photoUpdated: boolean;
  photoSkippedReason: "NO_LOGO" | null;
  errors: string[];
}

function isTelegramBrandSyncResult(value: unknown): value is TelegramBrandSyncResult {
  return !!value && typeof value === "object" && Array.isArray((value as TelegramBrandSyncResult).errors);
}

export interface WidgetIdentityKeyStatus {
  enabled: boolean;
  keyHint: string | null;
  rotatedAt: string | null;
  signingKey?: string | null;
}

export interface ChannelResponse {
  id: string;
  tenantId: string;
  channelType: ChannelType;
  displayName: string;
  config: ChannelConfig | Record<string, unknown>;
  isActive: boolean;
  brandId?: string | null;
  embedScriptSnippet: string;
}

/** Tình trạng webhook của một kênh Telegram. */
export interface TelegramConnectionResponse {
  channelId: string;
  botUsername?: string;
  connected: boolean;
  webhookUrl?: string;
  expectedWebhookUrl?: string;
  pendingUpdateCount?: number;
  /** Lý do Telegram gọi hụt lần gần nhất, lấy nguyên văn từ Bot API. */
  lastErrorMessage?: string;
  /** Unix time (giây) của lỗi Telegram nói trên. */
  lastErrorDate?: number;
  /** true khi lỗi Telegram có từ trước lần đăng ký webhook gần nhất - tức đã cũ, không phải tình trạng hiện tại. */
  lastErrorStale?: boolean;
  /** Lỗi của chính hệ thống khi xử lý tin nhắn tới (Telegram không thấy vì webhook luôn trả 200). */
  lastInboundErrorMessage?: string;
  /** Unix time (giây) của lỗi xử lý nói trên. */
  lastInboundErrorAt?: number;
  message?: string;
}

export interface ZaloBotConnectionResponse {
  channelId: string;
  botName?: string;
  botId?: string;
  accountType?: string;
  connected: boolean;
  webhookUrl?: string;
  expectedWebhookUrl?: string;
  verificationOk?: boolean;
  verificationOutcome?: string;
  verificationHint?: string;
  lastInboundErrorMessage?: string;
  lastInboundErrorAt?: number;
  message?: string;
}

export interface InstagramConnectionResponse {
  channelId: string;
  igUserId?: string;
  username?: string;
  status?: string;
  expectedWebhookUrl?: string;
  webhookSubscribed: boolean;
  tokenExpiresAt?: number;
  connectedAt?: number;
  lastInboundError?: string;
  lastInboundErrorAt?: number;
}

export interface InstagramOAuthStartResponse {
  authorizationUrl: string;
  state: string;
}

export interface FacebookConnectionResponse {
  channelId: string;
  pageId?: string;
  configured: boolean;
  active: boolean;
  webhookUrl?: string;
  verifyToken?: string;
  lastInboundErrorMessage?: string;
  lastInboundErrorAt?: number;
  message?: string;
}
export interface FacebookOAuthPageSelection {
  selectionToken: string;
  pages: {
    id: string;
    name: string;
    connectionStatus?: "AVAILABLE" | "CONNECTED_IN_CURRENT_WORKSPACE" | "CONNECTED_IN_OTHER_WORKSPACE" | string;
    reason?: string;
  }[];
}

export interface FacebookOAuthStartResponse {
  authorizationUrl: string;
  state: string;
}

export interface EmailChannelResponse {
  id: string;
  displayName: string;
  mailboxEmail: string;
  mailProvider?: "GMAIL" | "MICROSOFT_GRAPH" | "IMAP" | "SMTP";
  targetInboxId?: string;
  targetInboxName?: string;
  isActive: boolean;
}

export class ChannelService {

  async createChannel(payload: CreateChannelPayload): Promise<ChannelResponse> {
    const response = await apiClient.post<ChannelResponse>("/channels", payload);

    return response.data;
  }


  async getChannelsByTenant(tenantId: string): Promise<ChannelResponse[]> {
    const response = await apiClient.get<ChannelResponse[]>(`/channels/tenant/${tenantId}`);
    return response.data;
  }
  async getWebWidgetChannelsByTenant(tenantId: string): Promise<ChannelResponse[]> {
    const response = await apiClient.get<ChannelResponse[]>(`/channels/tenant/web-widget/${tenantId}`);
    return response.data;
  }
  async getEmailChannelsByTenant(tenantId: string): Promise<EmailChannelResponse[]> {
    const response = await apiClient.get<EmailChannelResponse[]>(`/channels/tenant/email/${tenantId}`);
    return response.data;
  }
  async getEmailChannelsActiveByTenant(tenantId: string): Promise<EmailChannelResponse[]> {
    const response = await apiClient.get<EmailChannelResponse[]>(`/channels/tenant/email/${tenantId}/active`);
    return response.data;
  }


  /**
   * Endpoint trả về mọi kênh của tenant bất kể loại, nên mỗi trang cấu hình phải
   * tự lọc - không thì kênh Telegram hiện lẫn trong trang Web Widget.
   */
  async getChannelsByType(tenantId: string, channelType: ChannelType): Promise<ChannelResponse[]> {
    const channels = await this.getChannelsByTenant(tenantId);
    return channels.filter((channel) => channel.channelType === channelType);
  }

  async toggleChannelStatus(id: string): Promise<ChannelResponse> {
    const response = await apiClient.patch<ChannelResponse>(`/channels/${id}/toggle`);
    return response.data;
  }

  async updateChannel(id: string, payload: { displayName?: string; domain?: string; targetInboxId?: string; config?: ChannelConfig; isActive?: boolean }): Promise<ChannelResponse> {
    const response = await apiClient.put<ChannelResponse>(`/channels/${id}`, payload);
    return response.data;
  }

  async assignBrand(id: string, brandId: string): Promise<ChannelResponse> {
    const response = await apiClient.put<ChannelResponse>(`/channels/${id}/brand`, { brandId });
    return response.data;
  }

  async syncTelegramBrand(id: string): Promise<TelegramBrandSyncResult> {
    try {
      const response = await apiClient.post<TelegramBrandSyncResult>(`/channels/${id}/telegram/brand-sync`);
      return response.data;
    } catch (err) {
      if (err instanceof ApiError && err.status === 502 && isTelegramBrandSyncResult(err.data)) {
        return err.data;
      }
      throw err;
    }
  }

  async deleteChannel(id: string): Promise<void> {
    await apiClient.delete(`/channels/${id}`);
  }

  /** Hỏi Telegram xem webhook của kênh đang trỏ đúng chỗ chưa. */
  async getTelegramConnection(id: string): Promise<TelegramConnectionResponse> {
    const response = await apiClient.get<TelegramConnectionResponse>(`/channels/${id}/telegram/connection`);
    return response.data;
  }

  /** Đăng ký lại webhook - cần khi URL công khai đổi (tunnel dev đổi địa chỉ). */
  async reconnectTelegram(id: string): Promise<TelegramConnectionResponse> {
    const response = await apiClient.post<TelegramConnectionResponse>(`/channels/${id}/telegram/reconnect`);
    return response.data;
  }

  async getZaloBotConnection(id: string): Promise<ZaloBotConnectionResponse> {
    const response = await apiClient.get<ZaloBotConnectionResponse>(`/channels/${id}/zalo-bot/connection`);
    return response.data;
  }

  async reconnectZaloBot(id: string): Promise<ZaloBotConnectionResponse> {
    const response = await apiClient.post<ZaloBotConnectionResponse>(`/channels/${id}/zalo-bot/reconnect`);
    return response.data;
  }

  async getFacebookConnection(id: string): Promise<FacebookConnectionResponse> {
    const response = await apiClient.get<FacebookConnectionResponse>(`/channels/${id}/facebook/connection`);
    return response.data;
  }

  async startFacebookOAuth(payload: { targetInboxId?: string; popupOrigin?: string }): Promise<FacebookOAuthStartResponse> {
    const response = await apiClient.post<FacebookOAuthStartResponse>("/channels/facebook/oauth/start", payload);
    return response.data;
  }
  async startFacebookReconnectOAuth(id: string, payload: { popupOrigin?: string }): Promise<FacebookOAuthStartResponse> {
    const response = await apiClient.post<FacebookOAuthStartResponse>(`/channels/${id}/facebook/oauth/start`, payload);
    return response.data;
  }
  async connectFacebookSelectedPage(selectionToken: string, pageId: string): Promise<ChannelResponse> {
    const response = await apiClient.post<ChannelResponse>("/channels/facebook/oauth/connect", { selectionToken, pageId });
    return response.data;
  }
  async reconnectFacebookSelectedPage(id: string, selectionToken: string, pageId: string): Promise<ChannelResponse> {
    const response = await apiClient.post<ChannelResponse>(`/channels/${id}/facebook/oauth/connect`, { selectionToken, pageId });
    return response.data;
  }

  async getInstagramConnection(id: string): Promise<InstagramConnectionResponse> {
    const response = await apiClient.get<InstagramConnectionResponse>(`/channels/${id}/instagram/connection`);
    return response.data;
  }

  async reconnectInstagram(id: string): Promise<InstagramConnectionResponse> {
    const response = await apiClient.post<InstagramConnectionResponse>(`/channels/${id}/instagram/reconnect`);
    return response.data;
  }

  async startInstagramOAuth(payload: { targetInboxId?: string; popupOrigin?: string }): Promise<InstagramOAuthStartResponse> {
    const response = await apiClient.post<InstagramOAuthStartResponse>("/channels/instagram/oauth/start", payload);
    return response.data;
  }

  async startInstagramReconnectOAuth(id: string, payload: { popupOrigin?: string }): Promise<InstagramOAuthStartResponse> {
    const response = await apiClient.post<InstagramOAuthStartResponse>(`/channels/${id}/instagram/oauth/start`, payload);
    return response.data;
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
    smtpHost: string;
    smtpPort: number;
    smtpUsername: string;
    smtpPassword: string;
    smtpSslEnabled?: boolean;
    smtpStartTlsEnabled?: boolean;
  }): Promise<void> {
    await apiClient.post("/mailboxes/imap/connect", payload);
  }
  async getWidgetIdentityKey(channelId: string): Promise<WidgetIdentityKeyStatus> {
    const response = await apiClient.get<WidgetIdentityKeyStatus>(`/channels/${channelId}/widget-identity`);
    return response.data;
  }

  async rotateWidgetIdentityKey(channelId: string): Promise<WidgetIdentityKeyStatus> {
    const response = await apiClient.post<WidgetIdentityKeyStatus>(`/channels/${channelId}/widget-identity/rotate`);
    return response.data;
  }

  async revokeWidgetIdentityKey(channelId: string): Promise<void> {
    await apiClient.delete(`/channels/${channelId}/widget-identity`);
  }
}

export const channelService = new ChannelService();
