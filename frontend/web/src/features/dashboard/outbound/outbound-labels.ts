import type { CampaignChannel, CampaignStatus, RecipientSkipReason, RecipientStatus } from "@/services/outbound.service";

export const CHANNEL_LABELS: Record<CampaignChannel, string> = {
  EMAIL: "Email",
  TELEGRAM: "Telegram",
};

export const STATUS_LABELS: Record<CampaignStatus, string> = {
  DRAFT: "Nháp",
  SCHEDULED: "Đã lên lịch",
  SENDING: "Đang gửi",
  SENT: "Đã gửi",
  CANCELLED: "Đã huỷ",
  FAILED: "Lỗi",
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
  PENDING: "Chờ gửi",
  DISPATCHED: "Đã đẩy đi",
  SENT: "Đã gửi",
  FAILED: "Lỗi",
  SKIPPED: "Bỏ qua",
};

export const RECIPIENT_STATUS_COLORS: Record<RecipientStatus, string> = {
  PENDING: "default",
  DISPATCHED: "blue",
  SENT: "green",
  FAILED: "red",
  SKIPPED: "default",
};

export const SKIP_REASON_LABELS: Record<RecipientSkipReason, string> = {
  NO_EMAIL: "Không có email",
  UNSUBSCRIBED: "Đã huỷ đăng ký",
  DUPLICATE_ADDRESS: "Trùng địa chỉ",
  NO_TELEGRAM_CHAT: "Chưa nhắn bot này",
  MULTIPLE_TELEGRAM_IDENTITIES: "Nhiều tài khoản Telegram",
};

export const CAMPAIGN_VARIABLES = [
  { token: "{{contact.name}}", label: "Tên" },
  { token: "{{contact.email}}", label: "Email" },
  { token: "{{contact.company}}", label: "Công ty" },
];

export function formatDateTime(value?: string | null) {
  if (!value) return "—";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return "—";
  return date.toLocaleString("vi-VN", { hour12: false });
}
