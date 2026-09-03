"use client";

import React, { useState, useEffect, useRef } from "react";
import { useRouter } from "next/navigation";
import { useAuthStore } from "@/stores/auth-store";
import { ChoosePlanModal } from "./choose-plan-modal";
import { InviteTeammateModal } from "../teammates/invite-teammate-modal";
import { CancelConfirmationModal } from "./cancel-confirmation-modal";
import { EmptyInboxState } from "./empty-inbox-state";
import { InboxHeroBanner } from "./inbox-hero-banner";
import { TeamInboxCard } from "./team-inbox-card";
import { TeammateItem } from "./teammate-search-section";
import { AssignmentMethod } from "./assignment-method-selector";
import { conversationService, CreateTeamInboxRequest } from "@/services/conversation.service";
import { membershipService, GetTeammatesParams, Teammate } from "@/services/membership.service";

import { OfficeHoursConfig } from "./office-hours-setting-card";
import { ReplyTimeConfig } from "./reply-time-setting-card";

const SEARCH_DEBOUNCE_DELAY = 500;

const DEFAULT_PRIMARY_TEAMMATES: TeammateItem[] = [
];

function readSavedTeamInboxSettings(tenantId: string) {
  if (typeof window === "undefined" || !tenantId) {
    return null;
  }

  const savedData = localStorage.getItem(`team_inbox_settings_${tenantId}`);
  if (!savedData) {
    return null;
  }

  try {
    return JSON.parse(savedData) as {
      inboxName?: string;
      assignmentMethod?: AssignmentMethod;
      ignoreAwayStatus?: boolean;
      skillRouting?: boolean;
      maxAssignmentLimit?: number;
      primaryTeammates?: TeammateItem[];
      secondaryTeammates?: TeammateItem[];
    };
  } catch {
    return null;
  }
}

