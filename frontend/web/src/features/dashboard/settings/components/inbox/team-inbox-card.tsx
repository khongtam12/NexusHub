"use client";

import React, { RefObject } from "react";
import { TeammateSearchSection, TeammateItem } from "./teammate-search-section";
import { AssignmentMethodSelector, AssignmentMethod } from "./assignment-method-selector";
import { BalancedAssignmentLimitCard } from "./balanced-assignment-limit-card";
import { OfficeHoursSettingCard, OfficeHoursConfig } from "./office-hours-setting-card";
import { ReplyTimeSettingCard, ReplyTimeConfig } from "./reply-time-setting-card";

interface TeamInboxCardProps {
  inboxName: string;
  setInboxName: (name: string) => void;
  isCardExpanded: boolean;
  setIsCardExpanded: (expanded: boolean) => void;
  assignmentMethod: AssignmentMethod;
  setAssignmentMethod: (method: AssignmentMethod) => void;
  ignoreAwayStatus: boolean;
  setIgnoreAwayStatus: (ignore: boolean) => void;
  skillRouting: boolean;
  setSkillRouting: (routing: boolean) => void;
  maxAssignmentLimit: number;
  setMaxAssignmentLimit: (limit: number) => void;
  primaryTeammates: TeammateItem[];
  secondaryTeammates: TeammateItem[];
  searchPrimaryText: string;
  setSearchPrimaryText: (val: string) => void;
  showPrimaryDropdown: boolean;
  setShowPrimaryDropdown: (show: boolean) => void;
  isSearchingPrimary: boolean;
  primarySearchResults: TeammateItem[];
  primaryRef: RefObject<HTMLDivElement | null>;
  handleSelectPrimaryTeammate: (tm: TeammateItem) => void;
  handleRemovePrimaryTeammate: (id: string) => void;
  searchSecondaryText: string;
  setSearchSecondaryText: (val: string) => void;
  showSecondaryDropdown: boolean;
  setShowSecondaryDropdown: (show: boolean) => void;
  isSearchingSecondary: boolean;
  secondarySearchResults: TeammateItem[];
  secondaryRef: RefObject<HTMLDivElement | null>;
  handleSelectSecondaryTeammate: (tm: TeammateItem) => void;
  handleRemoveSecondaryTeammate: (id: string) => void;
  onOpenInviteModal: () => void;
  onOpenPlanModal: () => void;
  onCancel: () => void;
  onSave: () => void;
  isSaving: boolean;
  planTier: "ESSENTIAL" | "ADVANCED" | "EXPERT";
  officeHours: OfficeHoursConfig;
  setOfficeHours: (config: OfficeHoursConfig) => void;
  replyTime: ReplyTimeConfig;
  setReplyTime: (config: ReplyTimeConfig) => void;
}

