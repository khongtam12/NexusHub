import { apiClient } from "./api";

export type ChannelType = "WEB_WIDGET" | "TELEGRAM" | "FB_MESSENGER";

export interface ChannelConfig {
  title?: string;
  domain?: string;
  targetInboxId?: string;
  primaryColor?: string;
  logoUrl?: string;
  welcomeMessage?: string;
  /** Telegram: chỉ nhận giá trị thật khi gửi lên; server luôn trả về dạng đã che. */
  botToken?: string;
  /** Telegram: username của bot, không kèm @. */
  botUsername?: string;
}

export interface CreateChannelPayload {
  tenantId?: string;
  channelType: ChannelType;
  displayName: string;
  domain?: string;
  targetInboxId?: string;
  config: ChannelConfig;
}

export interface ChannelResponse {
  id: string;
  tenantId: string;
  channelType: ChannelType;
  displayName: string;
  config: ChannelConfig | any;
  isActive: boolean;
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

export class ChannelService {

  async createChannel(payload: CreateChannelPayload): Promise<ChannelResponse> {
    const response = await apiClient.post<ChannelResponse>("/channels", payload);

    return response.data;
  }


  async getChannelsByTenant(tenantId: string): Promise<ChannelResponse[]> {
    const response = await apiClient.get<ChannelResponse[]>(`/channels/tenant/${tenantId}`);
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
}

export const channelService = new ChannelService();
