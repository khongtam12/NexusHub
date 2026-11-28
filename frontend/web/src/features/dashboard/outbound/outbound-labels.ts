import type { CampaignChannel, CampaignStatus, RecipientSkipReason, RecipientStatus } from "@/services/outbound.service";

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

export const CAMPAIGN_VARIABLES = [
  { token: "{{contact.name}}", label: "Name" },
  { token: "{{contact.email}}", label: "Email" },
  { token: "{{contact.company}}", label: "Company" },
];

export function formatDateTime(value?: string | null) {
  if (!value) return "—";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return "—";
  return date.toLocaleString("en-US", { hour12: false });
}
