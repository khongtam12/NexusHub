"use client";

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
    <aside className="rounded-2xl border border-[#1f212e] bg-[#12131a] p-5 shadow-xs flex flex-col h-fit">
      {/* Header */}
      <div className="flex items-center justify-between border-b border-[#1f212e] pb-3.5">
        <div className="flex items-center gap-2">
          <Clock3 className="h-4 w-4 text-[#B5BBC5]" />
          <h2 className="text-sm font-bold text-[#F5F6F8] tracking-tight">{title}</h2>
        </div>
        <span className="rounded-lg border border-[#1f212e] bg-[#0d0e12] px-2 py-0.5 text-[11px] font-medium text-[#8B93A1]">
          {versions.length} bản
        </span>
      </div>

      {/* Version Search */}
      <div className="mt-3.5 relative">
        <Search className="absolute left-3 top-2.5 h-3.5 w-3.5 text-[#8B93A1]" />
        <input
          type="text"
          value={search}
          onChange={(e) => setSearch(e.target.value)}
          placeholder="Tìm theo v1, note..."
          className="w-full rounded-xl border border-[#1f212e] bg-[#0d0e12] pl-8.5 pr-3 py-1.5 text-xs text-[#F5F6F8] placeholder:text-[#8B93A1] outline-none focus:border-[#DCE6F2] focus-visible:ring-2 focus-visible:ring-[#DCE6F2]/30 transition"
        />
      </div>

      {/* Version Filter Tabs */}
      <div className="mt-2.5 flex rounded-xl border border-[#1f212e] bg-[#0d0e12] p-0.5 text-xs">
        {(["ALL", "PUBLISHED", "DRAFT"] as const).map((vf) => (
          <button
            key={vf}
            type="button"
            onClick={() => setFilter(vf)}
            className={`flex-1 rounded-lg py-1 text-center font-medium transition cursor-pointer ${
              filter === vf
                ? "bg-[#181a24] text-[#F5F6F8] font-semibold shadow-xs"
                : "text-[#8B93A1] hover:text-[#F5F6F8]"
            }`}
          >
            {vf === "ALL" ? "Tất cả" : vf === "PUBLISHED" ? "Live" : "Draft"}
          </button>
        ))}
      </div>

      {/* Versions List */}
      <div className="mt-3.5 space-y-2 max-h-150 overflow-y-auto no-scrollbar">
        {loading ? (
          <p className="py-8 text-center text-xs text-[#8B93A1]">Đang tải lịch sử phiên bản…</p>
        ) : filteredVersions.length === 0 ? (
          <p className="py-8 text-center text-xs text-[#8B93A1]">Chưa có phiên bản phù hợp.</p>
        ) : (
          filteredVersions.map((version) => {
            const isSelected = selectedId === version.id;
            const isLive = version.status === "PUBLISHED";
            const isDraft = version.status === "DRAFT";

            return (
              <div
                key={version.id}
                className={`rounded-xl border p-3.5 transition text-left cursor-pointer ${
                  isSelected
                    ? "border-[#DCE6F2]/60 bg-[#181a24] shadow-xs"
                    : "border-[#1f212e] bg-[#0d0e12] hover:border-[#8B93A1]/50 hover:bg-[#181a24]/60"
                }`}
                onClick={() => onSelect(version)}
              >
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-1.5">
                    <span className="text-xs font-bold text-[#F5F6F8] tracking-tight">
                      v{version.version}
                    </span>
                    {isLive && (
                      <span className="rounded-md border border-emerald-500/30 bg-emerald-500/10 px-1.5 py-0.2 text-[9px] font-semibold text-emerald-400">
                        LIVE
                      </span>
                    )}
                    {isDraft && (
                      <span className="rounded-md border border-amber-500/30 bg-amber-500/10 px-1.5 py-0.2 text-[9px] font-semibold text-amber-400">
                        DRAFT
                      </span>
                    )}
                  </div>

                  <span className="text-[10px] text-[#8B93A1]">
                    {version.created_at
                      ? new Date(version.created_at).toLocaleDateString("vi-VN")
                      : ""}
                  </span>
                </div>

                {renderSubtitle ? (
                  renderSubtitle(version)
                ) : (
                  <p className="mt-1.5 line-clamp-2 text-xs text-[#B5BBC5] leading-relaxed">
                    {version.note || "Không có ghi chú"}
                  </p>
                )}

                <div className="mt-2.5 flex items-center justify-between border-t border-[#1f212e]/60 pt-2 text-[11px] text-[#8B93A1]">
                  {renderExtraMeta ? renderExtraMeta(version) : <span>Chi tiết</span>}

                  {/* Rollback button */}
                  {!isDraft && onRollback && (
                    <button
                      type="button"
                      disabled={rollingBackId === version.id}
                      onClick={(e) => {
                        e.stopPropagation();
                        onRollback(version);
                      }}
                      className="inline-flex items-center gap-1 text-[#DCE6F2] hover:text-white font-medium transition cursor-pointer"
                      title="Tạo bản nháp mới từ phiên bản này"
                    >
                      <RotateCcw className="h-3 w-3" />
                      <span>{rollingBackId === version.id ? "Đang xử lý…" : "Rollback"}</span>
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
