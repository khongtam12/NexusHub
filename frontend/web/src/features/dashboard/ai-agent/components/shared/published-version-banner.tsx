"use client";

import React from "react";
import { CheckCircle2, Plus } from "lucide-react";

interface PublishedVersionBannerProps {
  version: number;
  typeLabel?: string;
  onCreateDraftFromCurrent: () => void;
}

export function PublishedVersionBanner({
  version,
  typeLabel = "Version",
  onCreateDraftFromCurrent,
}: PublishedVersionBannerProps) {
  return (
    <div className="flex flex-col sm:flex-row items-start sm:items-center justify-between gap-3 rounded-xl border border-emerald-500/25 bg-emerald-500/[0.07] p-4 text-xs text-emerald-300">
      <div className="flex items-center gap-2.5">
        <CheckCircle2 className="h-4.5 w-4.5 text-emerald-400 shrink-0" />
        <div>
          <span className="font-semibold text-emerald-200">
            {typeLabel} v{version} is currently active (Live - Read only).
          </span>{" "}
          <span className="text-emerald-300/80">
            To edit or add new configurations, create a new draft inherited from this version.
          </span>
        </div>
      </div>
      <button
        type="button"
        onClick={onCreateDraftFromCurrent}
        className="inline-flex items-center gap-1.5 shrink-0 rounded-lg bg-emerald-600 px-3.5 py-1.5 text-xs font-semibold text-white transition-colors duration-150 ease-out hover:bg-emerald-500 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-400 focus-visible:ring-offset-2 focus-visible:ring-offset-[#0B0D12]"
      >
        <Plus className="h-3.5 w-3.5" />
        <span>Create Draft from v{version}</span>
      </button>
    </div>
  );
}
