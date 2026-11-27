"use client";

import React from "react";

interface StatMetricCardProps {
  title: string;
  value: React.ReactNode;
  unit?: string;
  badge?: {
    label: string;
    variant?: "indigo" | "purple" | "emerald" | "amber";
  };
  icon?: React.ReactNode;
  valueClassName?: string;
}

const BADGE_STYLES = {
  indigo: "border-white/[0.08] bg-[#161922] text-[#F5F6F8]",
  purple: "border-white/[0.1] bg-[#161922] text-[#D1D7E0]",
  emerald: "border-emerald-500/20 bg-emerald-500/10 text-emerald-300",
  amber: "border-amber-500/20 bg-amber-500/10 text-amber-200",
};

export function StatMetricCard({
  title,
  value,
  unit,
  badge,
  icon,
  valueClassName = "text-2xl font-semibold text-[#F5F6F8] tracking-tight tabular-nums",
}: StatMetricCardProps) {
  const badgeStyle = badge?.variant
    ? BADGE_STYLES[badge.variant]
    : BADGE_STYLES.indigo;

  return (
    <div className="rounded-xl border border-white/[0.07] bg-[#12151C] p-5">
      <div className="flex items-center justify-between text-xs text-[#8B93A1]">
        <span>{title}</span>
        {badge ? (
          <span
            className={`rounded-full border px-2.5 py-0.5 text-[11px] font-medium ${badgeStyle}`}
          >
            {badge.label}
          </span>
        ) : (
          icon
        )}
      </div>
      <div className="mt-3 flex items-baseline gap-2">
        <span className={valueClassName}>{value}</span>
        {unit && <span className="text-xs text-[#8B93A1]">{unit}</span>}
      </div>
    </div>
  );
}
