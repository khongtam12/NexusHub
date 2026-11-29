import { getActiveTenantTimezone } from "@/utils/timezone";
import type {
  CampaignChannel,
  CampaignStatus,
  RecipientFailureReason,
  RecipientSkipReason,
  RecipientStatus,
} from "@/services/outbound.service";

export const CHANNEL_LABELS: Record<CampaignChannel, string> = {
  EMAIL: "Email",
  TELEGRAM: "Telegram",
};

export const STATUS_LABELS: Record<CampaignStatus, string> = {
  DRAFT: "Draft",
  SCHEDULED: "Scheduled",
  SENDING: "Sending",
  SENT: "Sent",
  CANCELLED: "Cancelled",
  FAILED: "Failed",
};

export const STATUS_COLORS: Record<CampaignStatus, string> = {
  DRAFT: "default",
  SCHEDULED: "blue",
  SENDING: "processing",
  SENT: "green",
  CANCELLED: "default",
  FAILED: "red",
};

export const RECIPIENT_STATUS_LABELS: Record<RecipientStatus, string> = {
  PENDING: "Pending",
  DISPATCHED: "Dispatched",
  SENT: "Sent",
  FAILED: "Failed",
  SKIPPED: "Skipped",
};

export const RECIPIENT_STATUS_COLORS: Record<RecipientStatus, string> = {
  PENDING: "default",
  DISPATCHED: "blue",
  SENT: "green",
  FAILED: "red",
  SKIPPED: "default",
};

export const SKIP_REASON_LABELS: Record<RecipientSkipReason, string> = {
  NO_EMAIL: "No email",
  UNSUBSCRIBED: "Unsubscribed",
  DUPLICATE_ADDRESS: "Duplicate address",
  NO_TELEGRAM_CHAT: "No Telegram chat with this bot",
  MULTIPLE_TELEGRAM_IDENTITIES: "Multiple Telegram identities",
};

export const FAILURE_REASON_LABELS: Record<RecipientFailureReason, string> = {
  BOT_BLOCKED: "Customer blocked the bot",
  RECIPIENT_UNAVAILABLE: "Telegram account can no longer receive messages",
  NO_CHANNEL_IDENTITY: "Contact has no Telegram identity",
  MULTIPLE_CHANNEL_IDENTITIES: "Contact has multiple Telegram accounts",
  CHANNEL_UNAVAILABLE: "Sender channel is paused or unavailable",
  EMPTY_CONTENT: "Content is empty after rendering variables",
  DELIVERY_FAILED: "Delivery failed",
};

export const CAMPAIGN_VARIABLES: { token: string; label: string; channels: CampaignChannel[] }[] = [
  { token: "{{contact.name}}", label: "Name", channels: ["EMAIL", "TELEGRAM"] },
  { token: "{{contact.email}}", label: "Email", channels: ["EMAIL"] },
  { token: "{{contact.company}}", label: "Company", channels: ["EMAIL", "TELEGRAM"] },
];

const DATE_TIME_OPTIONS: Intl.DateTimeFormatOptions = {
  hour12: false,
  year: "numeric",
  month: "2-digit",
  day: "2-digit",
  hour: "2-digit",
  minute: "2-digit",
  second: "2-digit",
};

export function formatDateTime(value?: string | null, timeZone: string = getActiveTenantTimezone()) {
  if (!value) return "—";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return "—";
  try {
    return new Intl.DateTimeFormat("en-US", { ...DATE_TIME_OPTIONS, timeZone }).format(date);
  } catch {
    return date.toLocaleString("en-US", { hour12: false });
  }
}
