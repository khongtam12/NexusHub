"use client";

import React from "react";
import { ChevronRight } from "lucide-react";

interface SettingRowProps {
  title: string;
  description: string;
  control: React.ReactNode;
}

export function SettingRow({ title, description, control }: SettingRowProps) {
  return (
    <div className="flex flex-col md:flex-row items-start justify-between gap-6 p-6">
      <div className="max-w-md space-y-1">
        <h4 className="text-[15px] font-semibold text-white tracking-tight">{title}</h4>
        <p className="text-[13px] text-[#B8BBC4] leading-relaxed">{description}</p>
      </div>
      <div className="shrink-0 w-full md:w-auto flex justify-start md:justify-end">{control}</div>
    </div>
  );
}

export function LinkAction({ label, onClick }: { label: string; onClick?: () => void }) {
  return (
    <button
      type="button"
      onClick={onClick}
      className="flex items-center gap-1.5 text-xs font-semibold text-[#D8DAE5] hover:text-white transition cursor-pointer"
    >
      <span>{label}</span>
      <ChevronRight className="w-3.5 h-3.5 text-[#A1A3AF]" />
    </button>
  );
}
