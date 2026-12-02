"use client";

import React from "react";

interface SettingSectionProps {
  title: string;
  children: React.ReactNode;
}

export function SettingSection({ title, children }: SettingSectionProps) {
  return (
    <div className="space-y-3">
      <h3 className="text-sm font-semibold text-white tracking-tight">{title}</h3>
      <div className="rounded-2xl border border-slate-800/80 bg-[#14151b] divide-y divide-slate-800/80 overflow-hidden">
        {children}
      </div>
    </div>
  );
}
