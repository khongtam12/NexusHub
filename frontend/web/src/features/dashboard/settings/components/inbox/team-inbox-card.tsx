"use client";

import React, { RefObject } from "react";
import { TeammateSearchSection, TeammateItem } from "./teammate-search-section";
import { AssignmentMethodSelector, AssignmentMethod } from "./assignment-method-selector";
import { BalancedAssignmentLimitCard } from "./balanced-assignment-limit-card";

interface TeamInboxCardProps {
  inboxName: string;
  setInboxName: (name: string) => void;
  description: string;
  setDescription: (desc: string) => void;
  isCardExpanded: boolean;
  setIsCardExpanded: (expanded: boolean) => void;
  assignmentMethod: AssignmentMethod;
  setAssignmentMethod: (method: AssignmentMethod) => void;
  ignoreAwayStatus: boolean;
  setIgnoreAwayStatus: (ignore: boolean) => void;
  maxAssignmentLimit: number;
  setMaxAssignmentLimit: (limit: number) => void;
  primaryTeammates: TeammateItem[];
  showSavedRotation: boolean;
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
  handleMoveToSecondary?: (tm: TeammateItem) => void;
  searchSecondaryText: string;
  setSearchSecondaryText: (val: string) => void;
  showSecondaryDropdown: boolean;
  setShowSecondaryDropdown: (show: boolean) => void;
  isSearchingSecondary: boolean;
  secondarySearchResults: TeammateItem[];
  secondaryRef: RefObject<HTMLDivElement | null>;
  handleSelectSecondaryTeammate: (tm: TeammateItem) => void;
  handleRemoveSecondaryTeammate: (id: string) => void;
  handleMoveToPrimary?: (tm: TeammateItem) => void;
  onOpenInviteModal: () => void;
  onOpenPlanModal: () => void;
  onCancel: () => void;
  onSave: () => void;
  isSaving: boolean;
}