export function TeamInboxSettings() {
  const router = useRouter();
  const user = useAuthStore((state) => state.user);
  const [showBanner, setShowBanner] = useState(true);
  const tenantId = user?.lastActiveTenantId || (typeof window !== "undefined" ? localStorage.getItem("activeWorkspaceId") || "" : "");
  const savedSettings = readSavedTeamInboxSettings(tenantId);

  // Form & Subscription State
  const [planTier, setPlanTier] = useState<"ESSENTIAL" | "ADVANCED" | "EXPERT">("ESSENTIAL");
  const [inboxName, setInboxName] = useState(() => savedSettings?.inboxName ?? "Untitled Team inbox");
  const [assignmentMethod, setAssignmentMethod] = useState<AssignmentMethod>(() => savedSettings?.assignmentMethod ?? "ROUND_ROBIN");
  const [ignoreAwayStatus, setIgnoreAwayStatus] = useState(() => savedSettings?.ignoreAwayStatus ?? false);
  const [skillRouting, setSkillRouting] = useState(() => savedSettings?.skillRouting ?? false);
  const [maxAssignmentLimit, setMaxAssignmentLimit] = useState<number>(() => savedSettings?.maxAssignmentLimit ?? 0);
  const [isCardExpanded, setIsCardExpanded] = useState(true);

  const [officeHours, setOfficeHours] = useState<OfficeHoursConfig>({
    enabled: true,
    days: ["MON", "TUE", "WED", "THU", "FRI"],
    startTime: "08:00 AM",
    endTime: "05:30 PM",
    timezone: "Asia/Ho_Chi_Minh",
    outOfOfficeMessage: "We are currently away. We will respond during business hours.",
  });

  const [replyTime, setReplyTime] = useState<ReplyTimeConfig>({
    enabled: true,
    expectedReplyTime: "MINUTES",
  });

  // Teammates State
  const [primaryTeammates, setPrimaryTeammates] = useState<TeammateItem[]>(() => savedSettings?.primaryTeammates ?? DEFAULT_PRIMARY_TEAMMATES);
  const [secondaryTeammates, setSecondaryTeammates] = useState<TeammateItem[]>(() => savedSettings?.secondaryTeammates ?? []);

  // Primary Search State
  const [searchPrimaryText, setSearchPrimaryText] = useState("");
  const [primarySearchResults, setPrimarySearchResults] = useState<TeammateItem[]>([]);
  const [isSearchingPrimary, setIsSearchingPrimary] = useState(false);
  const [showPrimaryDropdown, setShowPrimaryDropdown] = useState(false);

  // Secondary Search State
  const [searchSecondaryText, setSearchSecondaryText] = useState("");
  const [secondarySearchResults, setSecondarySearchResults] = useState<TeammateItem[]>([]);
  const [isSearchingSecondary, setIsSearchingSecondary] = useState(false);
  const [showSecondaryDropdown, setShowSecondaryDropdown] = useState(false);

  const primaryRef = useRef<HTMLDivElement>(null);
  const secondaryRef = useRef<HTMLDivElement>(null);

  // Modals & Card Visibility
  const [isPlanModalOpen, setIsPlanModalOpen] = useState(false);
  const [isInviteModalOpen, setIsInviteModalOpen] = useState(false);
  const [isCancelModalOpen, setIsCancelModalOpen] = useState(false);
  const [isCardVisible, setIsCardVisible] = useState(true);

  // Toast & Saving State
  const [toastMessage, setToastMessage] = useState<string | null>(null);
  const [isSaving, setIsSaving] = useState(false);

  const showToast = (msg: string) => {
    setToastMessage(msg);
    setTimeout(() => setToastMessage(null), 3000);
  };

  // Persist Form State to localStorage
  useEffect(() => {
    if (!tenantId) return;

    const stateToSave = {
      inboxName,
      assignmentMethod,
      ignoreAwayStatus,
      skillRouting,
      maxAssignmentLimit,
      primaryTeammates,
      secondaryTeammates,
    };
    localStorage.setItem(`team_inbox_settings_${tenantId}`, JSON.stringify(stateToSave));
  }, [tenantId, inboxName, assignmentMethod, ignoreAwayStatus, skillRouting, maxAssignmentLimit, primaryTeammates, secondaryTeammates]);

  // Close search dropdowns when clicking outside
  useEffect(() => {
    const handleClickOutside = (event: MouseEvent) => {
      if (primaryRef.current && !primaryRef.current.contains(event.target as Node)) {
        setShowPrimaryDropdown(false);
      }
      if (secondaryRef.current && !secondaryRef.current.contains(event.target as Node)) {
        setShowSecondaryDropdown(false);
      }
    };
    document.addEventListener("mousedown", handleClickOutside);
    return () => document.removeEventListener("mousedown", handleClickOutside);
  }, []);

  // Fetch API function for Primary Search
  const handleSearchPrimaryMember = async (params: GetTeammatesParams): Promise<TeammateItem[]> => {
    const tenantId = typeof window !== "undefined" ? localStorage.getItem("activeWorkspaceId") || "" : "";
    if (!tenantId) {
      return DEFAULT_PRIMARY_TEAMMATES.filter((tm) =>
        tm.name.toLowerCase().includes((params.query || "").toLowerCase()) ||
        tm.email.toLowerCase().includes((params.query || "").toLowerCase())
      );
    }
    try {
      const response = await membershipService.getTeammates(tenantId, params);
      if (Array.isArray(response)) {
        return response.map((tm: Teammate) => ({
          id: tm.id || tm.userId,
          name: tm.name || tm.email,
          email: tm.email,
          avatarUrl: tm.avatarUrl,
          avatarInitials: tm.name ? tm.name.split(" ").map((n) => n[0]).join("").toUpperCase().slice(0, 2) : "TM",
          avatarColor: "#3b5998",
          status: (tm.status === "ACTIVE" ? "Active" : "Away") as "Active" | "Away" | "Invited",
        }));
      }
      return [];
    } catch (err) {
      console.warn("Failed to fetch teammates via API, fallback to default", err);
      return DEFAULT_PRIMARY_TEAMMATES.filter((tm) =>
        tm.name.toLowerCase().includes((params.query || "").toLowerCase())
      );
    }
  };

  // Fetch API function for Secondary Search
  const handleSearchSecondaryMember = async (params: GetTeammatesParams): Promise<TeammateItem[]> => {
    const tenantId = typeof window !== "undefined" ? localStorage.getItem("activeWorkspaceId") || "" : "";
    if (!tenantId) return [];
    try {
      const response = await membershipService.getTeammates(tenantId, params);
      if (Array.isArray(response)) {
        return response.map((tm: Teammate) => ({
          id: tm.id || tm.userId,
          name: tm.name || tm.email,
          email: tm.email,
          avatarUrl: tm.avatarUrl,
          avatarInitials: tm.name ? tm.name.split(" ").map((n) => n[0]).join("").toUpperCase().slice(0, 2) : "TM",
          avatarColor: "#3b5998",
          status: (tm.status === "ACTIVE" ? "Active" : "Away") as "Active" | "Away" | "Invited",
        }));
      }
      return [];
    } catch (err) {
      console.warn("Failed to fetch secondary teammates via API", err);
      return [];
    }
  };

  // Debounced Search Effect for Primary Teammates
  useEffect(() => {
    const timer = setTimeout(async () => {
      setIsSearchingPrimary(true);
      const results = await handleSearchPrimaryMember({ query: searchPrimaryText });
      setPrimarySearchResults(results);
      setIsSearchingPrimary(false);
    }, SEARCH_DEBOUNCE_DELAY);

    return () => clearTimeout(timer);
  }, [searchPrimaryText]);

  // Debounced Search Effect for Secondary Teammates
  useEffect(() => {
    const timer = setTimeout(async () => {
      setIsSearchingSecondary(true);
      const results = await handleSearchSecondaryMember({ query: searchSecondaryText });
      setSecondarySearchResults(results);
      setIsSearchingSecondary(false);
    }, SEARCH_DEBOUNCE_DELAY);

    return () => clearTimeout(timer);
  }, [searchSecondaryText]);

  // Handlers for Teammates Selection
  const handleSelectPrimaryTeammate = (tm: TeammateItem) => {
    if (!primaryTeammates.some((t) => t.id === tm.id)) {
      setPrimaryTeammates([...primaryTeammates, tm]);
    }
    setShowPrimaryDropdown(false);
    setSearchPrimaryText("");
  };

  const handleRemovePrimaryTeammate = (id: string) => {
    setPrimaryTeammates(primaryTeammates.filter((t) => t.id !== id));
  };

  const handleSelectSecondaryTeammate = (tm: TeammateItem) => {
    if (!secondaryTeammates.some((t) => t.id === tm.id)) {
      setSecondaryTeammates([...secondaryTeammates, tm]);
    }
    setShowSecondaryDropdown(false);
    setSearchSecondaryText("");
  };

  const handleRemoveSecondaryTeammate = (id: string) => {
    setSecondaryTeammates(secondaryTeammates.filter((t) => t.id !== id));
  };

  const handleConfirmCancel = () => {
    const tenantId = user?.lastActiveTenantId || (typeof window !== "undefined" ? localStorage.getItem("activeWorkspaceId") || "" : "");
    localStorage.removeItem(`team_inbox_settings_${tenantId}`);
    setInboxName("Untitled Team inbox");
    setPrimaryTeammates([]);
    setSecondaryTeammates([]);
    setAssignmentMethod("ROUND_ROBIN");
    setIgnoreAwayStatus(false);
    setSkillRouting(false);
    setMaxAssignmentLimit(0);
    setIsCardVisible(false);
    setIsCancelModalOpen(false);
    showToast("Changes canceled.");
  };

  const handleCreateNewInbox = () => {
    setInboxName("Untitled Team inbox");
    setPrimaryTeammates([]);
    setSecondaryTeammates([]);
    setAssignmentMethod("ROUND_ROBIN");
    setIgnoreAwayStatus(false);
    setSkillRouting(false);
    setMaxAssignmentLimit(0);
    setIsCardVisible(true);
    setIsCardExpanded(true);
  };

  const resetForm = () => {
    setInboxName("Untitled Team inbox");
    setAssignmentMethod("ROUND_ROBIN");
    setIgnoreAwayStatus(false);
    setSkillRouting(false);
    setMaxAssignmentLimit(0);
    setPrimaryTeammates([]);
    setSecondaryTeammates([]);
    setSearchPrimaryText("");
    setSearchSecondaryText("");
    setOfficeHours({
      enabled: true,
      days: ["MON", "TUE", "WED", "THU", "FRI"],
      startTime: "08:00 AM",
      endTime: "05:30 PM",
      timezone: "Asia/Ho_Chi_Minh",
      outOfOfficeMessage: "We are currently away. We will respond during business hours.",
    });
    setReplyTime({
      enabled: true,
      expectedReplyTime: "MINUTES",
    });
  };

  const handleSave = async () => {
    if (!inboxName.trim()) {
      showToast("Please enter a valid team inbox name.");
      return;
    }
    const tenantId = user?.lastActiveTenantId || (typeof window !== "undefined" ? localStorage.getItem("activeWorkspaceId") || "" : "");
    const userId = user?.agentId || "";
    const request: CreateTeamInboxRequest = {
      userId: userId,
      tenantId: tenantId,
      name: inboxName,
      description: "",
      assignmentMethod: assignmentMethod,
      ignoreAwayStatus: ignoreAwayStatus,
      maxAssignmentLimit: assignmentMethod === "BALANCED" ? maxAssignmentLimit : 0,
      isDefault: false,
      memberIds: primaryTeammates.map((tm) => tm.id),
      secondaryMemberIds: secondaryTeammates.map((tm) => tm.id),
      channelIds: [],
      officeHoursEnabled: officeHours.enabled,
      workingDays: officeHours.days.join(","),
      startTime: officeHours.startTime,
      endTime: officeHours.endTime,
      timezone: officeHours.timezone,
      outOfOfficeMessage: officeHours.outOfOfficeMessage,
      replyTimeEnabled: replyTime.enabled,
      expectedReplyTime: replyTime.expectedReplyTime,
    };
    setIsSaving(true);

    try {
      await conversationService.createTeamInbox(request);
      showToast(`Team inbox "${inboxName}" saved successfully!`);
      resetForm();
    } catch (error: unknown) {
      const message =
        typeof error === "object" && error !== null
          ? "response" in error &&
            typeof (error as { response?: { data?: { message?: string } } }).response?.data?.message === "string"
            ? (error as { response: { data: { message: string } } }).response.data.message
            : error instanceof Error
              ? error.message
              : "Unknown error"
          : "Unknown error";
      console.error("Failed to save team inbox:", error);
      showToast(`Failed to save team inbox: ${message}`);
    } finally {
      setIsSaving(false);
    }
  };

  const handleUpgradePlan = (newPlan: "ADVANCED" | "EXPERT") => {
    setPlanTier(newPlan);
    showToast(`Upgraded workspace to ${newPlan} plan! Premium features unlocked.`);
  };

  return (
    <div className="w-full flex-1 bg-[#161820] text-slate-100 p-6 md:p-8 space-y-6 max-w-[1400px] mx-auto pb-28 select-none font-sans">
      {/* Toast Notification */}
      {toastMessage && (
        <div className="fixed top-6 right-6 z-50 flex items-center gap-3 rounded-xl border border-emerald-500/30 bg-[#121c17] px-4 py-3 text-xs font-semibold text-emerald-300 shadow-2xl animate-fade-in">
          <svg className="h-4 w-4 text-emerald-400" fill="none" viewBox="0 0 24 24" stroke="currentColor">
            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M5 13l4 4L19 7" />
          </svg>
          <span>{toastMessage}</span>
        </div>
      )}

      {/* Top Header Bar */}
      <div className="flex items-center justify-between pb-2">
        <div className="flex items-center gap-2.5">
          <div className="flex h-5 w-5 items-center justify-center rounded border border-white/20 bg-white/10 text-white text-[10px]">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2.5} className="h-3 w-3">
              <rect x="3" y="4" width="18" height="16" rx="2" />
              <path d="M16 2v4M8 2v4M3 10h18" />
            </svg>
          </div>
          <h1 className="text-base font-bold text-white tracking-tight">Team inboxes</h1>
        </div>

        <div className="flex items-center gap-2">
          <button
            type="button"
            className="flex items-center gap-1.5 rounded-lg border border-white/10 bg-[#22252e] px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-white/5 transition"
          >
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} className="h-3.5 w-3.5 text-slate-400">
              <path strokeLinecap="round" strokeLinejoin="round" d="M12 6.253v13m0-13C10.832 5.477 9.246 5 7.5 5S4.168 5.477 3 6.253v13C4.168 18.477 5.754 18 7.5 18s3.332.477 4.5 1.253m0-13C13.168 5.477 14.754 5 16.5 5c1.747 0 3.332.477 4.5 1.253v13C19.832 18.477 18.247 18 16.5 18c-1.746 0-3.332.477-4.5 1.253" />
            </svg>
            Learn
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2.5} className="h-3 w-3 text-slate-400">
              <path strokeLinecap="round" strokeLinejoin="round" d="M19 9l-7 7-7-7" />
            </svg>
          </button>

          <button
            type="button"
            onClick={handleCreateNewInbox}
            className="flex items-center gap-1.5 rounded-full bg-white px-4 py-1.5 text-xs font-bold text-slate-900 hover:bg-slate-200 transition shadow"
          >
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={3} className="h-3.5 w-3.5">
              <path strokeLinecap="round" strokeLinejoin="round" d="M12 4.5v15m7.5-7.5h-15" />
            </svg>
            New team inbox
          </button>
        </div>
      </div>

      {/* Hero Banner Card */}
      {showBanner && (
        <InboxHeroBanner
          onClose={() => setShowBanner(false)}
          onCreateNew={handleCreateNewInbox}
          onOpenPlanModal={() => setIsPlanModalOpen(true)}
        />
      )}

      {/* Main Active Team Inbox Card */}
      {isCardVisible && (
        <TeamInboxCard
          inboxName={inboxName}
          setInboxName={setInboxName}
          isCardExpanded={isCardExpanded}
          setIsCardExpanded={setIsCardExpanded}
          assignmentMethod={assignmentMethod}
          setAssignmentMethod={setAssignmentMethod}
          ignoreAwayStatus={ignoreAwayStatus}
          setIgnoreAwayStatus={setIgnoreAwayStatus}
          skillRouting={skillRouting}
          setSkillRouting={setSkillRouting}
          maxAssignmentLimit={maxAssignmentLimit}
          setMaxAssignmentLimit={setMaxAssignmentLimit}
          primaryTeammates={primaryTeammates}
          secondaryTeammates={secondaryTeammates}
          searchPrimaryText={searchPrimaryText}
          setSearchPrimaryText={setSearchPrimaryText}
          showPrimaryDropdown={showPrimaryDropdown}
          setShowPrimaryDropdown={setShowPrimaryDropdown}
          isSearchingPrimary={isSearchingPrimary}
          primarySearchResults={primarySearchResults}
          primaryRef={primaryRef}
          handleSelectPrimaryTeammate={handleSelectPrimaryTeammate}
          handleRemovePrimaryTeammate={handleRemovePrimaryTeammate}
          searchSecondaryText={searchSecondaryText}
          setSearchSecondaryText={setSearchSecondaryText}
          showSecondaryDropdown={showSecondaryDropdown}
          setShowSecondaryDropdown={setShowSecondaryDropdown}
          isSearchingSecondary={isSearchingSecondary}
          secondarySearchResults={secondarySearchResults}
          secondaryRef={secondaryRef}
          handleSelectSecondaryTeammate={handleSelectSecondaryTeammate}
          handleRemoveSecondaryTeammate={handleRemoveSecondaryTeammate}
          onOpenInviteModal={() => router.push("/dashboard/settings/teammates/invite")}
          onOpenPlanModal={() => setIsPlanModalOpen(true)}
          onCancel={() => setIsCancelModalOpen(true)}
          onSave={handleSave}
          isSaving={isSaving}
          planTier={planTier}
          officeHours={officeHours}
          setOfficeHours={setOfficeHours}
          replyTime={replyTime}
          setReplyTime={setReplyTime}
        />
      )}

      {/* Bottom Empty State Placeholder */}
      {!isCardVisible && (
        <EmptyInboxState onCreateNew={handleCreateNewInbox} />
      )}

      {/* Modals */}
      <CancelConfirmationModal
        isOpen={isCancelModalOpen}
        onClose={() => setIsCancelModalOpen(false)}
        onConfirm={handleConfirmCancel}
      />
      <ChoosePlanModal
        isOpen={isPlanModalOpen}
        onClose={() => setIsPlanModalOpen(false)}
        onSelectPlan={handleUpgradePlan}
      />
    </div>
  );
}
