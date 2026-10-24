"use client";

import React from "react";
import { FlaskConical, Plus } from "lucide-react";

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
    <div className="flex flex-col gap-4 border-b border-[#1f212e] pb-5 lg:flex-row lg:items-end lg:justify-between">
      <div>
        <div className="flex items-center gap-2">
          <span className="text-xs font-medium text-[#8B93A1]">
            {badgeText}
          </span>
          {tagText && (
            <span className="rounded-md border border-[#1f212e] bg-[#12131a] px-2 py-0.5 text-[11px] font-mono text-[#B5BBC5]">
              {tagText}
            </span>
          )}
        </div>
        <div className="mt-1.5 flex items-center gap-2.5">
          {icon && (
            <span className="flex h-7 w-7 items-center justify-center rounded-lg border border-[#1f212e] bg-[#12131a] text-[#DCE6F2]">
              {icon}
            </span>
          )}
          <h1 className="text-xl font-bold tracking-tight text-[#F5F6F8] sm:text-2xl">
            {title}
          </h1>
        </div>
        <p className="mt-1.5 max-w-2xl text-xs sm:text-sm leading-relaxed text-[#B5BBC5]">
          {description}
        </p>
      </div>

      <div className="flex flex-wrap items-center gap-2.5">
        {onOpenTestLab && (
          <button
            type="button"
            onClick={onOpenTestLab}
            className="inline-flex h-9 items-center gap-1.5 rounded-lg border border-[#1f212e] bg-[#12131a] px-3.5 text-xs font-medium text-[#F5F6F8] transition hover:bg-[#1f2230] cursor-pointer active:scale-98"
          >
            <FlaskConical className="h-3.5 w-3.5 text-[#B5BBC5]" />
            <span>Test trong Sandbox</span>
          </button>
        )}

        {extraActions}

        {primaryAction && (
          <button
            type="button"
            onClick={primaryAction.onClick}
            className="inline-flex h-9 items-center gap-1.5 rounded-lg bg-[#DCE6F2] px-4 text-xs font-semibold text-[#090a0d] transition hover:bg-[#EBF1F7] cursor-pointer shadow-xs active:scale-98 focus-visible:ring-2 focus-visible:ring-[#DCE6F2]/50"
          >
            {primaryAction.icon ?? <Plus className="h-3.5 w-3.5" />}
            <span>{primaryAction.label}</span>
          </button>
        )}
      </div>
    </div>
  );
}
