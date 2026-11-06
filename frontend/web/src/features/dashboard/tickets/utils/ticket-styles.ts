import type { TicketPriority, TicketStatus } from "@/services/ticket.service";

/** Màu pill trạng thái ticket (nền tối của inbox). */
export const TICKET_STATUS_CLASS: Record<TicketStatus, string> = {
  SUBMITTED: "bg-sky-500/15 text-sky-200 border-sky-500/30",
  IN_PROGRESS: "bg-indigo-500/15 text-indigo-200 border-indigo-500/30",
  WAITING_ON_CUSTOMER: "bg-amber-500/15 text-amber-200 border-amber-500/30",
  RESOLVED: "bg-emerald-500/15 text-emerald-200 border-emerald-500/30",
};

/** Chấm màu mức ưu tiên; Bình thường không hiện chấm để danh sách đỡ rối. */
export const TICKET_PRIORITY_DOT: Record<TicketPriority, string | null> = {
  LOW: "bg-slate-400",
  NORMAL: null,
  HIGH: "bg-orange-400",
  URGENT: "bg-rose-500",
};
