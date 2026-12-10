"use client";

import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
import React, { useMemo, useState } from "react";
import { Clock3, RotateCcw, Search } from "lucide-react";
import type { VersionOption } from "@/services/fin-ai-test-lab.service";

export interface VersionSidebarItem extends VersionOption {
  created_at?: string;
}

interface VersionHistorySidebarProps<T extends VersionSidebarItem> {
  title: string;
  versions: T[];
  selectedId: string | null;
  loading: boolean;
  rollingBackId?: string | null;
  onSelect: (version: T) => void;
  onRollback?: (version: T) => void;
  renderSubtitle?: (version: T) => React.ReactNode;
  renderExtraMeta?: (version: T) => React.ReactNode;
}

export function VersionHistorySidebar<T extends VersionSidebarItem>({
  title,
  versions,
  selectedId,
  loading,
  rollingBackId,
  onSelect,
  onRollback,
  renderSubtitle,
  renderExtraMeta,
}: VersionHistorySidebarProps<T>) {
  const timezone = useWorkspaceTimezone();
  const [search, setSearch] = useState("");
  const [filter, setFilter] = useState<"ALL" | "PUBLISHED" | "DRAFT">("ALL");

  const filteredVersions = useMemo(() => {
    return versions.filter((ver) => {
      if (filter !== "ALL" && ver.status !== filter) return false;
      if (search.trim()) {
        const q = search.toLowerCase();
        const vMatch = `v${ver.version}`.includes(q);
        const noteMatch = (ver.note ?? "").toLowerCase().includes(q);
        if (!vMatch && !noteMatch) return false;
      }
      return true;
    });
  }, [versions, filter, search]);

  return (
    <aside className="rounded-xl border border-white/[0.07] bg-[#12151C] p-4 flex flex-col h-fit">
      {/* Header */}
      <div className="flex items-center justify-between border-b border-white/[0.06] pb-3">
        <div className="flex items-center gap-2">
          <Clock3 className="h-4 w-4 text-[#8B93A1]" />
          <h2 className="text-sm font-medium text-[#F5F6F8] tracking-tight">{title}</h2>
        </div>
        <span className="rounded-full border border-white/[0.08] bg-[#0B0D12] px-2.5 py-0.5 text-[11px] font-medium text-[#8B93A1]">
          {versions.length} saved
        </span>
      </div>

      {/* Version Search */}
      <div className="mt-3.5 relative">
        <Search className="absolute left-3 top-2.5 h-3.5 w-3.5 text-[#8B93A1]" />
        <input
          type="text"
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          placeholder="Search version or note..."
          className="w-full rounded-lg border border-white/[0.08] bg-[#0B0D12] pl-8.5 pr-3 py-1.5 text-xs text-[#F5F6F8] placeholder:text-[#8B93A1] outline-none focus:border-white/[0.18] focus-visible:ring-2 focus-visible:ring-[#DCE6F2] transition-colors duration-150 ease-out"
        />
      </div>

      {/* Version Filter Tabs */}
      <div className="mt-2.5 flex rounded-lg border border-white/[0.07] bg-[#0B0D12] p-0.5 text-xs">
        {(["ALL", "PUBLISHED", "DRAFT"] as const).map((vf) => (
          <button
            key={vf}
            type="button"
            onClick={() => setFilter(vf)}
            className={`flex-1 rounded-md py-1 text-center font-medium whitespace-nowrap shrink-0 transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] ${
              filter === vf
                ? "bg-[#191E28] text-[#F5F6F8] border border-white/[0.1]"
                : "text-[#8B93A1] hover:text-[#F5F6F8] hover:bg-[#191E28]/40 border border-transparent"
            }`}
          >
            {vf === "ALL" ? "All" : vf === "PUBLISHED" ? "Live" : "Draft"}
          </button>
        ))}
      </div>

      {/* Versions List */}
      <div className="mt-3.5 space-y-2 max-h-150 overflow-y-auto no-scrollbar">
        {loading ? (
          <p className="py-8 text-center text-xs text-[#8B93A1]">Loading history…</p>
        ) : filteredVersions.length === 0 ? (
          <p className="py-8 text-center text-xs text-[#8B93A1]">No matching versions found.</p>
        ) : (
          filteredVersions.map((version) => {
            const isSelected = selectedId === version.id;
            const isLive = version.status === "PUBLISHED";
            const isDraft = version.status === "DRAFT";

            return (
              <div
                key={version.id}
                role="button"
                tabIndex={0}
                className={`rounded-xl border p-3.5 transition-colors duration-150 ease-out text-left cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] ${
                  isSelected
                    ? "border-white/[0.2] bg-[#161922]"
                    : "border-white/[0.06] bg-[#0B0D12]/70 hover:border-white/[0.12] hover:bg-[#161922]/60"
                }`}
                onClick={() => onSelect(version)}
                onKeyDown={(e) => {
                  if (e.key === "Enter" || e.key === " ") {
                    e.preventDefault();
                    onSelect(version);
                  }
                }}
              >
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-1.5">
                    <span className="text-xs font-semibold text-[#F5F6F8] tracking-tight">
                      v{version.version}
                    </span>
                    {isLive && (
                      <span className="rounded-full border border-emerald-500/20 bg-emerald-500/10 px-2 py-0.2 text-[10px] font-medium text-emerald-300">
                        Live
                      </span>
                    )}
                    {isDraft && (
                      <span className="rounded-full border border-amber-500/20 bg-amber-500/10 px-2 py-0.2 text-[10px] font-medium text-amber-200">
                        Draft
                      </span>
                    )}
                  </div>

                  <span className="text-[10px] text-[#8B93A1]">
                    {version.created_at
                      ? formatWorkspaceTimestamp(version.created_at, timezone, "en-US", {
                          month: "short",
                          day: "numeric",
                          year: "numeric",
                        })
                      : ""}
                  </span>
                </div>

                {renderSubtitle ? (
                  renderSubtitle(version)
                ) : (
                  <p className="mt-1.5 line-clamp-2 text-xs text-[#B5BBC5] leading-relaxed">
                    {version.note || "No change note"}
                  </p>
                )}

                <div className="mt-2.5 flex items-center justify-between border-t border-white/[0.06] pt-2 text-[11px] text-[#8B93A1]">
                  {renderExtraMeta ? renderExtraMeta(version) : <span>Details</span>}

                  {/* Restore as draft button */}
                  {!isDraft && onRollback && (
                    <button
                      type="button"
                      disabled={rollingBackId === version.id}
                      onClick={(e) => {
                        e.stopPropagation();
                        onRollback(version);
                      }}
                      className="inline-flex items-center gap-1 whitespace-nowrap shrink-0 text-[#B5BBC5] hover:text-[#F5F6F8] font-medium transition-colors duration-150 ease-out cursor-pointer disabled:opacity-50 disabled:cursor-not-allowed focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
                      title="Create a new editable draft based on this version"
                    >
                      <RotateCcw className="h-3 w-3" />
                      <span>{rollingBackId === version.id ? "Processing…" : "Restore draft"}</span>
                    </button>
                  )}
                </div>
              </div>
            );
          })
        )}
      </div>
    </aside>
  );
}
