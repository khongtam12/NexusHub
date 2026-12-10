"use client";

import React, { RefObject } from "react";
import { Avatar } from "@/components/ui/avatar";
import { SwapOutlined, CloseOutlined } from "@ant-design/icons";

export interface TeammateItem {
  id: string;
  name: string;
  email: string;
  avatarUrl?: string;
  status?: "Active" | "Away" | "Invited" | string;
  role?: string;
  roundRobinPosition?: number | null;
  isPrimary?: boolean;
}

interface TeammateSearchSectionProps {
  title: string;
  description?: string;
  showAssignmentLabels?: boolean;
  showRotation?: boolean;
  placeholder: string;
  searchText: string;
  setSearchText: (val: string) => void;
  showDropdown: boolean;
  setShowDropdown: (show: boolean) => void;
  isSearching: boolean;
  searchResults: TeammateItem[];
  teammates: TeammateItem[];
  dropdownRef: RefObject<HTMLDivElement | null>;
  onSelectTeammate: (tm: TeammateItem) => void;
  onRemoveTeammate: (id: string) => void;
  onOpenInviteModal: () => void;
  showInfoIcon?: boolean;
  badgeType?: "PRIMARY" | "SECONDARY";
  onMoveToOther?: (tm: TeammateItem) => void;
}

