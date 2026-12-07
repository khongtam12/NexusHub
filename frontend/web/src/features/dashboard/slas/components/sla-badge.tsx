"use client";

import type { SlaSummary } from "@/services/sla.service";
import { METRIC_LABEL, slaBadgeText, slaTone, type SlaTone } from "../utils/sla-state";

const TONE_CLASS: Record<SlaTone, string> = {
  ok: "border-white/10 bg-white/5 text-slate-300",
  warning: "border-amber-500/40 bg-amber-500/15 text-amber-200",
  breached: "border-rose-500/40 bg-rose-500/15 text-rose-200",
};

const TONE_TEXT: Record<SlaTone, string> = {
  ok: "running",
  warning: "due soon",
  breached: "breached",
};

/** Badge đếm ngược của mục tiêu SLA gấp nhất trong danh sách hội thoại. */
export function SlaBadge({ sla, now }: { sla?: SlaSummary | null; now: number }) {
  if (!sla) return null;
  const tone = slaTone(sla, now);
  const due = new Date(sla.dueAt).toLocaleString("vi-VN", { hour: "2-digit", minute: "2-digit", day: "2-digit", month: "2-digit" });
  return (
    <span
      className={`inline-flex shrink-0 items-center gap-1 rounded-md border px-1.5 py-px text-[10px] font-semibold tabular-nums ${TONE_CLASS[tone]}`}
      title={`SLA ${METRIC_LABEL[sla.metric]}: ${TONE_TEXT[tone]}, due ${due}`}
      data-sla-tone={tone}
    >
      <span aria-hidden>⏱</span>
      {slaBadgeText(sla, now)}
    </span>
  );
}