export const TeamInboxCard: React.FC<TeamInboxCardProps> = ({
  inboxName,
  setInboxName,
  description,
  setDescription,
  isCardExpanded,
  setIsCardExpanded,
  assignmentMethod,
  setAssignmentMethod,
  ignoreAwayStatus,
  setIgnoreAwayStatus,
  maxAssignmentLimit,
  setMaxAssignmentLimit,
  primaryTeammates,
  showSavedRotation,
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
  handleMoveToSecondary,
  searchSecondaryText,
  setSearchSecondaryText,
  showSecondaryDropdown,
  setShowSecondaryDropdown,
  isSearchingSecondary,
  secondarySearchResults,
  secondaryRef,
  handleSelectSecondaryTeammate,
  handleRemoveSecondaryTeammate,
  handleMoveToPrimary,
  onOpenInviteModal,
  onOpenPlanModal,
  onCancel,
  onSave,
  isSaving,
}) => {
  return (
    <div className="rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 md:p-7 shadow-sm space-y-6">
      {/* Card Top Title Row */}
      <div className={`flex items-start justify-between gap-4 transition-all ${isCardExpanded ? "border-b border-white/10 pb-4" : "pb-0"}`}>
        <div className="flex-1 max-w-xl space-y-1.5">
          <div className="flex items-center gap-2.5">
            <span className="flex h-5 w-5 shrink-0 items-center justify-center rounded bg-emerald-500 text-emerald-950 font-extrabold text-xs">
              ✓
            </span>
            <input
              type="text"
              value={inboxName}
              onChange={(e) => setInboxName(e.target.value)}
              maxLength={100}
              placeholder="Inbox name..."
              className="bg-transparent text-sm md:text-base font-bold text-white outline-none focus:border-b border-indigo-500 transition w-full"
            />
          </div>
          <div className="pl-7.5 relative">
            <textarea
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              placeholder="Add an optional description for this team inbox..."
              maxLength={300}
              rows={description && description.length > 60 ? 2 : 1}
              className="w-full bg-transparent text-xs text-slate-300 placeholder-slate-500 outline-none border-b border-transparent focus:border-white/20 transition pb-0.5 resize-none leading-relaxed overflow-hidden"
            />
            {description.length > 0 && (
              <div className="flex justify-end pt-0.5">
                <span
                  className={`text-[10px] font-mono transition-colors ${
                    description.length >= 270 ? "text-amber-400 font-medium" : "text-slate-500"
                  }`}
                >
                  {description.length}/300
                </span>
              </div>
            )}
          </div>
        </div>

        <button
          type="button"
          onClick={() => setIsCardExpanded(!isCardExpanded)}
          className="p-1 rounded-lg hover:bg-white/10 text-slate-400 hover:text-white transition shrink-0 mt-0.5"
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
            title={assignmentMethod === "ROUND_ROBIN" ? "Assignment order" : assignmentMethod === "BALANCED" ? "Primary teammates" : "Add teammates"}
            description={
              assignmentMethod === "ROUND_ROBIN"
                ? showSavedRotation
                  ? "The rotation skips agents who are unavailable or at their limit."
                  : "Save changes to see the rotation. Managers are not auto-assigned."
                : assignmentMethod === "BALANCED"
                  ? "Balanced picks the eligible primary agent with the fewest open conversations. It checks secondary agents only if no primary agent can take one."
                  : undefined
            }
            showAssignmentLabels={assignmentMethod !== "MANUAL"}
            showRotation={assignmentMethod === "ROUND_ROBIN" && showSavedRotation}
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
            badgeType={assignmentMethod === "BALANCED" ? "PRIMARY" : undefined}
            onMoveToOther={assignmentMethod === "BALANCED" ? handleMoveToSecondary : undefined}
          />

          {/* Section 1B: Secondary teammates (CHỈ HIỆN KHI CHỌN BALANCED) */}
          {assignmentMethod === "BALANCED" && (
            <TeammateSearchSection
              title="Secondary teammates"
              showAssignmentLabels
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
              badgeType="SECONDARY"
              onMoveToOther={handleMoveToPrimary}
            />
          )}

          {/* Section 2: Choose an assignment method */}
          <AssignmentMethodSelector
            assignmentMethod={assignmentMethod}
            onSelectMethod={setAssignmentMethod}
            onOpenPlanModal={onOpenPlanModal}
          />

          {(assignmentMethod === "ROUND_ROBIN" || assignmentMethod === "BALANCED") && (
            <div className="space-y-2 pt-2 border-t border-white/5">
              <h4 className="text-xs font-bold text-white">Allow assignment to away agents</h4>
              <div className="flex items-center gap-3">
                <button
                  type="button"
                  role="switch"
                  aria-label="Allow assignment to away agents"
                  aria-checked={ignoreAwayStatus}
                  onClick={() => setIgnoreAwayStatus(!ignoreAwayStatus)}
                  className={`relative inline-flex h-5 w-9 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors duration-200 ease-in-out focus:outline-none ${ignoreAwayStatus ? "bg-indigo-600" : "bg-slate-700"}`}
                >
                  <span
                    className={`pointer-events-none inline-block h-4 w-4 transform rounded-full bg-white shadow ring-0 transition duration-200 ease-in-out ${ignoreAwayStatus ? "translate-x-4" : "translate-x-0"}`}
                  />
                </button>

                <span className="text-xs text-slate-300">
                  When enabled, agents marked Away can receive assignments. Offline agents are never assigned automatically.
                </span>
              </div>
            </div>
          )}

          {/* SUB-CARDS THEO TỪNG THUẬT TOÁN */}
          <div className="space-y-4 pt-2">
            {/* Assignment Limit (Hỗ trợ cho cả ROUND_ROBIN và BALANCED) */}
            {(assignmentMethod === "ROUND_ROBIN" || assignmentMethod === "BALANCED") && (
              <BalancedAssignmentLimitCard
                maxAssignmentLimit={maxAssignmentLimit}
                setMaxAssignmentLimit={setMaxAssignmentLimit}
                onOpenPlanModal={onOpenPlanModal}
                isBalanced={assignmentMethod === "BALANCED"}
              />
            )}
          </div>

          {/* Card Footer Row */}
          <div className="flex items-center justify-between border-t border-white/5 pt-5">
            <button
              type="button"
              onClick={onCancel}
              className="rounded-xl bg-rose-500/10 px-4 py-2 text-xs font-semibold text-rose-300 hover:bg-rose-500/20 transition border border-rose-500/20 cursor-pointer"
            >
              Delete team inbox
            </button>

            <div className="flex items-center gap-2.5">
              <button
                type="button"
                onClick={onCancel}
                className="rounded-xl bg-white/5 px-4 py-2 text-xs font-semibold text-slate-300 hover:bg-white/10 hover:text-white transition border border-white/10 cursor-pointer"
              >
                Cancel
              </button>

              <button
                type="button"
                onClick={onSave}
                disabled={isSaving}
                className="rounded-xl bg-indigo-600 px-5 py-2 text-xs font-semibold text-white hover:bg-indigo-500 transition shadow-md shadow-indigo-600/20 disabled:opacity-50 cursor-pointer"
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
