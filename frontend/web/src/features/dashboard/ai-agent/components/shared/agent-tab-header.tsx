"use client";

import React from "react";
import { MessageSquare, Plus } from "lucide-react";

interface AgentTabHeaderProps {
  badgeText: string;
  tagText?: string;
  title: string;
  description: string;
  icon?: React.ReactNode;
  onOpenTestLab?: () => void;
  primaryAction?: {
    label: string;
    icon?: React.ReactNode;
    onClick: () => void;
  };
  extraActions?: React.ReactNode;
}

export function AgentTabHeader({
  badgeText,
  tagText,
  title,
  description,
  icon,
  onOpenTestLab,
  primaryAction,
  extraActions,
}: AgentTabHeaderProps) {
  return (
    <div className="flex flex-col gap-4 border-b border-white/[0.07] pb-6 lg:flex-row lg:items-end lg:justify-between">
      <div>
        <div className="flex items-center gap-2">
          <span className="text-xs text-[#8B93A1]">
            {badgeText}
          </span>
          {tagText && (
            <span className="rounded-full border border-white/[0.08] bg-[#161922] px-2.5 py-0.5 text-[11px] font-medium text-[#9BA3B2]">
              {tagText}
            </span>
          )}
        </div>
        <div className="mt-1.5 flex items-center gap-2.5">
          {icon && (
            <span className="flex h-7 w-7 items-center justify-center rounded-lg border border-white/[0.08] bg-[#12151C] text-[#D1D7E0]">
              {icon}
            </span>
          )}
          <h1 className="text-xl font-semibold tracking-tight text-[#F5F6F8] sm:text-2xl">
            {title}
          </h1>
        </div>
        <p className="mt-1.5 max-w-2xl text-xs sm:text-sm leading-relaxed text-[#8B93A1]">
          {description}
        </p>
      </div>

      <div className="flex flex-wrap items-center gap-2.5">
        {onOpenTestLab && (
          <button
            type="button"
            onClick={onOpenTestLab}
            className="inline-flex h-9 items-center gap-1.5 rounded-lg border border-white/[0.08] bg-[#12151C] px-3.5 text-xs font-medium text-[#D1D7E0] transition-colors duration-150 ease-out hover:bg-[#191E28] hover:text-[#F5F6F8] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
          >
            <MessageSquare className="h-3.5 w-3.5 text-[#8B93A1]" />
            <span>Test replies</span>
          </button>
        )}

        {extraActions}

        {primaryAction && (
          <button
            type="button"
            onClick={primaryAction.onClick}
            className="inline-flex h-9 items-center gap-1.5 rounded-lg bg-[#F5F6F8] px-4 text-xs font-medium text-[#0B0D12] transition-colors duration-150 ease-out hover:bg-white cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] focus-visible:ring-offset-2 focus-visible:ring-offset-[#0B0D12]"
          >
            {primaryAction.icon ?? <Plus className="h-3.5 w-3.5" />}
            <span>{primaryAction.label}</span>
          </button>
        )}
      </div>
    </div>
  );
}
