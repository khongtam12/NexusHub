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

export const FAILURE_REASON_LABELS: Record<RecipientFailureReason, string> = {
  BOT_BLOCKED: "Khách đã chặn bot",
  RECIPIENT_UNAVAILABLE: "Tài khoản Telegram không còn nhận được tin",
  NO_CHANNEL_IDENTITY: "Contact chưa có định danh Telegram",
  MULTIPLE_CHANNEL_IDENTITIES: "Contact có nhiều tài khoản Telegram",
  CHANNEL_UNAVAILABLE: "Kênh gửi đang tạm dừng hoặc không dùng được",
  EMPTY_CONTENT: "Nội dung trống sau khi thay biến",
  DELIVERY_FAILED: "Gửi không thành công",
};

export const CAMPAIGN_VARIABLES: { token: string; label: string; channels: CampaignChannel[] }[] = [
  { token: "{{contact.name}}", label: "Tên", channels: ["EMAIL", "TELEGRAM"] },
  { token: "{{contact.email}}", label: "Email", channels: ["EMAIL"] },
  { token: "{{contact.company}}", label: "Công ty", channels: ["EMAIL", "TELEGRAM"] },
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
    return new Intl.DateTimeFormat("vi-VN", { ...DATE_TIME_OPTIONS, timeZone }).format(date);
  } catch {
    return date.toLocaleString("vi-VN", { hour12: false });
  }
}
