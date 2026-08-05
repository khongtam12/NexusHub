"use client";

import React, { RefObject } from "react";

export interface TeammateItem {
  id: string;
  name: string;
  email: string;
  avatarUrl?: string;
  avatarInitials: string;
  avatarColor: string;
  status: "Active" | "Away" | "Invited";
}

interface TeammateSearchSectionProps {
  title: string;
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
}

export const TeammateSearchSection: React.FC<TeammateSearchSectionProps> = ({
  title,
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
}) => {
  return (
    <div className="space-y-3 pt-1">
      <div className="flex items-center gap-1.5">
        <h3 className="text-xs font-bold text-white">{title}</h3>
        {showInfoIcon && (
          <span className="flex h-3.5 w-3.5 items-center justify-center rounded-full border border-slate-400 text-[9px] font-bold text-slate-400">
            i
          </span>
        )}
      </div>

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
            className="w-full rounded-lg border border-white/10 bg-[#252834] pl-9 pr-3 py-1.5 text-xs text-white placeholder-slate-400 focus:border-orange-500 focus:outline-none transition"
          />

          {/* Dynamic Floating Dropdown Menu */}
          {showDropdown && (
            <div className="absolute top-full left-0 z-50 mt-1.5 w-full rounded-xl border border-white/10 bg-[#202330] p-1.5 shadow-2xl max-h-60 overflow-y-auto custom-scrollbar">
              {isSearching ? (
                <div className="p-3 text-center text-xs text-slate-400 flex items-center justify-center gap-2">
                  <div className="h-3 w-3 animate-spin rounded-full border-2 border-orange-500 border-t-transparent" />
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
                      <div className="flex h-6 w-6 items-center justify-center rounded-full text-[10px] font-bold text-white overflow-hidden bg-slate-700">
                        {tm.avatarUrl ? (
                          <img src={tm.avatarUrl} alt={tm.name} className="h-full w-full object-cover" />
                        ) : (
                          <div className="flex h-full w-full items-center justify-center" style={{ backgroundColor: tm.avatarColor }}>
                            {tm.avatarInitials}
                          </div>
                        )}
                      </div>
                      <div>
                        <div className="font-bold text-white">{tm.name}</div>
                        <div className="text-[10px] text-slate-400">{tm.email}</div>
                      </div>
                    </div>

                    <span className="text-[10px] font-semibold text-emerald-400">
                      {tm.status}
                    </span>
                  </button>
                ))
              ) : (
                <div className="p-3 text-center text-xs text-slate-500">
                  {searchText ? `No teammates found matching "${searchText}"` : "Type to search teammates..."}
                </div>
              )}
            </div>
          )}
        </div>

        <button
          type="button"
          onClick={onOpenInviteModal}
          className="flex items-center justify-center gap-1.5 rounded-full border border-white/15 bg-[#2a2d3a] px-3.5 py-1.5 text-xs font-semibold text-white hover:bg-white/10 transition"
        >
          <span className="text-sm">+</span> Invite teammates
        </button>
      </div>

      {/* Selected Teammates List (Chips) */}
      {teammates.length > 0 && (
        <div className="pt-1 flex flex-wrap items-center gap-2">
          {teammates.map((tm) => (
            <div key={tm.id} className="flex items-center gap-2 rounded-full border border-white/10 bg-[#252834] px-3 py-1 text-xs">
              <div className="flex h-5 w-5 items-center justify-center rounded-full text-[9px] font-bold text-white overflow-hidden bg-slate-700">
                {tm.avatarUrl ? (
                  <img src={tm.avatarUrl} alt={tm.name} className="h-full w-full object-cover" />
                ) : (
                  <div className="flex h-full w-full items-center justify-center" style={{ backgroundColor: tm.avatarColor }}>
                    {tm.avatarInitials}
                  </div>
                )}
              </div>
              <span className="font-bold text-white">{tm.name}</span>
              <span className="rounded-full bg-emerald-500/20 px-2 py-0.5 text-[9px] font-bold text-emerald-400 border border-emerald-500/30">
                {tm.status}
              </span>
              <button
                type="button"
                onClick={() => onRemoveTeammate(tm.id)}
                className="ml-1 text-slate-400 hover:text-white transition"
              >
                ×
              </button>
            </div>
          ))}
        </div>
      )}
    </div>
  );
};
