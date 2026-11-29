"use client";

import React from "react";
import { ChevronRight } from "lucide-react";

interface SettingRowProps {
  title: string;
  description: string;
  control: React.ReactNode;
  comingSoon?: boolean;
}

export function SettingRow({ title, description, control, comingSoon }: SettingRowProps) {
  return (
    <div className="flex flex-col md:flex-row items-start justify-between gap-6 p-6">
      <div className="max-w-md space-y-1">
        <div className="flex items-center gap-2">
          <h4 className="text-[15px] font-semibold text-white tracking-tight">{title}</h4>
          {comingSoon && (
            <span className="shrink-0 rounded-md border border-orange-500/20 bg-orange-500/10 px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wide text-orange-400">
              Coming soon
            </span>
          )}
        </div>
        <p className="text-[13px] text-[#B8BBC4] leading-relaxed">{description}</p>
      </div>
      <div className="shrink-0 w-full md:w-auto flex justify-start md:justify-end">{control}</div>
    </div>
  );
}

export function LinkAction({
  label,
  onClick,
  disabled,
}: {
  label: string;
  onClick?: () => void;
  disabled?: boolean;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      disabled={disabled}
      className="flex items-center gap-1.5 text-xs font-semibold text-[#D8DAE5] hover:text-white transition cursor-pointer disabled:cursor-not-allowed disabled:opacity-50 disabled:hover:text-[#D8DAE5]"
    >
      <span>{label}</span>
      <ChevronRight className="w-3.5 h-3.5 text-[#A1A3AF]" />
    </button>
  );
}
