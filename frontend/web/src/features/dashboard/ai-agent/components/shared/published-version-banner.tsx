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
    <div className="flex flex-col sm:flex-row items-start sm:items-center justify-between gap-3 rounded-xl border border-emerald-500/20 bg-emerald-500/[0.05] px-4 py-3.5 text-xs text-[#D1D7E0]">
      <div className="flex items-center gap-2.5">
        <CheckCircle2 className="h-4 w-4 text-emerald-400 shrink-0" />
        <div>
          <span className="font-medium text-emerald-300">
            {typeLabel} v{version} is currently live for customers.
          </span>{" "}
          <span className="text-[#8B93A1]">
            Start a draft copy if you want to make edits without changing live replies.
          </span>
        </div>
      </div>
      <button
        type="button"
        onClick={onCreateDraftFromCurrent}
        className="inline-flex items-center gap-1.5 shrink-0 rounded-lg border border-emerald-500/30 bg-emerald-500/15 px-3.5 py-1.5 text-xs font-medium text-emerald-200 transition-colors duration-150 ease-out hover:bg-emerald-500/25 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-400"
      >
        <Plus className="h-3.5 w-3.5" />
        <span>Edit as new draft</span>
      </button>
    </div>
  );
}
