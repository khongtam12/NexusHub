"use client";

import React, { useState, useEffect, useRef } from "react";
import { useRouter } from "next/navigation";
import { useAuthStore } from "@/stores/auth-store";
import { ChoosePlanModal } from "./choose-plan-modal";
import { CancelConfirmationModal } from "./cancel-confirmation-modal";
import { InboxHeroBanner } from "./inbox-hero-banner";
import { TeamInboxCard } from "./team-inbox-card";
import { TeammateItem } from "./teammate-search-section";
import { AssignmentMethod } from "./assignment-method-selector";
import { conversationService, CreateTeamInboxRequest, TeamInboxDetail } from "@/services/conversation.service";
import { membershipService, Teammate } from "@/services/membership.service";

const SEARCH_DEBOUNCE_DELAY = 500;

function normalizeAssignmentMethod(method?: string): AssignmentMethod {
  if (!method) return "ROUND_ROBIN";
  const upper = method.toUpperCase().replace(/\s+/g, "_");
  if (upper === "MANUAL") return "MANUAL";
  if (upper === "BALANCED") return "BALANCED";
  return "ROUND_ROBIN";
}

function initTeammates(inbox?: TeamInboxDetail | null) {
  if (!inbox || !inbox.members || inbox.members.length === 0) {
    return { primary: [], secondary: [] };
  }

  const isBalanced = normalizeAssignmentMethod(inbox.assignmentMethod) === "BALANCED";
  const hasAnyPrimary = inbox.members.some((m) => {
    const raw = (m as { isPrimary?: boolean; primary?: boolean }).isPrimary ?? (m as { isPrimary?: boolean; primary?: boolean }).primary;
    return Boolean(raw);
  });

  const primary: TeammateItem[] = [];
  const secondary: TeammateItem[] = [];

  inbox.members.forEach((m) => {
    const rawPri = (m as { isPrimary?: boolean; primary?: boolean }).isPrimary ?? (m as { isPrimary?: boolean; primary?: boolean }).primary;
    const isPri = rawPri !== undefined ? Boolean(rawPri) : true;

    const item: TeammateItem = {
      id: m.memberId,
      name: m.name || m.email?.split("@")[0] || m.memberId,
      email: m.email || "",
      avatarUrl: m.avatarUrl || "",
      status: "Active",
      role: m.roleInInbox,
      isPrimary: isPri,
    };

    if (!isBalanced) {
      primary.push({ ...item, isPrimary: true });
    } else {
      if (hasAnyPrimary) {
        if (isPri) {
          primary.push(item);
        } else {
          secondary.push(item);
        }
      } else {
        primary.push({ ...item, isPrimary: true });
      }
    }
  });

  return { primary, secondary };
}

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
      description?: string;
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

interface TeamInboxFormViewProps {
  mode: "CREATE" | "EDIT";
  initialInbox?: TeamInboxDetail | null;
  onBack: () => void;
  onSuccess: (message: string) => void;
}

