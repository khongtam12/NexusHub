"use client";

import React, { RefObject } from "react";
import { Search, Check, UserX } from "lucide-react";
import { Teammate } from "@/services/membership.service";
import { TeamInboxMemberItem } from "@/services/conversation.service";

export interface EnrichedInboxMember extends TeamInboxMemberItem {
  name?: string;
  email?: string;
  avatarUrl?: string;
}

interface AssigneePopoverProps {
  menuRef: RefObject<HTMLDivElement | null>;
  searchQuery: string;
  onSearchChange: (query: string) => void;
  currentUserId?: string;
  currentUserName: string;
  currentUserAvatar?: string;
  currentAssignedId?: string;
  currentInboxName: string;
  currentInboxTeammates: EnrichedInboxMember[];
  otherWorkspaceTeammates: Teammate[];
  isManagerOrAdmin: boolean;
  isSuperAdmin: boolean;
  userRole?: string;
  isSearchingTeammates: boolean;
  debouncedSearchQuery: string;
  onSelectAgent: (agentId: string | null) => void;
}

export function AssigneePopover({
  menuRef,
  searchQuery,
  onSearchChange,
  currentUserId,
  currentUserName,
  currentUserAvatar,
  currentAssignedId,
  currentInboxName,
  currentInboxTeammates,
  otherWorkspaceTeammates,
  isManagerOrAdmin,
  isSuperAdmin,
  userRole,
  isSearchingTeammates,
  debouncedSearchQuery,
  onSelectAgent,
}: AssigneePopoverProps) {
  return (
    <div
      ref={menuRef}
      className="absolute top-10 left-3.5 right-3.5 z-50 bg-[#161822] border border-white/10 rounded-xl shadow-2xl overflow-hidden text-xs animate-in fade-in slide-in-from-top-2 duration-150"
    >
      {/* Search Box */}
      <div className="p-2 border-b border-white/[0.08] relative flex items-center">
        <Search className="w-3.5 h-3.5 text-slate-500 absolute left-4 pointer-events-none" />
        <input
          type="text"
          placeholder="Search teammate by name or email..."
          aria-label="Tìm kiếm đồng nghiệp theo tên hoặc email"
          value={searchQuery}
          onChange={(e) => onSearchChange(e.target.value)}
          className="w-full bg-[#101117] text-slate-100 placeholder-slate-500 rounded-lg pl-8 pr-2.5 py-1.5 text-xs outline-none border border-white/10 focus:border-sky-500 transition"
          autoFocus
        />
      </div>

      <div className="max-h-60 sm:max-h-56 overflow-y-auto divide-y divide-white/[0.04]">
        {/* Option: Assign to You */}
        {currentUserId && (
          <button
            onClick={() => onSelectAgent(currentUserId)}
            className="w-full px-3 py-2 text-left hover:bg-white/[0.06] active:bg-white/10 flex items-center justify-between transition group"
          >
            <div className="flex items-center gap-2.5 min-w-0">
              {currentUserAvatar ? (
                <img
                  src={currentUserAvatar}
                  alt={currentUserName}
                  className="w-5.5 h-5.5 rounded-full object-cover border border-sky-500/50 shrink-0"
                />
              ) : (
                <span className="w-5.5 h-5.5 rounded-full bg-sky-600/90 text-white font-semibold text-[10px] flex items-center justify-center border border-sky-500/50 shrink-0">
                  {currentUserName?.charAt(0).toUpperCase() || "Y"}
                </span>
              )}
              <span className="text-slate-200 group-hover:text-white font-medium truncate">
                {currentUserName} <span className="text-[10px] text-sky-400 font-normal ml-0.5">(You)</span>
              </span>
            </div>
            {currentAssignedId === currentUserId && (
              <Check className="w-3.5 h-3.5 text-sky-400 shrink-0" />
            )}
          </button>
        )}

        {/* Option: Unassigned */}
        <button
          onClick={() => onSelectAgent(null)}
          className="w-full px-3 py-2 text-left hover:bg-white/[0.06] active:bg-white/10 flex items-center justify-between transition group"
        >
          <div className="flex items-center gap-2.5 min-w-0">
            <span className="w-5.5 h-5.5 rounded-full bg-slate-800 text-slate-400 font-semibold text-[10px] flex items-center justify-center border border-white/10 shrink-0">
              <UserX className="w-3 h-3" />
            </span>
            <span className="text-slate-300 group-hover:text-white font-medium">
              Unassigned
            </span>
          </div>
          {!currentAssignedId && (
            <Check className="w-3.5 h-3.5 text-slate-400 shrink-0" />
          )}
        </button>

        {/* Teammates List */}
        {isManagerOrAdmin ? (
          <div className="divide-y divide-white/[0.04]">
            {/* NHÓM 1: Thành viên thuộc Inbox hiện tại */}
            {currentInboxTeammates.length > 0 && (
              <div>
                <div className="px-3 py-1 text-[10px] font-semibold uppercase tracking-wider text-slate-400 bg-white/[0.03] flex items-center justify-between sticky top-0 z-10 backdrop-blur-md border-y border-white/[0.04]">
                  <span>📌 {currentInboxName}</span>
                  <span className="text-[9px] px-1.5 py-0.2 bg-sky-500/10 text-sky-400 rounded">Team</span>
                </div>
                {currentInboxTeammates.map((t) => {
                  const isAssigned = currentAssignedId === (t.memberId || t.userId || t.id);
                  return (
                    <button
                      key={t.memberId || t.id || t.userId}
                      onClick={() => onSelectAgent(t.memberId || t.userId || t.id || null)}
                      className="w-full px-3 py-2 text-left hover:bg-white/[0.06] active:bg-white/10 flex items-center justify-between transition group"
                    >
                      <div className="flex items-center gap-2.5 min-w-0">
                        {t.avatarUrl ? (
                          <img
                            src={t.avatarUrl}
                            alt={t.name || t.email}
                            className="w-5.5 h-5.5 rounded-full object-cover border border-white/10 shrink-0"
                          />
                        ) : (
                          <span className="w-5.5 h-5.5 rounded-full bg-slate-700 text-slate-200 font-semibold text-[10px] flex items-center justify-center border border-white/10 shrink-0">
                            {(t.name || t.email)?.charAt(0).toUpperCase()}
                          </span>
                        )}
                        <div className="flex flex-col text-left min-w-0">
                          <span className="text-slate-200 group-hover:text-white font-medium truncate">
                            {t.name || t.email}
                          </span>
                          {t.name && t.email && (
                            <span className="text-[10px] text-slate-400 truncate">
                              {t.email}
                            </span>
                          )}
                        </div>
                      </div>
                      {isAssigned ? (
                        <Check className="w-3.5 h-3.5 text-sky-400 shrink-0 ml-2" />
                      ) : (
                        <span className="text-[9px] px-1.5 py-0.5 bg-emerald-500/10 text-emerald-400 border border-emerald-500/20 rounded shrink-0 ml-2">
                          In Team
                        </span>
                      )}
                    </button>
                  );
                })}
              </div>
            )}

            {/* NHÓM 2: Nhân viên thuộc phòng ban khác (CHỈ hiển thị cho Owner/Admin khi có tìm kiếm) */}
            {(isSuperAdmin || userRole === "OWNER" || userRole === "ADMIN") && (
              <div>
                {isSearchingTeammates ? (
                  <div className="p-3 space-y-2">
                    <div className="h-4 bg-white/5 rounded animate-pulse w-3/4"></div>
                    <div className="h-4 bg-white/5 rounded animate-pulse w-1/2"></div>
                  </div>
                ) : otherWorkspaceTeammates.length > 0 ? (
                  <div>
                    <div className="px-3 py-1 text-[10px] font-semibold uppercase tracking-wider text-slate-400 bg-white/[0.03] sticky top-0 z-10 backdrop-blur-md border-y border-white/[0.04]">
                      🏢 Other Teammates
                    </div>
                    {otherWorkspaceTeammates.map((t) => {
                      const isAssigned = currentAssignedId === (t.agentId || t.userId || t.id);
                      return (
                        <button
                          key={t.id}
                          onClick={() => onSelectAgent(t.agentId || t.userId || t.id)}
                          className="w-full px-3 py-2 text-left hover:bg-white/[0.06] active:bg-white/10 flex items-center justify-between transition group"
                        >
                          <div className="flex items-center gap-2.5 min-w-0">
                            {t.avatarUrl ? (
                              <img
                                src={t.avatarUrl}
                                alt={t.name || t.email}
                                className="w-5.5 h-5.5 rounded-full object-cover border border-white/10 shrink-0"
                              />
                            ) : (
                              <span className="w-5.5 h-5.5 rounded-full bg-slate-800 text-slate-400 font-semibold text-[10px] flex items-center justify-center border border-white/10 shrink-0">
                                {(t.name || t.email)?.charAt(0).toUpperCase()}
                              </span>
                            )}
                            <div className="flex flex-col text-left min-w-0">
                              <span className="text-slate-300 group-hover:text-white font-medium truncate">
                                {t.name || t.email}
                              </span>
                              {t.name && t.email && (
                                <span className="text-[10px] text-slate-400 truncate">
                                  {t.email}
                                </span>
                              )}
                            </div>
                          </div>
                          {isAssigned ? (
                            <Check className="w-3.5 h-3.5 text-sky-400 shrink-0 ml-2" />
                          ) : (
                            <span className="text-[9px] px-1.5 py-0.5 bg-white/5 text-slate-400 border border-white/10 rounded shrink-0 ml-2">
                              {t.role || "Member"}
                            </span>
                          )}
                        </button>
                      );
                    })}
                  </div>
                ) : debouncedSearchQuery.trim().length > 0 && currentInboxTeammates.length === 0 ? (
                  <div className="px-3 py-4 text-[11px] text-slate-400 text-center italic">
                    No teammates found matching "{debouncedSearchQuery}"
                  </div>
                ) : null}
              </div>
            )}
          </div>
        ) : (
          <div className="px-3 py-2 text-[10px] text-slate-400 italic text-center">
            Only Inbox Managers can reassign to other teammates
          </div>
        )}
      </div>
    </div>
  );
}
