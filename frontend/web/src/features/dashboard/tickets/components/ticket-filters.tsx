"use client";

import { useEffect, useState } from "react";
import { Select } from "antd";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import {
  ticketService,
  type TicketListFilters,
  type TicketPriority,
  type TicketStatus,
  type TicketType,
} from "@/services/ticket.service";
import { TICKET_PRIORITY_LABELS, TICKET_STATUS_LABELS } from "../utils/ticket-labels";

const STATUS_OPTIONS = [
  { value: "OPEN", label: "Open" },
  ...(Object.keys(TICKET_STATUS_LABELS) as TicketStatus[]).map((value) => ({ value, label: TICKET_STATUS_LABELS[value] })),
  { value: "ALL", label: "All statuses" },
];

const PRIORITY_OPTIONS = (["URGENT", "HIGH", "NORMAL", "LOW"] as TicketPriority[]).map((value) => ({
  value,
  label: TICKET_PRIORITY_LABELS[value],
}));

export function TicketFilters({ value, onChange }: { value: TicketListFilters; onChange: (next: TicketListFilters) => void }) {
  const [types, setTypes] = useState<TicketType[]>([]);

  useEffect(() => {
    let cancelled = false;
    ticketService
      .listTypes()
      .then((list) => {
        if (!cancelled) setTypes(list);
      })
      .catch(() => undefined);
    return () => {
      cancelled = true;
    };
  }, []);

  return (
    <div className="shrink-0">
      <CrmAntdProvider>
        <div className="flex flex-wrap gap-1.5 border-b border-white/[0.06] bg-[#11151E] px-3.5 py-2.5" role="group" aria-label="Filter tickets">
          <Select
            size="small"
            className="min-w-[115px] flex-1"
            value={value.status}
            options={STATUS_OPTIONS}
            onChange={(status) => onChange({ ...value, status })}
            aria-label="Filter by status"
          />
          <Select
            size="small"
            className="min-w-[110px] flex-1"
            allowClear
            placeholder="All types"
            value={value.typeId ?? undefined}
            options={types.map((type) => ({ value: type.id, label: `${type.icon || "🎟️"} ${type.name}` }))}
            onChange={(typeId?: string) => onChange({ ...value, typeId: typeId ?? null })}
            aria-label="Filter by ticket type"
          />
          <Select
            size="small"
            className="min-w-[110px] flex-1"
            allowClear
            placeholder="All priorities"
            value={value.priority ?? undefined}
            options={PRIORITY_OPTIONS}
            onChange={(priority?: TicketPriority) => onChange({ ...value, priority: priority ?? null })}
            aria-label="Filter by priority"
          />
        </div>
      </CrmAntdProvider>
    </div>
  );
}
