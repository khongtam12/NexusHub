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
  { value: "OPEN", label: "Đang mở" },
  ...(Object.keys(TICKET_STATUS_LABELS) as TicketStatus[]).map((value) => ({ value, label: TICKET_STATUS_LABELS[value] })),
  { value: "ALL", label: "Tất cả trạng thái" },
];

const PRIORITY_OPTIONS = (["URGENT", "HIGH", "NORMAL", "LOW"] as TicketPriority[]).map((value) => ({
  value,
  label: TICKET_PRIORITY_LABELS[value],
}));

/** Bộ lọc của view Tickets (trạng thái, loại, mức ưu tiên), hiện trên đầu danh sách hội thoại. */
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
    <CrmAntdProvider>
      <div className="flex flex-wrap gap-1.5 border-b border-white/5 px-4 py-2" role="group" aria-label="Lọc ticket">
        <Select
          size="small"
          className="min-w-[120px] flex-1"
          value={value.status}
          options={STATUS_OPTIONS}
          onChange={(status) => onChange({ ...value, status })}
          aria-label="Lọc theo trạng thái"
        />
        <Select
          size="small"
          className="min-w-[110px] flex-1"
          allowClear
          placeholder="Mọi loại"
          value={value.typeId ?? undefined}
          options={types.map((type) => ({ value: type.id, label: `${type.icon || "🎟️"} ${type.name}` }))}
          onChange={(typeId?: string) => onChange({ ...value, typeId: typeId ?? null })}
          aria-label="Lọc theo loại ticket"
        />
        <Select
          size="small"
          className="min-w-[110px] flex-1"
          allowClear
          placeholder="Mọi mức ưu tiên"
          value={value.priority ?? undefined}
          options={PRIORITY_OPTIONS}
          onChange={(priority?: TicketPriority) => onChange({ ...value, priority: priority ?? null })}
          aria-label="Lọc theo mức ưu tiên"
        />
      </div>
    </CrmAntdProvider>
  );
}