export function TeamInboxFormView({
  mode,
  initialInbox,
  onBack,
  onSuccess,
}: TeamInboxFormViewProps) {
  const router = useRouter();
  const user = useAuthStore((state) => state.user);
  const tenantId =
    user?.lastActiveTenantId ||
    (typeof window !== "undefined" ? localStorage.getItem("activeWorkspaceId") || "" : "");
  const savedSettings = mode === "CREATE" ? readSavedTeamInboxSettings(tenantId) : null;

  // Initialize from initialInbox (if EDIT) or savedSettings/defaults (if CREATE)
  const initialTeammatesData = mode === "EDIT" ? initTeammates(initialInbox) : null;

  const [inboxName, setInboxName] = useState(() => {
    if (mode === "EDIT" && initialInbox) return initialInbox.name;
    return savedSettings?.inboxName ?? "Untitled Team inbox";
  });

  const [description, setDescription] = useState(() => {
    if (mode === "EDIT" && initialInbox) return initialInbox.description || "";
    return savedSettings?.description ?? "";
  });

  const [assignmentMethod, setAssignmentMethod] = useState<AssignmentMethod>(() => {
    if (mode === "EDIT" && initialInbox) {
      return normalizeAssignmentMethod(initialInbox.assignmentMethod);
    }
    return savedSettings?.assignmentMethod ?? "ROUND_ROBIN";
  });

  const [ignoreAwayStatus, setIgnoreAwayStatus] = useState(() => {
    if (mode === "EDIT" && initialInbox) return Boolean(initialInbox.ignoreAwayStatus);
    return savedSettings?.ignoreAwayStatus ?? false;
  });

  const [skillRouting, setSkillRouting] = useState(() => {
    if (mode === "EDIT" && initialInbox) return initialInbox.assignmentMethod === "SKILL_BASED";
    return savedSettings?.skillRouting ?? false;
  });

  const [maxAssignmentLimit, setMaxAssignmentLimit] = useState<number>(() => {
    if (mode === "EDIT" && initialInbox) return initialInbox.maxAssignmentLimit || 0;
    return savedSettings?.maxAssignmentLimit ?? 0;
  });

  const [isCardExpanded, setIsCardExpanded] = useState(true);

  // Teammates State
  const [primaryTeammates, setPrimaryTeammates] = useState<TeammateItem[]>(() => {
    if (initialTeammatesData) {
      return initialTeammatesData.primary;
    }
    return savedSettings?.primaryTeammates ?? [];
  });

  const [secondaryTeammates, setSecondaryTeammates] = useState<TeammateItem[]>(() => {
    if (initialTeammatesData) {
      return initialTeammatesData.secondary;
    }
    return savedSettings?.secondaryTeammates ?? [];
  });

  // Đồng bộ lại Form State khi chuyển đổi hoặc nhận initialInbox mới trong chế độ EDIT
  useEffect(() => {
    if (mode === "EDIT" && initialInbox) {
      setInboxName(initialInbox.name || "Untitled Team inbox");
      setDescription(initialInbox.description || "");
      setAssignmentMethod(normalizeAssignmentMethod(initialInbox.assignmentMethod));
      setIgnoreAwayStatus(Boolean(initialInbox.ignoreAwayStatus));
      setMaxAssignmentLimit(initialInbox.maxAssignmentLimit || 0);

      const parsed = initTeammates(initialInbox);
      setPrimaryTeammates(parsed.primary);
      setSecondaryTeammates(parsed.secondary);
    }
  }, [mode, initialInbox]);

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
  const [showBanner, setShowBanner] = useState(true);
  const [isPlanModalOpen, setIsPlanModalOpen] = useState(false);
  const [isCancelModalOpen, setIsCancelModalOpen] = useState(false);

  // Toast & Saving State
  const [isSaving, setIsSaving] = useState(false);
  const [localError, setLocalError] = useState<string | null>(null);

  // Persist Form State to localStorage ONLY in CREATE mode
  useEffect(() => {
    if (!tenantId || mode !== "CREATE") return;

    const dataToSave = {
      inboxName,
      description,
      assignmentMethod,
      ignoreAwayStatus,
      skillRouting,
      maxAssignmentLimit,
      primaryTeammates,
      secondaryTeammates,
    };

    localStorage.setItem(`team_inbox_settings_${tenantId}`, JSON.stringify(dataToSave));
  }, [
    tenantId,
    mode,
    inboxName,
    description,
    assignmentMethod,
    ignoreAwayStatus,
    skillRouting,
    maxAssignmentLimit,
    primaryTeammates,
    secondaryTeammates,
  ]);

  // Click Outside Hook
  useEffect(() => {
    function handleClickOutside(event: MouseEvent) {
      if (primaryRef.current && !primaryRef.current.contains(event.target as Node)) {
        setShowPrimaryDropdown(false);
      }
      if (secondaryRef.current && !secondaryRef.current.contains(event.target as Node)) {
        setShowSecondaryDropdown(false);
      }
    }

    document.addEventListener("mousedown", handleClickOutside);
    return () => {
      document.removeEventListener("mousedown", handleClickOutside);
    };
  }, []);

  // Search Helpers
  const mapTeammateToItem = (t: Teammate): TeammateItem => ({
    id: t.agentId || t.id || t.userId,
    name: t.name || t.email.split("@")[0],
    email: t.email,
    avatarUrl: t.avatarUrl || "",
    role: t.role,
    status: t.status || "Active",
  });

  // Debounced Search - Primary (gọi API ngay khi mở dropdown hoặc khi gõ tìm kiếm)
  useEffect(() => {
    if (!tenantId || !showPrimaryDropdown) return;

    setIsSearchingPrimary(true);
    const delay = searchPrimaryText.trim() ? SEARCH_DEBOUNCE_DELAY : 0;
    const handler = setTimeout(async () => {
      try {
        const response = await membershipService.getTeammates(tenantId, {
          query: searchPrimaryText.trim() || undefined,
        });

        const selectedIds = new Set(primaryTeammates.map((t) => t.id));
        const filtered = (response || [])
          .map(mapTeammateToItem)
          .filter((t) => !selectedIds.has(t.id));

        setPrimarySearchResults(filtered);
      } catch (error) {
        console.error("Failed to search primary teammates:", error);
        setPrimarySearchResults([]);
      } finally {
        setIsSearchingPrimary(false);
      }
    }, delay);

    return () => clearTimeout(handler);
  }, [searchPrimaryText, tenantId, primaryTeammates, showPrimaryDropdown]);

  // Debounced Search - Secondary (gọi API ngay khi mở dropdown hoặc khi gõ tìm kiếm)
  useEffect(() => {
    if (!tenantId || !showSecondaryDropdown) return;

    setIsSearchingSecondary(true);
    const delay = searchSecondaryText.trim() ? SEARCH_DEBOUNCE_DELAY : 0;
    const handler = setTimeout(async () => {
      try {
        const response = await membershipService.getTeammates(tenantId, {
          query: searchSecondaryText.trim() || undefined,
        });

        const selectedIds = new Set(secondaryTeammates.map((t) => t.id));
        const filtered = (response || [])
          .map(mapTeammateToItem)
          .filter((t) => !selectedIds.has(t.id));

        setSecondarySearchResults(filtered);
      } catch (error) {
        console.error("Failed to search secondary teammates:", error);
        setSecondarySearchResults([]);
      } finally {
        setIsSearchingSecondary(false);
      }
    }, delay);

    return () => clearTimeout(handler);
  }, [searchSecondaryText, tenantId, secondaryTeammates, showSecondaryDropdown]);

  // Teammates Handlers
  const handleSelectPrimaryTeammate = (teammate: TeammateItem) => {
    setPrimaryTeammates((prev) => [...prev, teammate]);
    setSearchPrimaryText("");
    setShowPrimaryDropdown(false);
  };

  const handleRemovePrimaryTeammate = (id: string) => {
    setPrimaryTeammates((prev) => prev.filter((t) => t.id !== id));
  };

  const handleSelectSecondaryTeammate = (teammate: TeammateItem) => {
    setSecondaryTeammates((prev) => [...prev, teammate]);
    setSearchSecondaryText("");
    setShowSecondaryDropdown(false);
  };

  const handleRemoveSecondaryTeammate = (id: string) => {
    setSecondaryTeammates((prev) => prev.filter((t) => t.id !== id));
  };

  const handleMoveToSecondary = (tm: TeammateItem) => {
    setPrimaryTeammates((prev) => prev.filter((t) => t.id !== tm.id));
    setSecondaryTeammates((prev) => {
      if (prev.some((t) => t.id === tm.id)) return prev;
      return [...prev, { ...tm, isPrimary: false }];
    });
  };

  const handleMoveToPrimary = (tm: TeammateItem) => {
    setSecondaryTeammates((prev) => prev.filter((t) => t.id !== tm.id));
    setPrimaryTeammates((prev) => {
      if (prev.some((t) => t.id === tm.id)) return prev;
      return [...prev, { ...tm, isPrimary: true }];
    });
  };

  const handleAssignmentMethodChange = (newMethod: AssignmentMethod) => {
    setAssignmentMethod(newMethod);
    // Khi chuyển từ BALANCED sang MANUAL hoặc ROUND_ROBIN, tự động gộp secondary vào primary để không mất member
    if (newMethod !== "BALANCED" && secondaryTeammates.length > 0) {
      setPrimaryTeammates((prev) => {
        const existingIds = new Set(prev.map((t) => t.id));
        const toAdd = secondaryTeammates
          .filter((t) => !existingIds.has(t.id))
          .map((t) => ({ ...t, isPrimary: true }));
        return [...prev, ...toAdd];
      });
      setSecondaryTeammates([]);
    }
  };

  const handleConfirmCancel = () => {
    setIsCancelModalOpen(false);
    if (mode === "CREATE" && tenantId) {
      localStorage.removeItem(`team_inbox_settings_${tenantId}`);
    }
    onBack();
  };

  // Submit Handler: CREATE or EDIT
  const handleSave = async () => {
    const trimmedName = inboxName.trim();
    if (!trimmedName) {
      setLocalError("Please provide a name for this team inbox.");
      return;
    }

    if (!tenantId) {
      setLocalError("Active workspace not identified.");
      return;
    }

    setIsSaving(true);
    setLocalError(null);

    try {
      if (mode === "CREATE") {
        const effectiveUserId =
          user?.agentId ||
          user?.id ||
          (typeof window !== "undefined"
            ? localStorage.getItem("agentId") || localStorage.getItem("userId") || ""
            : "") ||
          primaryTeammates[0]?.id ||
          "";

        const payload: CreateTeamInboxRequest = {
          name: trimmedName,
          description: description.trim(),
          tenantId: tenantId,
          userId: effectiveUserId,
          assignmentMethod: assignmentMethod,
          ignoreAwayStatus: ignoreAwayStatus,
          maxAssignmentLimit: assignmentMethod !== "MANUAL" ? maxAssignmentLimit : 0,
          isDefault: false,
          memberIds: primaryTeammates.map((t) => t.id),
          secondaryMemberIds: secondaryTeammates.map((t) => t.id),
          channelIds: [],
        };

        await conversationService.createTeamInbox(payload);
        if (tenantId) {
          localStorage.removeItem(`team_inbox_settings_${tenantId}`);
        }
        onSuccess(`Team inbox "${trimmedName}" created successfully!`);
      } else if (mode === "EDIT" && initialInbox) {
        // Find existing manager (if any) or fallback to first primary teammate
        const currentManager = initialInbox.members?.find(
          (m) => m.roleInInbox === "MANAGER" || m.roleInInbox === "ADMIN"
        );
        const managerId = currentManager?.memberId || primaryTeammates[0]?.id;

        await conversationService.updateTeamInbox(initialInbox.id, {
          name: trimmedName,
          description: description.trim(),
          assignmentMethod: assignmentMethod,
          ignoreAwayStatus: ignoreAwayStatus,
          maxAssignmentLimit: assignmentMethod !== "MANUAL" ? maxAssignmentLimit : 0,
          memberIds: primaryTeammates.map((t) => t.id),
          secondaryMemberIds: secondaryTeammates.map((t) => t.id),
          managerId: managerId,
        });

        onSuccess(`Team inbox "${trimmedName}" updated successfully!`);
      }
    } catch (error: unknown) {
      const message =
        typeof error === "object" && error !== null && "message" in error
          ? (error as { message?: string }).message || "Unknown error"
          : "Unknown error";
      console.error(`Failed to save team inbox (${mode}):`, error);
      setLocalError(`Failed to save team inbox: ${message}`);
    } finally {
      setIsSaving(false);
    }
  };

  return (
    <div className="space-y-6">
      {/* Hero Banner Card (chỉ hiện khi tạo mới và chưa đóng) */}
      {mode === "CREATE" && showBanner && (
        <InboxHeroBanner
          onClose={() => setShowBanner(false)}
          onCreateNew={() => {}}
          onOpenPlanModal={() => setIsPlanModalOpen(true)}
        />
      )}

      {localError && (
        <div className="flex items-center gap-2.5 rounded-lg border border-red-500/20 bg-red-500/10 p-3.5 text-xs text-red-300">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} className="h-4 w-4 shrink-0 text-red-400">
            <circle cx="12" cy="12" r="10" />
            <line x1="12" y1="8" x2="12" y2="12" />
            <line x1="12" y1="16" x2="12.01" y2="16" />
          </svg>
          <span>{localError}</span>
        </div>
      )}

      {/* Main Active Team Inbox Card */}
      <TeamInboxCard
        inboxName={inboxName}
        setInboxName={setInboxName}
        description={description}
        setDescription={setDescription}
        isCardExpanded={isCardExpanded}
        setIsCardExpanded={setIsCardExpanded}
        assignmentMethod={assignmentMethod}
        setAssignmentMethod={handleAssignmentMethodChange}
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
        handleMoveToSecondary={handleMoveToSecondary}
        searchSecondaryText={searchSecondaryText}
        setSearchSecondaryText={setSearchSecondaryText}
        showSecondaryDropdown={showSecondaryDropdown}
        setShowSecondaryDropdown={setShowSecondaryDropdown}
        isSearchingSecondary={isSearchingSecondary}
        secondarySearchResults={secondarySearchResults}
        secondaryRef={secondaryRef}
        handleSelectSecondaryTeammate={handleSelectSecondaryTeammate}
        handleRemoveSecondaryTeammate={handleRemoveSecondaryTeammate}
        handleMoveToPrimary={handleMoveToPrimary}
        onOpenInviteModal={() => router.push("/dashboard/settings/teammates/invite")}
        onOpenPlanModal={() => setIsPlanModalOpen(true)}
        onCancel={() => setIsCancelModalOpen(true)}
        onSave={handleSave}
        isSaving={isSaving}
      />

      {/* Modals */}
      <CancelConfirmationModal
        isOpen={isCancelModalOpen}
        onClose={() => setIsCancelModalOpen(false)}
        onConfirm={handleConfirmCancel}
      />
      <ChoosePlanModal
        isOpen={isPlanModalOpen}
        onClose={() => setIsPlanModalOpen(false)}
        onSelectPlan={() => setIsPlanModalOpen(false)}
      />
    </div>
  );
}

