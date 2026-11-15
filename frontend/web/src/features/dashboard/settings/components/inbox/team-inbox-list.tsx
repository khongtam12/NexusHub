"use client";

import React, { useState } from "react";
import Image from "next/image";
import { TeamInboxDetail } from "@/services/conversation.service";
import { InboxHeroBanner } from "./inbox-hero-banner";
import { SearchOutlined, ClockCircleOutlined, PlusOutlined } from "@ant-design/icons";

interface TeamInboxListProps {
  inboxes: TeamInboxDetail[];
  totalItems: number;
  totalPages: number;
  currentPage: number;
  pageSize: number;
  searchQuery: string;
  onSearchChange: (query: string) => void;
  onPageChange: (page: number) => void;
  statusFilter?: "ACTIVE" | "ARCHIVED" | "ALL";
  onStatusFilterChange?: (status: "ACTIVE" | "ARCHIVED" | "ALL") => void;
  isLoading: boolean;
  onCreateNew: () => void;
  onEditInbox: (inbox: TeamInboxDetail) => void;
  onDeactivateInbox?: (inbox: TeamInboxDetail) => void;
  onReactivateInbox?: (inbox: TeamInboxDetail) => void;
}

export function TeamInboxList({
  inboxes,
  totalItems,
  totalPages,
  currentPage,
  searchQuery,
  onSearchChange,
  onPageChange,
  statusFilter = "ACTIVE",
  onStatusFilterChange,
  isLoading,
  onCreateNew,
  onEditInbox,
  onDeactivateInbox,
  onReactivateInbox,
}: TeamInboxListProps) {
  const [showBanner, setShowBanner] = useState(true);

  const getMethodBadge = (method: string) => {
    switch (method) {
      case "ROUND_ROBIN":
        return {
          label: "Round robin",
          className: "bg-amber-500/10 text-amber-300 border-amber-500/20",
        };
      case "BALANCED":
        return {
          label: "Balanced",
          className: "bg-purple-500/10 text-purple-300 border-purple-500/20",
        };
      case "SKILL_BASED":
        return {
          label: "Skill based",
          className: "bg-blue-500/10 text-blue-300 border-blue-500/20",
        };
      case "MANUAL":
      default:
        return {
          label: "Manual",
          className: "bg-indigo-500/10 text-indigo-300 border-indigo-500/20",
        };
    }
  };

  return (
    <div className="space-y-6">
      {/* Hero Banner */}
      {showBanner && (
        <InboxHeroBanner
          onClose={() => setShowBanner(false)}
          onCreateNew={onCreateNew}
          onOpenPlanModal={() => {}}
        />
      )}

      {/* Backend Filter and Search Bar */}
      <div className="flex flex-col md:flex-row items-stretch md:items-center justify-between gap-3 bg-[#12131a] p-3 rounded-2xl border border-[#1f212e]/80 shadow-sm">
        <div className="flex flex-col sm:flex-row items-stretch sm:items-center gap-2.5 flex-1 max-w-xl">
          <div className="relative flex-1">
            <SearchOutlined className="absolute left-3.5 top-1/2 -translate-y-1/2 text-slate-400 text-sm" />
            <input
              type="text"
              placeholder="Search team inboxes by name or description..."
              value={searchQuery}
              onChange={(e) => onSearchChange(e.target.value)}
              className="w-full bg-[#0d0e12] border border-white/10 rounded-xl pl-9 pr-3.5 py-2 text-xs text-white placeholder-slate-400 outline-none focus:border-indigo-500/60 transition"
            />
          </div>

          {/* Status Filter Tabs */}
          {onStatusFilterChange && (
            <div className="flex items-center gap-1 bg-[#0d0e12] p-1 rounded-xl border border-white/5 shrink-0">
              <button
                type="button"
                onClick={() => onStatusFilterChange("ACTIVE")}
                className={`px-3 py-1 text-xs font-semibold rounded-lg transition ${
                  statusFilter === "ACTIVE"
                    ? "bg-indigo-600 text-white shadow-sm"
                    : "text-slate-400 hover:text-slate-200 hover:bg-white/5"
                }`}
              >
                Active
              </button>
              <button
                type="button"
                onClick={() => onStatusFilterChange("ARCHIVED")}
                className={`px-3 py-1 text-xs font-semibold rounded-lg transition border ${
                  statusFilter === "ARCHIVED"
                    ? "bg-amber-500/20 text-amber-300 border-amber-500/30 shadow-sm"
                    : "border-transparent text-slate-400 hover:text-slate-200 hover:bg-white/5"
                }`}
              >
                Inactive
              </button>
              <button
                type="button"
                onClick={() => onStatusFilterChange("ALL")}
                className={`px-3 py-1 text-xs font-semibold rounded-lg transition ${
                  statusFilter === "ALL"
                    ? "bg-white/10 text-white shadow-sm"
                    : "text-slate-400 hover:text-slate-200 hover:bg-white/5"
                }`}
              >
                All
              </button>
            </div>
          )}
        </div>

        <div className="flex items-center justify-between md:justify-end gap-3 text-xs text-slate-400">
          <span>
            Total: <strong className="text-white font-medium">{totalItems}</strong> team {totalItems === 1 ? "inbox" : "inboxes"}
          </span>
        </div>
      </div>

      {/* Loading State */}
      {isLoading ? (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          {[1, 2, 3, 4].map((idx) => (
            <div
              key={idx}
              className="rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 space-y-4 animate-pulse"
            >
              <div className="flex items-center justify-between">
                <div className="h-5 w-40 bg-white/10 rounded" />
                <div className="h-5 w-20 bg-white/10 rounded-full" />
              </div>
              <div className="h-16 bg-white/5 rounded-xl" />
            </div>
          ))}
        </div>
      ) : inboxes.length === 0 ? (
        /* Empty State */
        <div className="flex flex-col items-center justify-center p-12 text-center rounded-2xl border border-dashed border-white/10 bg-[#12131a] space-y-4">
          <div className="space-y-1 max-w-sm">
            <h3 className="text-sm font-semibold text-white">
              {searchQuery
                ? "No matching team inboxes"
                : statusFilter === "ARCHIVED"
                ? "No inactive team inboxes"
                : "No team inboxes created yet"}
            </h3>
            <p className="text-xs text-slate-400">
              {searchQuery
                ? "No inbox matched your search criteria. Try a different query or clear the filter."
                : statusFilter === "ARCHIVED"
                ? "When you deactivate a team inbox, it will appear here so you can review or reactivate it anytime."
                : "Create team inboxes to route incoming conversations from specific channels to targeted agents."}
            </p>
          </div>
          {!searchQuery && statusFilter !== "ARCHIVED" && (
            <button
              type="button"
              onClick={onCreateNew}
              className="flex items-center gap-1.5 rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white hover:bg-indigo-500 transition shadow-md shadow-indigo-600/20"
            >
              <PlusOutlined className="text-xs" />
              Create first team inbox
            </button>
          )}
        </div>
      ) : (
        /* Inboxes Cards Grid */
        <div className="space-y-4">
          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            {inboxes.map((inbox) => {
              const methodInfo = getMethodBadge(inbox.assignmentMethod);
              const members = inbox.members || [];
              const memberCount = members.length;
              const isArchived = Boolean(inbox.isArchived ?? inbox.archived);
              const isDefault = Boolean(inbox.isDefault ?? inbox.default);

              // Phân loại Manager và Agent
              const managers = members.filter(
                (m) => m.roleInInbox === "MANAGER" || m.roleInInbox === "ADMIN"
              );
              const regularAgents = members.filter(
                (m) => m.roleInInbox !== "MANAGER" && m.roleInInbox !== "ADMIN"
              );

              return (
                <div
                  key={inbox.id}
                  className={`flex flex-col justify-between rounded-2xl border p-6 transition-all duration-150 ${
                    isArchived
                      ? "border-dashed border-amber-500/25 bg-[#12131a]/85 opacity-90 hover:border-amber-500/40"
                      : "border-[#1f212e]/80 bg-[#12131a] hover:border-white/15 hover:bg-[#141620]"
                  }`}
                >
                  <div className="space-y-4">
                    {/* Card Header: Tên phòng ban + Default Badge + Inactive Badge + Method */}
                    <div className="flex items-start justify-between gap-3">
                      <div>
                        <div className="flex items-center gap-2">
                          <h3 className="text-sm font-semibold text-white tracking-tight">
                            {inbox.name}
                          </h3>
                          {isDefault && (
                            <span className="inline-flex items-center rounded-md px-1.5 py-0.5 text-[10px] font-medium bg-emerald-500/15 text-emerald-300 border border-emerald-500/25">
                              Default
                            </span>
                          )}
                          {isArchived && (
                            <span className="inline-flex items-center rounded-md px-1.5 py-0.5 text-[10px] font-medium bg-amber-500/15 text-amber-300 border border-amber-500/25">
                              Inactive
                            </span>
                          )}
                        </div>
                        {inbox.description && (
                          <p
                            className="text-xs text-slate-400 line-clamp-2 mt-0.5 leading-relaxed break-words"
                            title={inbox.description}
                          >
                            {inbox.description}
                          </p>
                        )}
                      </div>

                      {/* Method Tag tinh gọn */}
                      <span
                        className={`inline-flex items-center rounded-full px-2.5 py-0.5 text-[11px] font-medium border ${methodInfo.className}`}
                      >
                        {methodInfo.label}
                      </span>
                    </div>

                    {/* Content Section: Manager & Teammates */}
                    <div className="rounded-xl bg-[#0d0e12] p-3.5 border border-white/5 space-y-2.5">
                      {/* Dòng Manager */}
                      <div className="flex items-center justify-between text-xs border-b border-white/5 pb-2">
                        <span className="text-slate-400">Inbox Manager</span>
                        {managers.length > 0 ? (
                          <span className="text-[11px] text-slate-200 font-medium">
                            {managers.map((mgr) => mgr.name || mgr.email || "Manager").join(", ")}
                          </span>
                        ) : (
                          <span className="text-[11px] text-slate-500 italic">Unassigned</span>
                        )}
                      </div>

                      {/* Dòng All Teammates */}
                      <div className="flex items-center justify-between text-xs text-slate-400 pt-0.5">
                        <span>All Teammates</span>
                        <div className="flex items-center gap-1.5">
                          <span className="font-medium text-slate-300">
                            {memberCount} {memberCount === 1 ? "teammate" : "teammates"}
                          </span>
                          {inbox.assignmentMethod?.toUpperCase() === "BALANCED" && memberCount > 0 && (
                            <span className="text-[10px] text-slate-500">
                              ({members.filter((m) => m.isPrimary).length} pri / {members.filter((m) => !m.isPrimary).length} sec)
                            </span>
                          )}
                        </div>
                      </div>

                      {/* Avatars */}
                      {memberCount > 0 ? (
                        <div className="flex items-center gap-1.5 overflow-hidden pt-1">
                          {[...managers, ...regularAgents].slice(0, 6).map((m, mIdx) => {
                            const isMgr = m.roleInInbox === "MANAGER" || m.roleInInbox === "ADMIN";
                            const isPri = m.isPrimary;
                            return (
                              <div
                                key={m.memberId || mIdx}
                                className={`relative flex h-6 w-6 items-center justify-center rounded-full text-[10px] font-medium text-white overflow-hidden ${
                                  isMgr
                                    ? "bg-amber-600 border border-amber-400/80 ring-1 ring-amber-500/30"
                                    : isPri
                                    ? "bg-slate-700 border border-indigo-400/60"
                                    : "bg-slate-700 border border-purple-400/60"
                                }`}
                                title={`${m.name || m.email || m.memberId} (${isMgr ? "Manager" : "Agent"}${inbox.assignmentMethod?.toUpperCase() === "BALANCED" ? (isPri ? " - Primary" : " - Secondary") : ""})`}
                              >
                                {m.avatarUrl ? (
                                  <Image
                                    src={m.avatarUrl}
                                    alt=""
                                    width={24}
                                    height={24}
                                    unoptimized
                                    className="h-full w-full object-cover"
                                  />
                                ) : (
                                  (m.name || m.email || "A").charAt(0).toUpperCase()
                                )}
                              </div>
                            );
                          })}
                          {memberCount > 6 && (
                            <span className="text-[11px] text-slate-500 pl-1">
                              +{memberCount - 6}
                            </span>
                          )}
                        </div>
                      ) : (
                        <div className="text-[11px] text-slate-500 italic">No teammates assigned yet</div>
                      )}
                    </div>

                    {/* Office hours info (nếu có) */}
                    {inbox.officeHoursEnabled && (
                      <div className="flex items-center gap-1.5 text-[11px] text-emerald-400">
                        <ClockCircleOutlined className="text-xs" />
                        <span>
                          Office hours: {inbox.startTime || "08:00"} - {inbox.endTime || "17:00"} ({inbox.timezone || "Asia/Ho_Chi_Minh"})
                        </span>
                      </div>
                    )}
                  </div>

                  {/* Footer status & Actions */}
                  <div className="mt-5 pt-3.5 border-t border-white/5 flex items-center justify-between text-[11px] text-slate-400">
                    {inbox.assignmentMethod?.toUpperCase() !== "MANUAL" ? (
                      <span>
                        Limit: {inbox.maxAssignmentLimit > 0 ? `${inbox.maxAssignmentLimit} conv/agent` : "Unlimited"}
                      </span>
                    ) : (
                      <span className="text-slate-500">Manual assignment</span>
                    )}
                    <div className="flex items-center gap-2">
                      {isArchived ? (
                        <>
                          <span className="flex items-center gap-1.5 text-amber-400 font-medium text-xs px-2.5 py-0.5 rounded-lg bg-amber-500/10 border border-amber-500/20">
                            <span className="h-1.5 w-1.5 rounded-full bg-amber-400" />
                            Inactive
                          </span>
                          <button
                            type="button"
                            onClick={() => onReactivateInbox?.(inbox)}
                            className="rounded-xl px-3 py-1.5 text-xs font-semibold text-emerald-300 hover:text-emerald-200 bg-emerald-500/10 hover:bg-emerald-500/20 border border-emerald-500/20 transition cursor-pointer"
                          >
                            Reactivate
                          </button>
                        </>
                      ) : (
                        <>
                          {isDefault ? (
                            <span
                              className="flex items-center gap-1.5 text-emerald-400 font-medium text-xs px-2.5 py-0.5 rounded-lg bg-emerald-500/10 border border-emerald-500/20 cursor-default"
                              title="Default inbox is always active to ensure incoming messages are captured"
                            >
                              <span className="h-1.5 w-1.5 rounded-full bg-emerald-400 animate-pulse" />
                              Active
                            </span>
                          ) : (
                            <button
                              type="button"
                              onClick={() => onDeactivateInbox?.(inbox)}
                              className="rounded-xl flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold text-emerald-400 bg-emerald-500/10 hover:bg-rose-500/15 hover:text-rose-300 border border-emerald-500/20 hover:border-rose-500/30 transition group cursor-pointer"
                              title="Click to deactivate inbox"
                            >
                              <span className="h-1.5 w-1.5 rounded-full bg-emerald-400 group-hover:bg-rose-400 transition" />
                              <span className="group-hover:hidden">Active</span>
                              <span className="hidden group-hover:inline">Deactivate</span>
                            </button>
                          )}
                        </>
                      )}

                      <button
                        type="button"
                        onClick={() => onEditInbox(inbox)}
                        className="rounded-xl px-3 py-1.5 text-xs font-semibold text-slate-200 hover:text-white bg-white/5 hover:bg-white/10 border border-white/10 transition cursor-pointer"
                      >
                        Edit
                      </button>
                    </div>
                  </div>
                </div>
              );
            })}
          </div>

          {/* Pagination Controls */}
          {totalPages > 1 && (
            <div className="flex items-center justify-between pt-4 border-t border-white/5 text-xs text-slate-400">
              <div>
                Page <strong className="text-white">{currentPage + 1}</strong> of{" "}
                <strong className="text-white">{totalPages}</strong>
              </div>

              <div className="flex items-center gap-1.5">
                <button
                  type="button"
                  onClick={() => onPageChange(Math.max(0, currentPage - 1))}
                  disabled={currentPage === 0}
                  className="rounded-xl border border-white/10 bg-[#12131a] px-3.5 py-1.5 text-xs font-medium text-slate-300 hover:border-white/20 hover:text-white disabled:opacity-40 disabled:cursor-not-allowed transition"
                >
                  Previous
                </button>

                {Array.from({ length: totalPages }, (_, i) => i).map((pageIdx) => {
                  if (
                    pageIdx === 0 ||
                    pageIdx === totalPages - 1 ||
                    Math.abs(pageIdx - currentPage) <= 1
                  ) {
                    return (
                      <button
                        key={pageIdx}
                        type="button"
                        onClick={() => onPageChange(pageIdx)}
                        className={`min-w-[32px] h-8 rounded-xl text-xs font-semibold transition ${
                          currentPage === pageIdx
                            ? "bg-indigo-600 text-white shadow-sm"
                            : "border border-white/10 bg-[#12131a] text-slate-300 hover:border-white/20 hover:text-white"
                        }`}
                      >
                        {pageIdx + 1}
                      </button>
                    );
                  }
                  if (pageIdx === 1 || pageIdx === totalPages - 2) {
                    return (
                      <span key={pageIdx} className="px-1 text-slate-500">
                        ...
                      </span>
                    );
                  }
                  return null;
                })}

                <button
                  type="button"
                  onClick={() => onPageChange(Math.min(totalPages - 1, currentPage + 1))}
                  disabled={currentPage >= totalPages - 1}
                  className="rounded-xl border border-white/10 bg-[#12131a] px-3.5 py-1.5 text-xs font-medium text-slate-300 hover:border-white/20 hover:text-white disabled:opacity-40 disabled:cursor-not-allowed transition"
                >
                  Next
                </button>
              </div>
            </div>
          )}
        </div>
      )}
    </div>
  );
}
