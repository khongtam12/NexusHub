"use client";

import { DeliveryStatus } from "@/services/message.service";

interface DeliveryStatusBadgeProps {
  status?: DeliveryStatus;
}

export function DeliveryStatusBadge({ status }: DeliveryStatusBadgeProps) {
  if (!status) return null;

  switch (status) {
    case "PENDING":
      return (
        <span className="inline-flex items-center gap-1 text-[10px] text-slate-400" title="Sending">
          Sending
        </span>
      );
    case "SENT":
      return (
        <span className="inline-flex items-center gap-0.5 text-[10px] text-slate-300" title="Sent">
          <span>✓</span> Sent
        </span>
      );
    case "DELIVERED":
      return (
        <span className="inline-flex items-center gap-0.5 text-[10px] text-slate-200" title="Delivered">
          <span className="font-bold">✓✓</span> Delivered
        </span>
      );
    case "READ":
      return (
        <span className="inline-flex items-center gap-0.5 text-[10px] font-semibold text-sky-200" title="Read">
          <span className="font-bold text-sky-300">✓✓</span> Read
        </span>
      );
    case "FAILED":
      return (
        <span className="inline-flex items-center gap-1 text-[10px] text-rose-400 font-semibold" title="Failed to send">
          <span>⚠️</span> Failed
        </span>
      );
    default:
      return null;
  }
}
