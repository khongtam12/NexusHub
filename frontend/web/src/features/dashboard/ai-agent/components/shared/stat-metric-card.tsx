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
  indigo: "border-[#1f212e] bg-[#181a24] text-[#F5F6F8]",
  purple: "border-purple-500/30 bg-purple-500/10 text-purple-300",
  emerald: "border-emerald-500/30 bg-emerald-500/10 text-emerald-400",
  amber: "border-amber-500/30 bg-amber-500/10 text-amber-400",
};

export function StatMetricCard({
  title,
  value,
  unit,
  badge,
  icon,
  valueClassName = "text-2xl font-bold text-[#F5F6F8] tracking-tight",
}: StatMetricCardProps) {
  const badgeStyle = badge?.variant ? BADGE_STYLES[badge.variant] : BADGE_STYLES.indigo;

  return (
    <div className="rounded-xl border border-[#1f212e] bg-[#12131a] p-5 shadow-xs">
      <div className="flex items-center justify-between text-xs font-medium text-[#8B93A1]">
        <span>{title}</span>
        {badge ? (
          <span className={`rounded-md border px-2 py-0.5 text-[11px] font-medium ${badgeStyle}`}>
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
