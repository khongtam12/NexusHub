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
        <span className="inline-flex items-center gap-1 text-[10px] text-slate-400" title="Đang gửi">
          <span className="animate-spin text-[9px]">⏳</span> Đang gửi
        </span>
      );
    case "SENT":
      return (
        <span className="inline-flex items-center gap-0.5 text-[10px] text-slate-300" title="Đã gửi">
          <span>✓</span> Đã gửi
        </span>
      );
    case "DELIVERED":
      return (
        <span className="inline-flex items-center gap-0.5 text-[10px] text-slate-200" title="Đã nhận">
          <span className="font-bold">✓✓</span> Đã nhận
        </span>
      );
    case "READ":
      return (
        <span className="inline-flex items-center gap-0.5 text-[10px] font-semibold text-sky-200" title="Đã đọc">
          <span className="font-bold text-sky-300">✓✓</span> Đã đọc
        </span>
      );
    case "FAILED":
      return (
        <span className="inline-flex items-center gap-1 text-[10px] text-rose-400 font-semibold" title="Gửi thất bại">
          <span>⚠️</span> Lỗi gửi
        </span>
      );
    default:
      return null;
  }
}
