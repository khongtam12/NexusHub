"use client";

import React from "react";

interface SettingSectionProps {
  title: string;
  children: React.ReactNode;
}

export function SettingSection({ title, children }: SettingSectionProps) {
  return (
    <div className="mx-6 mb-8 space-y-3">
      <h2 className="text-[17px] font-bold text-white tracking-tight">{title}</h2>
      <div className="rounded-xl border border-[#353843] bg-[#1D1F28] divide-y divide-[#353843] overflow-hidden">
        {children}
      </div>
    </div>
  );
}
