import type { TicketFieldType, TicketPriority, TicketStatus } from "@/services/ticket.service";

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
  TEXT: "Text",
  NUMBER: "Number",
  SELECT: "Select",
  DATE: "Date",
  BOOLEAN: "Yes / No",
};

export const TICKET_STATUS_LABELS: Record<TicketStatus, string> = {
  SUBMITTED: "New",
  IN_PROGRESS: "In progress",
  WAITING_ON_CUSTOMER: "Waiting",
  RESOLVED: "Resolved",
};

export const TICKET_PRIORITY_LABELS: Record<TicketPriority, string> = {
  LOW: "Low",
  NORMAL: "Normal",
  HIGH: "High",
  URGENT: "Urgent",
};

export const TICKET_ICON_PRESETS = ["🎟️", "💸", "🐛", "📦", "💳", "🔧", "❓", "⚠️", "📝", "🚚"];

export const DEFAULT_TICKET_ICON = "🎟️";
