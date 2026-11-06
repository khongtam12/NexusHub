import type { TicketFieldType, TicketPriority, TicketStatus } from "@/services/ticket.service";

/** Khớp với TicketFieldValidator / TicketTypeService (conversation-service). */
export const TICKET_LIMITS = {
  typeName: 100,
  typeIcon: 16,
  typeDescription: 500,
  fields: 30,
  fieldLabel: 100,
  options: 50,
  optionLength: 100,
  textValue: 1000,
  title: 200,
  description: 5000,
} as const;

export const TICKET_FIELD_TYPE_LABELS: Record<TicketFieldType, string> = {
  TEXT: "Chữ",
  NUMBER: "Số",
  SELECT: "Chọn một",
  DATE: "Ngày",
  BOOLEAN: "Có/không",
};

export const TICKET_STATUS_LABELS: Record<TicketStatus, string> = {
  SUBMITTED: "Mới",
  IN_PROGRESS: "Đang xử lý",
  WAITING_ON_CUSTOMER: "Chờ khách",
  RESOLVED: "Đã xử lý",
};

export const TICKET_PRIORITY_LABELS: Record<TicketPriority, string> = {
  LOW: "Thấp",
  NORMAL: "Bình thường",
  HIGH: "Cao",
  URGENT: "Khẩn cấp",
};

/** Icon gợi ý khi tạo loại ticket; người dùng vẫn gõ được emoji khác. */
export const TICKET_ICON_PRESETS = ["🎟️", "💸", "🐛", "📦", "💳", "🔧", "❓", "⚠️", "📝", "🚚"];

export const DEFAULT_TICKET_ICON = "🎟️";