export const TeamInboxCard: React.FC<TeamInboxCardProps> = ({
  inboxName,
  setInboxName,
  isCardExpanded,
  setIsCardExpanded,
  assignmentMethod,
  setAssignmentMethod,
  ignoreAwayStatus,
  setIgnoreAwayStatus,
  skillRouting,
  setSkillRouting,
  maxAssignmentLimit,
  setMaxAssignmentLimit,
  primaryTeammates,
  secondaryTeammates,
  searchPrimaryText,
  setSearchPrimaryText,
  showPrimaryDropdown,
  setShowPrimaryDropdown,
  isSearchingPrimary,
  primarySearchResults,
  primaryRef,
  handleSelectPrimaryTeammate,
  handleRemovePrimaryTeammate,
  searchSecondaryText,
  setSearchSecondaryText,
  showSecondaryDropdown,
  setShowSecondaryDropdown,
  isSearchingSecondary,
  secondarySearchResults,
  secondaryRef,
  handleSelectSecondaryTeammate,
  handleRemoveSecondaryTeammate,
  onOpenInviteModal,
  onOpenPlanModal,
  onCancel,
  onSave,
  isSaving,
  planTier,
  officeHours,
  setOfficeHours,
  replyTime,
  setReplyTime,
}) => {
  const isPremiumUnlocked = planTier === "ADVANCED" || planTier === "EXPERT";
  return (
    <div className="rounded-xl border border-indigo-500/20 bg-[#1c1e28] p-6 md:p-7 shadow-[0_0_25px_rgba(99,102,241,0.08)] space-y-6">
      {/* Card Top Title Row */}
      <div className={`flex items-center justify-between transition-all ${isCardExpanded ? "border-b border-white/10 pb-4" : "pb-0"}`}>
        <div className="flex items-center gap-2.5">
          <span className="flex h-5 w-5 items-center justify-center rounded bg-emerald-500 text-emerald-950 font-extrabold text-xs">
            ✓
          </span>
          <input
            type="text"
            value={inboxName}
            onChange={(e) => setInboxName(e.target.value)}
            className="bg-transparent text-sm md:text-base font-bold text-white outline-none focus:border-b border-indigo-500 transition"
          />
        </div>

        <button
          type="button"
          onClick={() => setIsCardExpanded(!isCardExpanded)}
          className="p-1 rounded-lg hover:bg-white/10 text-slate-400 hover:text-white transition"
          title={isCardExpanded ? "Collapse card" : "Expand card"}
        >
          <svg
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth={2.5}
            className={`h-4 w-4 transition-transform duration-200 ${isCardExpanded ? "" : "rotate-180"}`}
          >
            <path strokeLinecap="round" strokeLinejoin="round" d="M19 9l-7 7-7-7" />
          </svg>
        </button>
      </div>

      {/* Card Body - Collapsible */}
      {isCardExpanded && (
        <>
          {/* Section 1A: Add teammates / Teammates primary */}
          <TeammateSearchSection
            title={assignmentMethod === "BALANCED" ? "Teammates using this team inbox as primary" : "Add teammates"}
            placeholder={assignmentMethod === "BALANCED" ? "Select a teammate..." : "Select at least one teammate..."}
            searchText={searchPrimaryText}
            setSearchText={setSearchPrimaryText}
            showDropdown={showPrimaryDropdown}
            setShowDropdown={setShowPrimaryDropdown}
            isSearching={isSearchingPrimary}
            searchResults={primarySearchResults}
            teammates={primaryTeammates}
            dropdownRef={primaryRef}
            onSelectTeammate={handleSelectPrimaryTeammate}
            onRemoveTeammate={handleRemovePrimaryTeammate}
            onOpenInviteModal={onOpenInviteModal}
          />

          {/* Section 1B: Secondary teammates (CHỈ HIỆN KHI CHỌN BALANCED) */}
          {assignmentMethod === "BALANCED" && (
            <TeammateSearchSection
              title="Teammates using this team inbox as secondary"
              placeholder="Select a teammate..."
              searchText={searchSecondaryText}
              setSearchText={setSearchSecondaryText}
              showDropdown={showSecondaryDropdown}
              setShowDropdown={setShowSecondaryDropdown}
              isSearching={isSearchingSecondary}
              searchResults={secondarySearchResults}
              teammates={secondaryTeammates}
              dropdownRef={secondaryRef}
              onSelectTeammate={handleSelectSecondaryTeammate}
              onRemoveTeammate={handleRemoveSecondaryTeammate}
              onOpenInviteModal={onOpenInviteModal}
              showInfoIcon={true}
            />
          )}

          {/* Section 2: Choose an assignment method */}
          <AssignmentMethodSelector
            assignmentMethod={assignmentMethod}
            onSelectMethod={setAssignmentMethod}
            onOpenPlanModal={onOpenPlanModal}
          />

          {/* 🟡 METHOD: ROUND_ROBIN -> HIỆN THÊM 'Ignore activity status' */}
          {assignmentMethod === "ROUND_ROBIN" && (
            <div className="space-y-2 pt-2 border-t border-white/5">
              <h4 className="text-xs font-bold text-white">Ignore activity status</h4>
              <div className="flex items-center gap-3">
                <button
                  type="button"
                  onClick={() => setIgnoreAwayStatus(!ignoreAwayStatus)}
                  className={`relative inline-flex h-5 w-9 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors duration-200 ease-in-out focus:outline-none ${ignoreAwayStatus ? "bg-indigo-600" : "bg-slate-700"}`}
                >
                  <span
                    className={`pointer-events-none inline-block h-4 w-4 transform rounded-full bg-white shadow ring-0 transition duration-200 ease-in-out ${ignoreAwayStatus ? "translate-x-4" : "translate-x-0"}`}
                  />
                </button>

                <span className="text-xs text-slate-300">
                  Assign conversations to teammates even if they're away or away & reassigning replies.
                </span>
              </div>
            </div>
          )}

          {/* SUB-CARDS THEO TỪNG THUẬT TOÁN */}
          <div className="space-y-4 pt-2">
            {/* Sub-card 1: Set team office hours */}
            {isPremiumUnlocked ? (
              <OfficeHoursSettingCard config={officeHours} onChange={setOfficeHours} />
            ) : (
              <div className="rounded-xl border border-white/10 bg-[#232632] p-5 space-y-3">
                <h4 className="text-xs font-bold text-white">Set team office hours</h4>
                <p className="text-xs text-slate-300 leading-relaxed">
                  If a conversation is assigned outside of your team's office hours, this feature shows the customer when you'll be back in their timezone. Reply times let you tell customers how quickly to expect replies during office hours.{" "}
                  <a href="#" className="text-sky-400 hover:underline font-medium">More about office hours and reply times.</a>
                </p>

                <button
                  type="button"
                  onClick={onOpenPlanModal}
                  className="flex items-center gap-2 rounded-full bg-[#d0c6f5] px-4 py-1.5 text-xs font-bold text-[#3a2d6b] hover:bg-[#b8a7f0] transition shadow"
                >
                  <span className="text-sm font-black">↑</span> Get the feature
                </button>
              </div>
            )}

            {/* 🟣 METHOD: BALANCED -> Assignment Limit & Skill-based routing */}
            {assignmentMethod === "BALANCED" && (
              <BalancedAssignmentLimitCard
                maxAssignmentLimit={maxAssignmentLimit}
                setMaxAssignmentLimit={setMaxAssignmentLimit}
                skillRouting={skillRouting}
                setSkillRouting={setSkillRouting}
                onOpenPlanModal={onOpenPlanModal}
              />
            )}

            {/* Sub-card 2: Set team reply time */}
            {isPremiumUnlocked ? (
              <ReplyTimeSettingCard config={replyTime} onChange={setReplyTime} />
            ) : (
              <div className="rounded-xl border border-white/10 bg-[#232632] p-5 space-y-3">
                <h4 className="text-xs font-bold text-white">Set team reply time</h4>
                <p className="text-xs text-slate-300 leading-relaxed">
                  If a conversation is assigned outside of your team's office hours, this feature shows the customer when you'll be back in their timezone. Reply times let you tell customers how quickly to expect replies during office hours.{" "}
                  <a href="#" className="text-sky-400 hover:underline font-medium">More about office hours and reply times.</a>
                </p>

                <button
                  type="button"
                  onClick={onOpenPlanModal}
                  className="flex items-center gap-2 rounded-full bg-[#d0c6f5] px-4 py-1.5 text-xs font-bold text-[#3a2d6b] hover:bg-[#b8a7f0] transition shadow"
                >
                  <span className="text-sm font-black">↑</span> Get the feature
                </button>
              </div>
            )}
          </div>

          {/* Card Footer Row */}
          <div className="flex items-center justify-between border-t border-white/10 pt-5">
            <button
              type="button"
              onClick={onCancel}
              className="rounded-full bg-[#3a1d1d] px-4 py-1.5 text-xs font-bold text-red-300 hover:bg-red-900/50 transition border border-red-500/20"
            >
              Delete team inbox
            </button>

            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={onCancel}
                className="rounded-full bg-[#2a2d3a] px-4 py-1.5 text-xs font-semibold text-slate-300 hover:bg-white/10 transition border border-white/10"
              >
                Cancel
              </button>

              <button
                type="button"
                onClick={onSave}
                disabled={isSaving}
                className="rounded-full bg-[#2a2d3a] px-4 py-1.5 text-xs font-semibold text-slate-200 hover:text-white transition border border-white/10 disabled:opacity-50"
              >
                {isSaving ? "Saving..." : "Save"}
              </button>
            </div>
          </div>
        </>
      )}
    </div>
  );
};