export const TeammateSearchSection: React.FC<TeammateSearchSectionProps> = ({
  title,
  description,
  showAssignmentLabels = false,
  showRotation = false,
  placeholder,
  searchText,
  setSearchText,
  showDropdown,
  setShowDropdown,
  isSearching,
  searchResults,
  teammates,
  dropdownRef,
  onSelectTeammate,
  onRemoveTeammate,
  onOpenInviteModal,
  showInfoIcon = false,
  badgeType,
  onMoveToOther,
}) => {
  return (
    <div className="space-y-3 pt-1">
      <div className="flex items-center gap-2">
        <h3 className="text-xs font-semibold text-white">{title}</h3>
        {teammates.length > 0 && (
          <span className="text-[11px] text-slate-400 font-normal">
            ({teammates.length} {teammates.length === 1 ? "member" : "members"})
          </span>
        )}
        {showInfoIcon && (
          <span className="flex h-3.5 w-3.5 items-center justify-center rounded-full border border-slate-500 text-[9px] font-medium text-slate-400">
            i
          </span>
        )}
      </div>
      {description && <p className="max-w-xl text-xs leading-relaxed text-slate-400">{description}</p>}

      <div className="flex flex-col sm:flex-row items-stretch sm:items-center gap-3">
        <div className="relative flex-1 max-w-xs" ref={dropdownRef}>
          <svg className="absolute left-3 top-1/2 -translate-y-1/2 h-3.5 w-3.5 text-slate-400" fill="none" viewBox="0 0 24 24" stroke="currentColor">
            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M21 21l-6-6m2-5a7 7 0 11-14 0 7 7 0 0114 0z" />
          </svg>
          <input
            type="text"
            value={searchText}
            onFocus={() => setShowDropdown(true)}
            onChange={(e) => {
              setSearchText(e.target.value);
              setShowDropdown(true);
            }}
            placeholder={placeholder}
            className="w-full rounded-lg border border-white/10 bg-[#252834] pl-9 pr-3 py-1.5 text-xs text-white placeholder-slate-400 focus:border-indigo-500 focus:outline-none transition"
          />

          {/* Dynamic Floating Dropdown Menu */}
          {showDropdown && (
            <div className="absolute top-full left-0 z-50 mt-1.5 w-full rounded-xl border border-white/10 bg-[#202330] p-1.5 shadow-2xl max-h-60 overflow-y-auto custom-scrollbar">
              {isSearching ? (
                <div className="p-3 text-center text-xs text-slate-400 flex items-center justify-center gap-2">
                  <div className="h-3 w-3 animate-spin rounded-full border-2 border-indigo-500 border-t-transparent" />
                  Searching teammates...
                </div>
              ) : searchResults.length > 0 ? (
                searchResults.map((tm) => (
                  <button
                    key={tm.id}
                    type="button"
                    onClick={() => onSelectTeammate(tm)}
                    className="flex w-full items-center justify-between gap-3 rounded-lg px-3 py-2 text-left text-xs text-slate-200 hover:bg-white/10 transition"
                  >
                    <div className="flex items-center gap-2.5">
                      <Avatar src={tm.avatarUrl} name={tm.name} seed={tm.id} size={24} />
                      <div>
                        <div className="font-semibold text-white">{tm.name}</div>
                        <div className="text-[10px] text-slate-400">{tm.email}</div>
                      </div>
                    </div>

                    <span className="text-[10px] font-medium text-emerald-400">
                      {tm.status || "Active"}
                    </span>
                  </button>
                ))
              ) : (
                <div className="p-3 text-center text-xs text-slate-500">
                  {searchText ? `No teammates found matching "${searchText}"` : "No available teammates to add"}
                </div>
              )}
            </div>
          )}
        </div>

        <button
          type="button"
          onClick={onOpenInviteModal}
          className="flex items-center justify-center gap-1.5 rounded-full border border-white/15 bg-[#2a2d3a] px-3.5 py-1.5 text-xs font-medium text-white hover:bg-white/10 transition"
        >
          <span className="text-sm">+</span> Invite teammates
        </button>
      </div>

      {/* Selected Teammates List (Chips) */}
      {teammates.length > 0 && (
        <div className="pt-1 flex flex-wrap items-center gap-2">
          {teammates.map((tm) => {
            const isManager = tm.role === "MANAGER" || tm.role === "ADMIN";
            return (
              <div
                key={tm.id}
                className="group flex items-center gap-2 rounded-full border border-white/10 bg-[#252834] pl-1 pr-2.5 py-1 text-xs hover:border-white/20 transition-colors"
              >
                {showRotation && tm.roundRobinPosition != null && !isManager && (
                  <span className="grid h-5 min-w-5 place-items-center rounded-full bg-indigo-500/20 px-1 text-[10px] font-semibold tabular-nums text-indigo-200">
                    <span className="sr-only">Rotation position </span>
                    {tm.roundRobinPosition}
                  </span>
                )}
                <Avatar src={tm.avatarUrl} name={tm.name} seed={tm.id} size={22} />
                <span className="font-medium text-white">{tm.name}</span>

                {/* Manager Badge */}
                {isManager && (
                  <span className="rounded-full bg-amber-500/15 px-2 py-0.5 text-[9px] font-semibold text-amber-300 border border-amber-500/30">
                    Manager
                  </span>
                )}
                {isManager && showAssignmentLabels && (
                  <span className="text-[10px] font-medium text-slate-400">Not auto-assigned</span>
                )}

                {/* Primary / Secondary Tag */}
                {badgeType === "PRIMARY" ? (
                  <span className="rounded-full bg-indigo-500/15 px-2 py-0.5 text-[9px] font-semibold text-indigo-300 border border-indigo-500/30">
                    Primary
                  </span>
                ) : badgeType === "SECONDARY" ? (
                  <span className="rounded-full bg-purple-500/15 px-2 py-0.5 text-[9px] font-semibold text-purple-300 border border-purple-500/30">
                    Secondary
                  </span>
                ) : !showAssignmentLabels ? (
                  <span className="rounded-full bg-emerald-500/15 px-2 py-0.5 text-[9px] font-medium text-emerald-400 border border-emerald-500/30">
                    {tm.status || "Active"}
                  </span>
                ) : null}

                {/* Switch Primary <-> Secondary button */}
                {onMoveToOther && (
                  <button
                    type="button"
                    onClick={() => onMoveToOther(tm)}
                    className="p-0.5 text-slate-400 hover:text-white rounded hover:bg-white/10 transition"
                    title={
                      badgeType === "PRIMARY"
                        ? "Move to Secondary teammates"
                        : "Move to Primary teammates"
                    }
                  >
                    <SwapOutlined className="text-xs" />
                  </button>
                )}

                {/* Remove button */}
                <button
                  type="button"
                  onClick={() => onRemoveTeammate(tm.id)}
                  className="p-0.5 text-slate-400 hover:text-rose-400 transition"
                  title="Remove teammate"
                >
                  <CloseOutlined className="text-[10px]" />
                </button>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
};
