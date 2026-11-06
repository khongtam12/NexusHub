import type { TicketSummary } from "@/services/ticket.service";
import { TICKET_PRIORITY_LABELS, TICKET_STATUS_LABELS } from "../utils/ticket-labels";
import { TICKET_PRIORITY_DOT, TICKET_STATUS_CLASS } from "../utils/ticket-styles";

/** Badge ticket trên thẻ hội thoại: mức ưu tiên (chấm màu), mã và trạng thái. */
export function TicketBadge({ ticket }: { ticket?: TicketSummary | null }) {
  if (!ticket) return null;
  const dot = TICKET_PRIORITY_DOT[ticket.priority];
  const title = [
    ticket.typeName ? `${ticket.typeIcon ?? "🎟️"} ${ticket.typeName}` : null,
    ticket.title,
    `Ưu tiên: ${TICKET_PRIORITY_LABELS[ticket.priority]}`,
  ]
    .filter(Boolean)
    .join(" · ");

  return (
    <span
      className={`inline-flex shrink-0 items-center gap-1 rounded border px-1.5 py-px text-[10px] font-semibold ${TICKET_STATUS_CLASS[ticket.status]}`}
      title={title}
      data-ticket-status={ticket.status}
      data-ticket-priority={ticket.priority}
    >
      {dot && <span className={`h-1.5 w-1.5 rounded-full ${dot}`} aria-label={`Ưu tiên ${TICKET_PRIORITY_LABELS[ticket.priority]}`} />}
      <span>#{ticket.number}</span>
      <span className="font-normal opacity-90">{TICKET_STATUS_LABELS[ticket.status]}</span>
    </span>
  );
}
