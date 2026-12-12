import { apiClient } from "./api";

export type CampaignChannel = "EMAIL" | "TELEGRAM";
export type CampaignStatus = "DRAFT" | "SCHEDULED" | "PAUSED" | "SENDING" | "SENT" | "CANCELLED" | "FAILED";
export type RecipientStatus = "PENDING" | "DISPATCHED" | "SENT" | "FAILED" | "SKIPPED";
export type RecipientSkipReason =
  | "NO_EMAIL"
  | "UNSUBSCRIBED"
  | "DUPLICATE_ADDRESS"
  | "NO_TELEGRAM_CHAT"
  | "MULTIPLE_TELEGRAM_IDENTITIES";
export type RecipientFailureReason =
  | "BOT_BLOCKED"
  | "RECIPIENT_UNAVAILABLE"
  | "NO_CHANNEL_IDENTITY"
  | "MULTIPLE_CHANNEL_IDENTITIES"
  | "CHANNEL_UNAVAILABLE"
  | "EMPTY_CONTENT"
  | "DELIVERY_FAILED";

export interface Campaign {
  id: string;
  name: string;
  channel: CampaignChannel;
  channelId: string;
  segmentId: string;
  replyInboxId?: string | null;
  replyInboxName?: string | null;
  subject?: string | null;
  body: string;
  status: CampaignStatus;
  scheduledAt?: string | null;
  startedAt?: string | null;
  finishedAt?: string | null;
  failureReason?: string | null;
  createdBy?: string | null;
  createdAt: string;
  updatedAt: string;
  recipientCounts: Partial<Record<RecipientStatus, number>>;
  repliedCount: number;
}

export interface CampaignRecipient {
  id: string;
  contactId: string;
  contactName?: string | null;
  address?: string | null;
  status: RecipientStatus;
  skipReason?: RecipientSkipReason | null;
  failureReason?: RecipientFailureReason | null;
  conversationId?: string | null;
  dispatchedAt?: string | null;
  sentAt?: string | null;
  repliedAt?: string | null;
}

export interface CampaignPayload {
  name: string;
  channel: CampaignChannel;
  channelId: string;
  segmentId: string;
  replyInboxId?: string | null;
  subject?: string | null;
  body: string;
}

export interface AudiencePreview {
  total: number;
  eligible: number;
  skipped: Partial<Record<RecipientSkipReason, number>>;
}

export interface PageResult<T> {
  items: T[];
  totalItems: number;
  page: number;
  size: number;
  totalPages: number;
  hasNext: boolean;
  hasPrevious: boolean;
}

export interface UnsubscribeInfo {
  maskedEmail: string;
  unsubscribed: boolean;
}

function unwrap<T>(responseData: unknown): T {
  if (responseData && typeof responseData === "object" && "data" in responseData) {
    return (responseData as { data: T }).data;
  }
  return responseData as T;
}

const base = "/outbound/campaigns";

class OutboundService {
  async list(
    params: { status?: CampaignStatus; channel?: CampaignChannel; page?: number; size?: number } = {}
  ): Promise<PageResult<Campaign>> {
    const response = await apiClient.get(base, { params });
    return unwrap<PageResult<Campaign>>(response.data);
  }

  async get(id: string): Promise<Campaign> {
    const response = await apiClient.get(`${base}/${encodeURIComponent(id)}`);
    return unwrap<Campaign>(response.data);
  }

  async recipients(
    id: string,
    params: { status?: RecipientStatus; page?: number; size?: number } = {}
  ): Promise<PageResult<CampaignRecipient>> {
    const response = await apiClient.get(`${base}/${encodeURIComponent(id)}/recipients`, { params });
    return unwrap<PageResult<CampaignRecipient>>(response.data);
  }

  async downloadRecipientsCsv(id: string, tz: string): Promise<Blob> {
    const response = await apiClient.get(`${base}/${encodeURIComponent(id)}/recipients.csv`, {
      params: { tz },
      responseType: "blob",
    });
    return response.data;
  }

  async create(payload: CampaignPayload): Promise<Campaign> {
    const response = await apiClient.post(base, payload);
    return unwrap<Campaign>(response.data);
  }

  async update(id: string, payload: CampaignPayload): Promise<Campaign> {
    const response = await apiClient.put(`${base}/${encodeURIComponent(id)}`, payload);
    return unwrap<Campaign>(response.data);
  }

  async remove(id: string): Promise<void> {
    await apiClient.delete(`${base}/${encodeURIComponent(id)}`);
  }

  async previewAudience(payload: { channel: CampaignChannel; channelId: string; segmentId: string }): Promise<AudiencePreview> {
    const response = await apiClient.post(`${base}/audience-preview`, payload);
    return unwrap<AudiencePreview>(response.data);
  }

  async sendTest(id: string, email: string): Promise<void> {
    await apiClient.post(`${base}/${encodeURIComponent(id)}/test`, { email });
  }

  async schedule(id: string, scheduledAt?: string | null): Promise<Campaign> {
    const response = await apiClient.post(`${base}/${encodeURIComponent(id)}/schedule`, { scheduledAt: scheduledAt ?? null });
    return unwrap<Campaign>(response.data);
  }

  async cancel(id: string): Promise<Campaign> {
    const response = await apiClient.post(`${base}/${encodeURIComponent(id)}/cancel`);
    return unwrap<Campaign>(response.data);
  }

  async unschedule(id: string): Promise<Campaign> {
    const response = await apiClient.post(`${base}/${encodeURIComponent(id)}/unschedule`);
    return unwrap<Campaign>(response.data);
  }

  async duplicate(id: string): Promise<Campaign> {
    const response = await apiClient.post(`${base}/${encodeURIComponent(id)}/duplicate`);
    return unwrap<Campaign>(response.data);
  }

  async unsubscribeInfo(token: string): Promise<UnsubscribeInfo> {
    const response = await apiClient.get(`/public/outbound/unsubscribe/${encodeURIComponent(token)}`);
    return unwrap<UnsubscribeInfo>(response.data);
  }

  async unsubscribe(token: string): Promise<UnsubscribeInfo> {
    const response = await apiClient.post(`/public/outbound/unsubscribe/${encodeURIComponent(token)}`);
    return unwrap<UnsubscribeInfo>(response.data);
  }
}

export const outboundService = new OutboundService();
