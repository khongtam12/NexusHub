"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { TEAMMATES_TABS } from "./teammates.types";
import { StatusBadge } from "./status-badge";
import { NewTeammateDropdown } from "./new-teammate-dropdown";
import {
  membershipService,
  type Teammate,
  type TeamInboxOption,
} from "@/services/membership.service";
import { useAuthStore } from "@/stores/auth-store";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import { InvitedTab } from "./invited-tab";
import { RolesTab } from "./roles-tab";
import { TeammateDetailDrawer } from "./teammate-detail-drawer";
import { ImportTeammatesCsvModal } from "./import-teammates-csv-modal";
import { Avatar } from "@/components/ui/avatar";
import { ConfirmModal } from "@/components/ui/confirm-modal";
import { SettingsIcon } from "../ui/settings-icon";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";
import { PLAN_UPGRADE_REQUIRED_EVENT } from "@/constants/plan-features";
import { LockOutlined } from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { getActionErrorFeedback } from "@/lib/action-error";

const BANNER_DISMISSED_KEY = "nexushub_teammates_banner_dismissed";

const TABLE_COLUMNS = [
  { key: "name", label: "Name", hint: null, sortable: true },
  { key: "status", label: "Status", hint: null, sortable: false },
  {
    key: "seat",
    label: "Seat",
    hint: "Full seats have full inbox & settings capabilities; Lite seats are restricted to lightweight collaboration.",
    sortable: false,
  },
  {
    key: "copilot",
    label: "Copilot access",
    hint: "Controls whether this teammate can use Fin AI Copilot assistance in the Inbox.",
    sortable: false,
  },
  { key: "permission", label: "Permission", hint: null, sortable: false },
  { key: "teams", label: "Teams", hint: null, sortable: false },
] as const;

const COPILOT_OPTIONS: Array<{
  label: "Unlimited" | "Off";
  value: "UNLIMITED_USAGE" | "OFF";
  desc: string;
}> = [
  {
    label: "Unlimited",
    value: "UNLIMITED_USAGE",
    desc: "Enable AI Copilot assistance in Inbox",
  },
  { label: "Off", value: "OFF", desc: "Disable AI Copilot for this teammate" },
];

function TeammateRow({
  tm,
  canManage,
  isSelf,
  busy,
  onSelect,
  onRequestStatusChange,
  onChangeCopilot,
}: {
  tm: Teammate;
  canManage: boolean;
  isSelf: boolean;
  busy: boolean;
  onSelect: (tm: Teammate) => void;
  onRequestStatusChange: (
    tm: Teammate,
    nextStatus: "ACTIVE" | "SUSPENDED",
  ) => void;
  onChangeCopilot: (
    tm: Teammate,
    nextValue: "UNLIMITED_USAGE" | "OFF",
  ) => void;
}) {
  const [statusMenuOpen, setStatusMenuOpen] = useState(false);
  const [copilotMenuOpen, setCopilotMenuOpen] = useState(false);
  const statusRef = useRef<HTMLDivElement>(null);
  const copilotRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const handleOutside = (e: MouseEvent) => {
      if (statusRef.current && !statusRef.current.contains(e.target as Node)) {
        setStatusMenuOpen(false);
      }
      if (
        copilotRef.current &&
        !copilotRef.current.contains(e.target as Node)
      ) {
        setCopilotMenuOpen(false);
      }
    };
    document.addEventListener("mousedown", handleOutside);
    return () => document.removeEventListener("mousedown", handleOutside);
  }, []);

  const seatDisplay =
    tm.seatType === "FULL_SEAT"
      ? "FULL"
      : tm.seatType === "LITE_SEAT"
        ? "LITE"
        : "-";
  const statusDisplay = tm.status === "ACTIVE" ? "Active" : "Suspended";
  const isOwner = tm.role === "OWNER";
  const editable = canManage && !isSelf && !isOwner;

  const roleBadgeClass =
    tm.role === "OWNER"
      ? "border-amber-500/25 bg-amber-500/10 text-amber-300"
      : tm.role === "ADMIN"
        ? "border-sky-500/25 bg-sky-500/10 text-sky-300"
        : tm.role === "CUSTOM"
          ? "border-indigo-500/25 bg-indigo-500/10 text-indigo-300"
          : "border-white/10 bg-white/5 text-slate-300";

  return (
    <tr className="group transition hover:bg-white/[0.025]">
      {/* Name + Email + Avatar */}
      <td className="px-4 py-3.5">
        <div className="flex items-center gap-3">
          <div className="relative shrink-0">
            <Avatar
              src={tm.avatarUrl}
              name={tm.name}
              seed={tm.userId || tm.id}
              size={36}
              className="border border-white/10"
            />
            <span
              className={[
                "absolute -bottom-0.5 -right-0.5 h-2.5 w-2.5 rounded-full border-2 border-[#0e0f15]",
                tm.status === "ACTIVE" ? "bg-emerald-400" : "bg-amber-400",
              ].join(" ")}
            />
          </div>
          <div className="min-w-0">
            <button
              type="button"
              onClick={() => onSelect(tm)}
              className="group/name flex items-center gap-1.5 text-left"
            >
              <span className="truncate text-sm font-semibold text-white transition group-hover/name:text-orange-400">
                {tm.name || "Teammate"}
              </span>
              {isSelf && (
                <span className="rounded bg-white/10 px-1.5 py-0.5 text-[10px] font-medium text-slate-300">
                  You
                </span>
              )}
            </button>
            <div className="truncate text-xs text-slate-400">{tm.email}</div>
          </div>
        </div>
      </td>

      {/* Status inline dropdown */}
      <td className="px-4 py-3.5">
        <div ref={statusRef} className="relative inline-block">
          {editable ? (
            <button
              type="button"
              disabled={busy}
              onClick={() => setStatusMenuOpen((o) => !o)}
              className="cursor-pointer disabled:opacity-50"
            >
              <StatusBadge status={statusDisplay} interactive />
            </button>
          ) : (
            <StatusBadge status={statusDisplay} />
          )}

          {statusMenuOpen && editable && (
            <div className="absolute left-0 top-full z-40 mt-1.5 w-48 rounded-xl border border-white/10 bg-[#12131a] p-1.5 shadow-2xl">
              <button
                type="button"
                onClick={() => {
                  setStatusMenuOpen(false);
                  if (tm.status !== "ACTIVE")
                    onRequestStatusChange(tm, "ACTIVE");
                }}
                className={`flex w-full items-center justify-between rounded-lg px-2.5 py-1.5 text-xs font-medium transition ${
                  tm.status === "ACTIVE"
                    ? "bg-white/10 text-emerald-300"
                    : "text-slate-300 hover:bg-white/5 hover:text-white"
                }`}
              >
                <span>Active</span>
                {tm.status === "ACTIVE" && (
                  <span className="font-bold text-orange-400">✓</span>
                )}
              </button>
              <button
                type="button"
                onClick={() => {
                  setStatusMenuOpen(false);
                  if (tm.status !== "SUSPENDED")
                    onRequestStatusChange(tm, "SUSPENDED");
                }}
                className={`flex w-full items-center justify-between rounded-lg px-2.5 py-1.5 text-xs font-medium transition ${
                  tm.status === "SUSPENDED"
                    ? "bg-white/10 text-amber-300"
                    : "text-slate-300 hover:bg-white/5 hover:text-white"
                }`}
              >
                <span>Suspended</span>
                {tm.status === "SUSPENDED" && (
                  <span className="font-bold text-orange-400">✓</span>
                )}
              </button>
            </div>
          )}
        </div>
      </td>

      {/* Seat */}
      <td className="px-4 py-3.5">
        <span className="rounded bg-white/5 px-2 py-0.5 text-xs font-bold uppercase tracking-wider text-slate-300">
          {seatDisplay}
        </span>
      </td>

      {/* Copilot Access inline dropdown */}
      <td className="px-4 py-3.5">
        <div ref={copilotRef} className="relative inline-block">
          {editable ? (
            <button
              type="button"
              disabled={busy}
              onClick={() => setCopilotMenuOpen((o) => !o)}
              className="flex cursor-pointer items-center gap-1.5 rounded-lg px-2 py-1 text-sm font-medium text-slate-300 transition hover:bg-white/5 hover:text-white disabled:opacity-50"
            >
              <span>{tm.copilotAccess || "Unlimited"}</span>
              <svg
                fill="none"
                viewBox="0 0 24 24"
                stroke="currentColor"
                className="h-3.5 w-3.5 text-slate-500"
              >
                <path
                  strokeLinecap="round"
                  strokeLinejoin="round"
                  strokeWidth={2.5}
                  d="M19 9l-7 7-7-7"
                />
              </svg>
            </button>
          ) : (
            <span className="px-2 py-1 text-sm font-medium text-slate-400">
              {tm.copilotAccess || "Unlimited"}
            </span>
          )}

          {copilotMenuOpen && editable && (
            <div className="absolute left-0 top-full z-40 mt-1.5 w-56 rounded-xl border border-white/10 bg-[#12131a] p-1.5 shadow-2xl">
              {COPILOT_OPTIONS.map((opt) => {
                const isSelected =
                  (tm.copilotAccess || "Unlimited") === opt.label;
                return (
                  <button
                    key={opt.value}
                    type="button"
                    onClick={() => {
                      setCopilotMenuOpen(false);
                      if (!isSelected) onChangeCopilot(tm, opt.value);
                    }}
                    className={`flex w-full items-start justify-between rounded-lg px-2.5 py-2 text-left transition ${
                      isSelected
                        ? "bg-white/10 text-white"
                        : "text-slate-300 hover:bg-white/5 hover:text-white"
                    }`}
                  >
                    <div>
                      <div className="text-xs font-semibold">{opt.label}</div>
                      <div className="text-[11px] text-slate-500">
                        {opt.desc}
                      </div>
                    </div>
                    {isSelected && (
                      <span className="text-xs font-bold text-orange-400">
                        ✓
                      </span>
                    )}
                  </button>
                );
              })}
            </div>
          )}
        </div>
      </td>

      {/* Permission & Role */}
      <td className="px-4 py-3.5">
        <div className="flex flex-wrap items-center gap-2">
          <span
            className={`rounded-md border px-2 py-0.5 text-[11px] font-semibold ${roleBadgeClass}`}
          >
            {tm.roleLabel ||
              (tm.role === "OWNER"
                ? "Owner"
                : tm.role === "ADMIN"
                  ? "Admin"
                  : "Agent")}
          </span>
          <span className="text-xs text-slate-400">
            {tm.permissionSummary ||
              (tm.role === "OWNER" ? "Complete Access" : "Limited Access")}
          </span>
        </div>
      </td>

      {/* Teams (real Team Inboxes) */}
      <td className="px-4 py-3.5">
        <div className="flex items-center justify-between gap-2">
          {tm.teams && tm.teams.length > 0 ? (
            <div className="flex flex-wrap gap-1.5">
              {tm.teams.slice(0, 3).map((teamName) => (
                <span
                  key={teamName}
                  className="rounded-md border border-white/10 bg-white/5 px-2 py-0.5 text-[11px] font-medium text-slate-300"
                >
                  {teamName}
                </span>
              ))}
              {tm.teams.length > 3 && (
                <span
                  title={tm.teams.slice(3).join(", ")}
                  className="rounded-md border border-white/10 bg-white/5 px-2 py-0.5 text-[11px] font-medium text-slate-400"
                >
                  +{tm.teams.length - 3}
                </span>
              )}
            </div>
          ) : (
            <span className="text-sm text-slate-500">-</span>
          )}
          <button
            type="button"
            onClick={() => onSelect(tm)}
            title="View & manage teammate"
            className="rounded-lg border border-transparent px-2 py-1 text-xs font-medium text-slate-400 opacity-0 transition hover:border-white/10 hover:bg-white/5 hover:text-white group-hover:opacity-100"
          >
            Manage
          </button>
        </div>
      </td>
    </tr>
  );
}

function FilterDropdown({
  label,
  value,
  options,
  onChange,
}: {
  label: string;
  value: string;
  options: Array<{ value: string; label: string; header?: boolean }>;
  onChange: (val: string) => void;
}) {
  const [open, setOpen] = useState(false);
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const handleOutsideClick = (e: MouseEvent) => {
      if (ref.current && !ref.current.contains(e.target as Node)) {
        setOpen(false);
      }
    };
    document.addEventListener("mousedown", handleOutsideClick);
    return () => document.removeEventListener("mousedown", handleOutsideClick);
  }, []);

  const selectedLabel =
    options.find((o) => o.value === value && !o.header)?.label || value;
  const displayLabel =
    value === "Any" ? `${label} is Any` : `${label}: ${selectedLabel}`;

  return (
    <div ref={ref} className="relative">
      <button
        type="button"
        onClick={() => setOpen((o) => !o)}
        className={`flex items-center gap-1.5 rounded-xl border px-3 py-1.5 text-xs font-medium transition ${
          value !== "Any"
            ? "border-orange-500/40 bg-orange-500/10 text-orange-300"
            : "border-white/10 bg-white/5 text-slate-300 hover:bg-white/10 hover:text-white"
        }`}
      >
        <span>{displayLabel}</span>
        <svg
          fill="none"
          viewBox="0 0 24 24"
          stroke="currentColor"
          className="h-3.5 w-3.5 text-slate-500"
        >
          <path
            strokeLinecap="round"
            strokeLinejoin="round"
            strokeWidth={2.5}
            d="M19 9l-7 7-7-7"
          />
        </svg>
      </button>

      {open && (
        <div className="absolute left-0 top-full z-50 mt-1.5 max-h-64 min-w-[180px] overflow-y-auto rounded-xl border border-white/10 bg-[#12131a] p-1.5 shadow-2xl backdrop-blur-xl">
          {options.map((opt, idx) => {
            if (opt.header) {
              return (
                <div
                  key={idx}
                  className="px-2.5 py-1 text-[11px] font-bold uppercase tracking-wider text-slate-500"
                >
                  {opt.label}
                </div>
              );
            }
            const isSelected = value === opt.value;
            return (
              <button
                key={opt.value}
                type="button"
                onClick={() => {
                  onChange(opt.value);
                  setOpen(false);
                }}
                className={`flex w-full items-center justify-between rounded-lg px-2.5 py-1.5 text-left text-xs font-medium transition ${
                  isSelected
                    ? "bg-white/10 text-white"
                    : "text-slate-300 hover:bg-white/5 hover:text-white"
                }`}
              >
                <span className="truncate">{opt.label}</span>
                {isSelected && (
                  <span className="ml-2 font-bold text-orange-400">✓</span>
                )}
              </button>
            );
          })}
        </div>
      )}
    </div>
  );
}

export function TeammatesSettings() {
  const router = useRouter();
  const plan = useSubscriptionEntitlements();
  const currentUserId = useAuthStore((state) => state.user?.id);
  const { can } = usePermissions();
  const canManageTeammates = can(PERMISSIONS.settings.teammates);

  const [activeTab, setActiveTab] = useState("teammates");
  const [teammates, setTeammates] = useState<Teammate[]>([]);
  const [totalTeammates, setTotalTeammates] = useState(0);
  const [activeAgentCount, setActiveAgentCount] = useState(0);
  const [suspendedCount, setSuspendedCount] = useState(0);
  const [teamInboxes, setTeamInboxes] = useState<TeamInboxOption[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [busyMemberId, setBusyMemberId] = useState<string | null>(null);
  const [suspendTarget, setSuspendTarget] = useState<Teammate | null>(null);
  const [learnOpen, setLearnOpen] = useState(false);
  const learnRef = useRef<HTMLDivElement>(null);

  const [bannerDismissed, setBannerDismissed] = useState<boolean>(() => {
    if (typeof window === "undefined") return false;
    return localStorage.getItem(BANNER_DISMISSED_KEY) === "true";
  });

  // Reactive workspace / tenant ID subscription
  const lastActiveTenantId = useAuthStore(
    (state) => state.user?.lastActiveTenantId,
  );
  const [activeTenantId, setActiveTenantId] = useState<string>(() => {
    if (typeof window !== "undefined") {
      return (
        localStorage.getItem("activeWorkspaceId") || lastActiveTenantId || ""
      );
    }
    return lastActiveTenantId || "";
  });

  useEffect(() => {
    const syncWorkspace = () => {
      const storedId =
        localStorage.getItem("activeWorkspaceId") ||
        useAuthStore.getState().user?.lastActiveTenantId;
      if (storedId) {
        setActiveTenantId(storedId);
      }
    };
    window.addEventListener("workspace-changed", syncWorkspace);
    window.addEventListener("storage", syncWorkspace);
    return () => {
      window.removeEventListener("workspace-changed", syncWorkspace);
      window.removeEventListener("storage", syncWorkspace);
    };
  }, [lastActiveTenantId]);

  useEffect(() => {
    const handleOutside = (e: MouseEvent) => {
      if (learnRef.current && !learnRef.current.contains(e.target as Node)) {
        setLearnOpen(false);
      }
    };
    document.addEventListener("mousedown", handleOutside);
    return () => document.removeEventListener("mousedown", handleOutside);
  }, []);

  // Filter, Sort & Pagination States
  const [search, setSearch] = useState("");
  const [debouncedSearch, setDebouncedSearch] = useState("");
  const [statusFilter, setStatusFilter] = useState("Any");
  const [seatFilter, setSeatFilter] = useState("Any");
  const [inboxFilter, setInboxFilter] = useState("Any");
  const [copilotFilter, setCopilotFilter] = useState("Any");
  const [sortDir, setSortDir] = useState<"asc" | "desc">("asc");
  const [page, setPage] = useState(1);
  const [pageSize, setPageSize] = useState(10);
  const [selectedTeammateId, setSelectedTeammateId] = useState<string | null>(
    null,
  );
  const [importCsvOpen, setImportCsvOpen] = useState(false);
  const [invitedCount, setInvitedCount] = useState<number>(0);
  const [invitedRefreshKey, setInvitedRefreshKey] = useState(0);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setDebouncedSearch(search.trim());
    }, 250);
    return () => window.clearTimeout(timer);
  }, [search]);

  useEffect(() => {
    setPage(1);
  }, [
    activeTenantId,
    debouncedSearch,
    statusFilter,
    seatFilter,
    inboxFilter,
    copilotFilter,
    sortDir,
  ]);

  // Load Team Inboxes for Team Inbox filter
  useEffect(() => {
    if (!activeTenantId) return;
    let cancelled = false;
    membershipService
      .getTeamInboxes(activeTenantId)
      .then((list) => {
        if (!cancelled) setTeamInboxes(list);
      })
      .catch(() => {
        if (!cancelled) setTeamInboxes([]);
      });
    return () => {
      cancelled = true;
    };
  }, [activeTenantId]);

  // Keep Invited tab badge count up to date
  useEffect(() => {
    if (!activeTenantId || !canManageTeammates) return;
    let cancelled = false;
    membershipService
      .getPendingInvitations(activeTenantId)
      .then((list) => {
        if (!cancelled) setInvitedCount(list.length);
      })
      .catch(() => {
        // Ignore badge count errors for read-only users
      });
    return () => {
      cancelled = true;
    };
  }, [activeTenantId, canManageTeammates, invitedRefreshKey]);

  const loadTeammates = useCallback(async () => {
    if (!activeTenantId) return;
    try {
      setIsLoading(true);
      setLoadError(null);
      const data = await membershipService.getTeammatesPaged(activeTenantId, {
        query: debouncedSearch || undefined,
        status:
          statusFilter === "Active"
            ? "ACTIVE"
            : statusFilter === "Suspended"
              ? "SUSPENDED"
              : undefined,
        seatType:
          seatFilter === "Full"
            ? "FULL_SEAT"
            : seatFilter === "Lite"
              ? "LITE_SEAT"
              : undefined,
        copilotAccess: copilotFilter !== "Any" ? copilotFilter : undefined,
        teamInboxId: inboxFilter !== "Any" ? inboxFilter : undefined,
        sortBy: "name",
        sortDir,
        page,
        pageSize,
      });
      setTeammates(data.items ?? []);
      setTotalTeammates(data.total ?? 0);
      setActiveAgentCount(data.activeCount ?? 0);
      setSuspendedCount(data.suspendedCount ?? 0);
    } catch (err) {
      console.error(
        "Failed to fetch teammates for tenantId=",
        activeTenantId,
        err,
      );
      setTeammates([]);
      setLoadError(
        "Could not load teammates. Check the connection and try again.",
      );
    } finally {
      setIsLoading(false);
    }
  }, [
    activeTenantId,
    copilotFilter,
    debouncedSearch,
    inboxFilter,
    page,
    pageSize,
    seatFilter,
    sortDir,
    statusFilter,
  ]);

  useEffect(() => {
    void loadTeammates();
  }, [loadTeammates]);

  const hasActiveFilters =
    Boolean(debouncedSearch) ||
    statusFilter !== "Any" ||
    seatFilter !== "Any" ||
    inboxFilter !== "Any" ||
    copilotFilter !== "Any";

  const resetFilters = () => {
    setSearch("");
    setDebouncedSearch("");
    setStatusFilter("Any");
    setSeatFilter("Any");
    setInboxFilter("Any");
    setCopilotFilter("Any");
    setPage(1);
  };

  const agentQuota = plan.quotaLimit("MAX_AGENTS");
  const agentUsageSettled = !plan.loading && !isLoading;
  const planCheckError = plan.error;
  const agentUsageReady = agentUsageSettled && !planCheckError;
  const canInviteTeammate =
    agentUsageReady && plan.canAddWithinQuota("MAX_AGENTS", activeAgentCount);

  const handleInviteLimitReached = () => {
    if (planCheckError) {
      toast.error(planCheckError);
      void plan.refresh();
      return;
    }
    window.dispatchEvent(
      new CustomEvent(PLAN_UPGRADE_REQUIRED_EVENT, {
        detail: { requirementKey: "MAX_AGENTS" },
      }),
    );
  };

  const applyQuickUpdate = async (
    tm: Teammate,
    payload: {
      status?: "ACTIVE" | "SUSPENDED";
      copilotAccess?: "UNLIMITED_USAGE" | "OFF";
    },
    successMsg: string,
  ) => {
    try {
      setBusyMemberId(tm.id);
      const updated = await membershipService.quickUpdateTeammate(
        tm.id,
        payload,
      );
      setTeammates((prev) =>
        prev.map((row) => (row.id === updated.id ? updated : row)),
      );
      toast.success(successMsg);
      if (payload.status) {
        await loadTeammates();
      }
    } catch (err) {
      const fb = getActionErrorFeedback(err, "Failed to update teammate.");
      toast.error(fb.message);
    } finally {
      setBusyMemberId(null);
    }
  };

  const handleRequestStatusChange = (
    tm: Teammate,
    nextStatus: "ACTIVE" | "SUSPENDED",
  ) => {
    if (nextStatus === "SUSPENDED") {
      setSuspendTarget(tm);
      return;
    }
    void applyQuickUpdate(tm, { status: "ACTIVE" }, `Reactivated ${tm.name}.`);
  };

  const confirmSuspend = async () => {
    if (!suspendTarget) return;
    const target = suspendTarget;
    setSuspendTarget(null);
    await applyQuickUpdate(
      target,
      { status: "SUSPENDED" },
      `Suspended ${target.name}.`,
    );
  };

  const handleChangeCopilot = (
    tm: Teammate,
    nextValue: "UNLIMITED_USAGE" | "OFF",
  ) => {
    const label =
      COPILOT_OPTIONS.find((o) => o.value === nextValue)?.label || nextValue;
    void applyQuickUpdate(
      tm,
      { copilotAccess: nextValue },
      `Updated Copilot access for ${tm.name} to ${label}.`,
    );
  };

  const handleExportCSV = () => {
    if (!teammates || teammates.length === 0) return;
    const headers = [
      "ID",
      "Name",
      "Email",
      "Role",
      "Status",
      "Seat",
      "Copilot Access",
      "Permission Summary",
      "Teams",
      "Joined At",
    ];
    const rows = teammates.map((t) => [
      t.id,
      `"${(t.name || "").replace(/"/g, '""')}"`,
      `"${(t.email || "").replace(/"/g, '""')}"`,
      t.roleLabel || t.role,
      t.status,
      t.seatType,
      t.copilotAccess,
      `"${(t.permissionSummary || "").replace(/"/g, '""')}"`,
      `"${(t.teams || []).join("; ").replace(/"/g, '""')}"`,
      t.joinedAt || "",
    ]);

    const csvContent =
      "data:text/csv;charset=utf-8," +
      [headers.join(","), ...rows.map((e) => e.join(","))].join("\n");
    const encodedUri = encodeURI(csvContent);
    const link = document.createElement("a");
    link.setAttribute("href", encodedUri);
    link.setAttribute(
      "download",
      `teammates_export_${new Date().toISOString().slice(0, 10)}.csv`,
    );
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
  };

  const teamInboxOptions = useMemo(() => {
    const base: Array<{ value: string; label: string; header?: boolean }> = [
      { value: "Any", label: "Any" },
      { value: "NONE", label: "No team inbox" },
    ];
    if (teamInboxes.length > 0) {
      base.push({
        value: "__HEADER_INBOXES__",
        label: "Team inboxes",
        header: true,
      });
      teamInboxes.forEach((inbox) => {
        base.push({ value: inbox.id, label: inbox.name });
      });
    }
    return base;
  }, [teamInboxes]);

  const totalPages = Math.max(1, Math.ceil(totalTeammates / pageSize));
  const rangeStart = totalTeammates === 0 ? 0 : (page - 1) * pageSize + 1;
  const rangeEnd = Math.min(page * pageSize, totalTeammates);

  return (
    <div className="flex h-full flex-col overflow-hidden bg-[#090a0d]">
      {/* ── Header ─────────────────────────────────────────────────── */}
      <div className="relative z-30 flex h-[68px] shrink-0 items-center justify-between border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 backdrop-blur-md">
        <div className="flex items-center gap-3">
          <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-gradient-to-b from-white/10 to-white/5 text-white shadow-[inset_0_1px_1px_rgba(255,255,255,0.15)]">
            <SettingsIcon name="teammates" className="h-4.5 w-4.5 text-white" />
          </span>
          <div>
            <h1 className="text-lg font-bold tracking-tight text-white">
              Teammates
            </h1>
            <p className="hidden text-xs text-slate-400 sm:block">
              Manage teammates, permissions, roles, and workspace invitations
            </p>
          </div>
        </div>

        <div className="flex items-center gap-3">
          {/* Working Learn popover */}
          <div ref={learnRef} className="relative">
            <button
              type="button"
              onClick={() => setLearnOpen((o) => !o)}
              className="flex items-center gap-1.5 rounded-xl border border-white/10 bg-white/5 px-3.5 py-1.5 text-sm font-medium text-slate-300 transition hover:bg-white/8 hover:text-white"
            >
              <svg
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth={2}
                className="h-4 w-4"
              >
                <path d="M2 3h6a4 4 0 0 1 4 4v14a3 3 0 0 0-3-3H2z" />
                <path d="M22 3h-6a4 4 0 0 0-4 4v14a3 3 0 0 1 3-3h7z" />
              </svg>
              Learn
              <svg
                fill="none"
                viewBox="0 0 24 24"
                stroke="currentColor"
                className="h-3.5 w-3.5 text-slate-500"
              >
                <path
                  strokeLinecap="round"
                  strokeLinejoin="round"
                  strokeWidth={2.5}
                  d="M19 9l-7 7-7-7"
                />
              </svg>
            </button>

            {learnOpen && (
              <div className="absolute right-0 top-full z-50 mt-2 w-80 rounded-2xl border border-white/10 bg-[#12131a] p-4 shadow-2xl">
                <h4 className="text-xs font-bold uppercase tracking-wider text-slate-300">
                  Teammates Quick Guide
                </h4>
                <ul className="mt-2.5 space-y-2 text-xs leading-relaxed text-slate-400">
                  <li>
                    <strong className="text-slate-200">
                      Seats (Full vs Lite):
                    </strong>{" "}
                    Full seats unlock all assigned modules; Lite seats are for
                    view-only / light collaboration.
                  </li>
                  <li>
                    <strong className="text-slate-200">Status:</strong>{" "}
                    Suspending a teammate immediately revokes access and frees
                    an active plan seat.
                  </li>
                  <li>
                    <strong className="text-slate-200">Copilot Access:</strong>{" "}
                    Control Fin AI Copilot availability per teammate directly
                    from the table.
                  </li>
                </ul>
                {bannerDismissed && (
                  <button
                    type="button"
                    onClick={() => {
                      localStorage.removeItem(BANNER_DISMISSED_KEY);
                      setBannerDismissed(false);
                      setLearnOpen(false);
                    }}
                    className="mt-3 text-xs font-semibold text-orange-400 hover:text-orange-300"
                  >
                    Show onboarding banner again
                  </button>
                )}
              </div>
            )}
          </div>

          <NewTeammateDropdown
            canInvite={
              !agentUsageSettled || (!planCheckError && canInviteTeammate)
            }
            onLimitReached={handleInviteLimitReached}
            onImportCsv={() => setImportCsvOpen(true)}
            blockedLabel={planCheckError ? "Retry plan check" : undefined}
          />
        </div>
      </div>

      {/* ── Scrollable Body ──────────────────────────────────────── */}
      <div className="flex-1 overflow-y-auto">
        {loadError && (
          <div className="mx-6 mt-5 flex items-center justify-between gap-4 rounded-xl border border-rose-500/25 bg-rose-500/10 px-4 py-3">
            <p className="text-xs text-rose-200">{loadError}</p>
            <button
              type="button"
              onClick={() => void loadTeammates()}
              className="shrink-0 rounded-lg border border-rose-300/20 px-3 py-1.5 text-xs font-semibold text-rose-100 transition hover:bg-rose-300/10"
            >
              Try again
            </button>
          </div>
        )}

        {/* Dismissible Onboarding Banner */}
        {!bannerDismissed && (
          <div className="relative mx-6 mt-6 overflow-hidden rounded-2xl border border-white/5 bg-[#12131a]">
            <button
              type="button"
              aria-label="Dismiss banner"
              onClick={() => {
                localStorage.setItem(BANNER_DISMISSED_KEY, "true");
                setBannerDismissed(true);
              }}
              className="absolute right-3.5 top-3.5 z-10 rounded-lg p-1.5 text-slate-500 transition hover:bg-white/10 hover:text-slate-200"
            >
              <svg
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth={2}
                className="h-4 w-4"
              >
                <path
                  strokeLinecap="round"
                  strokeLinejoin="round"
                  d="M6 18L18 6M6 6l12 12"
                />
              </svg>
            </button>

            <div className="flex flex-col gap-4 p-7 lg:max-w-[56%]">
              <div>
                <h2 className="text-lg font-bold text-white">
                  Invite your teammates to NexusHub
                </h2>
                <p className="mt-1.5 text-sm leading-relaxed text-slate-400">
                  You can add them one by one or upload many with a CSV file.
                  You&apos;ll also be able to set up their permissions and
                  roles.
                </p>
              </div>
              <button
                type="button"
                id="add-new-teammates-banner-btn"
                onClick={() => {
                  if (
                    agentUsageSettled &&
                    (!canInviteTeammate || planCheckError)
                  ) {
                    handleInviteLimitReached();
                    return;
                  }
                  router.push("/dashboard/settings/teammates/invite");
                }}
                className="inline-flex items-center gap-2 self-start rounded-xl border border-white/10 bg-white/8 px-4 py-2 text-sm font-semibold text-white transition hover:bg-white/12"
              >
                <svg
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  strokeWidth={2.5}
                  className="h-4 w-4"
                >
                  <line x1="12" y1="5" x2="12" y2="19" />
                  <line x1="5" y1="12" x2="19" y2="12" />
                </svg>
                <span>
                  {agentUsageSettled && planCheckError
                    ? "Retry plan check"
                    : "Add new teammates"}
                </span>
                {agentUsageReady && !canInviteTeammate && !planCheckError && (
                  <LockOutlined className="text-xs text-slate-400" />
                )}
              </button>
            </div>

            {/* Decorative illustration */}
            <div className="pointer-events-none absolute bottom-0 right-0 hidden h-full w-[44%] items-end justify-center overflow-hidden lg:flex">
              <div className="relative mb-0 flex h-[140px] w-full items-end justify-center">
                <div className="absolute bottom-0 right-6 flex h-[130px] w-[220px] flex-col items-start justify-end rounded-t-2xl bg-gradient-to-br from-[#2563eb] to-[#1d4ed8] p-5">
                  <div className="mb-4 flex items-center gap-1.5">
                    <span className="h-3 w-3 rounded-full bg-white/90" />
                    <span className="h-3 w-3 rounded-full bg-white/60" />
                    <span className="h-3 w-3 rounded-full bg-white/30" />
                  </div>
                  <p className="text-[18px] font-bold leading-tight text-white">
                    Hello, there!
                    <br />
                    How can we help?
                  </p>
                </div>
                <div className="absolute right-8 top-4 flex -space-x-2">
                  {(["#e879f9", "#fb923c", "#34d399"] as const).map(
                    (color, i) => (
                      <div
                        key={color}
                        className="flex h-9 w-9 items-center justify-center rounded-full border-2 border-[#12131a] text-xs font-bold text-white shadow-lg"
                        style={{ backgroundColor: color }}
                      >
                        {["A", "B", "C"][i]}
                      </div>
                    ),
                  )}
                </div>
              </div>
            </div>
          </div>
        )}

        {/* Seat Quota Summary Bar */}
        <div className="mx-6 mt-5 flex flex-wrap items-center justify-between gap-3 rounded-xl border border-white/5 bg-[#12131a]/80 px-4 py-2.5 text-xs">
          <div className="flex flex-wrap items-center gap-4">
            <div className="flex items-center gap-2 text-slate-300">
              <span className="h-2 w-2 rounded-full bg-emerald-400" />
              <span>
                <strong className="text-white">{activeAgentCount}</strong>
                {agentQuota !== null ? ` / ${agentQuota}` : ""} active seat
                {activeAgentCount !== 1 ? "s" : ""} used
              </span>
            </div>
            {suspendedCount > 0 && (
              <div className="flex items-center gap-1.5 text-amber-300/90">
                <span className="h-2 w-2 rounded-full bg-amber-400" />
                <span>{suspendedCount} suspended</span>
              </div>
            )}
          </div>
          {agentQuota !== null && (
            <button
              type="button"
              onClick={() =>
                window.dispatchEvent(
                  new CustomEvent(PLAN_UPGRADE_REQUIRED_EVENT, {
                    detail: { requirementKey: "MAX_AGENTS" },
                  }),
                )
              }
              className="inline-flex items-center gap-1.5 text-xs font-semibold text-orange-400 transition hover:text-orange-300 cursor-pointer"
            >
              {!canInviteTeammate && <LockOutlined className="text-[11px]" />}
              <span>Manage plan seats →</span>
            </button>
          )}
        </div>

        {/* Sub-Tabs (SCIM removed) */}
        <div className="mx-6 mt-5 flex border-b border-white/5">
          {TEAMMATES_TABS.map((tab) => {
            const isActive = activeTab === tab.id;
            return (
              <button
                key={tab.id}
                type="button"
                onClick={() => setActiveTab(tab.id)}
                className={[
                  "relative flex cursor-pointer items-center gap-1.5 px-4 pb-3 pt-1 text-sm font-medium transition",
                  isActive
                    ? "text-white"
                    : "text-slate-400 hover:text-slate-200",
                ].join(" ")}
              >
                <span>{tab.label}</span>
                {tab.id === "invited" && invitedCount > 0 && (
                  <span
                    className={`rounded-full px-1.5 py-0.5 text-[10px] font-bold transition ${
                      isActive
                        ? "bg-orange-500/20 text-orange-300"
                        : "bg-white/10 text-slate-300"
                    }`}
                  >
                    {invitedCount}
                  </span>
                )}
                {isActive && (
                  <span className="absolute bottom-0 left-0 right-0 h-[2px] rounded-full bg-orange-500" />
                )}
              </button>
            );
          })}
        </div>

        {activeTab === "invited" && (
          <div className="mx-6 mb-6">
            <InvitedTab
              onCountChange={setInvitedCount}
              refreshKey={invitedRefreshKey}
            />
          </div>
        )}

        {activeTab === "roles" && (
          <div className="mx-6 mb-6 mt-4">
            <RolesTab />
          </div>
        )}

        {activeTab === "teammates" && (
          <>
            {/* Filter Row (Alias removed, real Status & Team Inbox filters) */}
            <div className="mx-6 mt-4 flex flex-wrap items-center gap-2">
              <div className="relative">
                <span className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-500">
                  <svg
                    fill="none"
                    viewBox="0 0 24 24"
                    stroke="currentColor"
                    className="h-4 w-4"
                  >
                    <path
                      strokeLinecap="round"
                      strokeLinejoin="round"
                      strokeWidth={2}
                      d="M21 21l-6-6m2-5a7 7 0 11-14 0 7 7 0 0114 0z"
                    />
                  </svg>
                </span>
                <input
                  type="text"
                  id="search-teammates"
                  placeholder="Search teammates"
                  value={search}
                  onChange={(e) => setSearch(e.target.value)}
                  className="h-9 w-52 rounded-xl border border-white/8 bg-white/5 pl-9 pr-4 text-sm text-white outline-none placeholder:text-slate-500 transition focus:border-orange-500/40 focus:ring-1 focus:ring-orange-500/20"
                />
              </div>

              <FilterDropdown
                label="Status"
                value={statusFilter}
                onChange={setStatusFilter}
                options={[
                  { value: "Any", label: "Any" },
                  { value: "Active", label: "Active" },
                  { value: "Suspended", label: "Suspended" },
                ]}
              />

              <FilterDropdown
                label="Seat"
                value={seatFilter}
                onChange={setSeatFilter}
                options={[
                  { value: "Any", label: "Any" },
                  { value: "Full", label: "Full" },
                  { value: "Lite", label: "Lite" },
                ]}
              />

              <FilterDropdown
                label="Team inbox"
                value={inboxFilter}
                onChange={setInboxFilter}
                options={teamInboxOptions}
              />

              <FilterDropdown
                label="Copilot access"
                value={copilotFilter}
                onChange={setCopilotFilter}
                options={[
                  { value: "Any", label: "Any" },
                  { value: "Unlimited", label: "Unlimited" },
                  { value: "Off", label: "Off" },
                ]}
              />

              {hasActiveFilters && (
                <button
                  type="button"
                  onClick={resetFilters}
                  className="rounded-xl px-2.5 py-1.5 text-xs font-medium text-slate-400 transition hover:bg-white/5 hover:text-white"
                >
                  Clear filters
                </button>
              )}
            </div>

            {/* Table */}
            <div className="mx-6 mb-6 mt-4">
              <div className="mb-3 flex items-center justify-between gap-3">
                <div className="flex items-center gap-3">
                  <span className="text-sm font-bold text-white">
                    {totalTeammates} teammate{totalTeammates !== 1 ? "s" : ""}
                  </span>
                  <button
                    type="button"
                    onClick={handleExportCSV}
                    disabled={teammates.length === 0}
                    className="flex items-center gap-1.5 rounded-xl border border-white/8 bg-white/5 px-3 py-1 text-xs font-medium text-slate-400 transition hover:bg-white/8 hover:text-white disabled:opacity-40"
                  >
                    <svg
                      fill="none"
                      viewBox="0 0 24 24"
                      stroke="currentColor"
                      className="h-3.5 w-3.5"
                    >
                      <path
                        strokeLinecap="round"
                        strokeLinejoin="round"
                        strokeWidth={2}
                        d="M4 16v1a3 3 0 0 0 3 3h10a3 3 0 0 0 3-3v-1m-4-4l-4 4m0 0l-4-4m4 4V4"
                      />
                    </svg>
                    Export CSV
                  </button>
                </div>

                <div className="flex items-center gap-2 text-xs text-slate-400">
                  <span>Rows:</span>
                  <select
                    value={pageSize}
                    onChange={(e) => {
                      setPageSize(Number(e.target.value));
                      setPage(1);
                    }}
                    className="rounded-lg border border-white/10 bg-[#12131a] px-2 py-1 text-xs text-slate-200 outline-none"
                  >
                    <option value={10}>10</option>
                    <option value={20}>20</option>
                    <option value={50}>50</option>
                  </select>
                </div>
              </div>

              <div className="overflow-visible rounded-xl border border-white/5 bg-[#0e0f15]">
                <table className="w-full text-left">
                  <thead>
                    <tr className="border-b border-white/5 bg-[#12131a]">
                      {TABLE_COLUMNS.map((col) => (
                        <th
                          key={col.key}
                          className="whitespace-nowrap px-4 py-3 text-[11px] font-semibold uppercase tracking-[0.12em] text-slate-500"
                        >
                          {col.sortable ? (
                            <button
                              type="button"
                              onClick={() =>
                                setSortDir((d) =>
                                  d === "asc" ? "desc" : "asc",
                                )
                              }
                              className="inline-flex cursor-pointer items-center gap-1.5 text-slate-400 transition hover:text-white"
                            >
                              <span>{col.label}</span>
                              <span className="text-[10px] text-orange-400">
                                {sortDir === "asc" ? "↑" : "↓"}
                              </span>
                            </button>
                          ) : (
                            <span className="inline-flex items-center gap-1.5">
                              <span>{col.label}</span>
                              {col.hint && (
                                <span
                                  title={col.hint}
                                  className="flex h-3.5 w-3.5 cursor-help items-center justify-center rounded-full border border-slate-700 text-[9px] text-slate-400"
                                >
                                  ?
                                </span>
                              )}
                            </span>
                          )}
                        </th>
                      ))}
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-white/4">
                    {isLoading ? (
                      <tr>
                        <td
                          colSpan={TABLE_COLUMNS.length}
                          className="px-4 py-12 text-center text-sm text-slate-400"
                        >
                          <div className="flex items-center justify-center gap-2">
                            <div className="h-4 w-4 animate-spin rounded-full border-2 border-orange-500 border-t-transparent" />
                            <span>Loading teammates from workspace...</span>
                          </div>
                        </td>
                      </tr>
                    ) : teammates.length === 0 ? (
                      <tr>
                        <td
                          colSpan={TABLE_COLUMNS.length}
                          className="px-4 py-12 text-center text-sm text-slate-500"
                        >
                          {hasActiveFilters
                            ? "No teammates match the selected filters."
                            : "No teammates found."}
                        </td>
                      </tr>
                    ) : (
                      teammates.map((tm) => (
                        <TeammateRow
                          key={tm.id}
                          tm={tm}
                          canManage={canManageTeammates}
                          isSelf={Boolean(
                            currentUserId && tm.userId === currentUserId,
                          )}
                          busy={busyMemberId === tm.id}
                          onSelect={(target) => setSelectedTeammateId(target.id)}
                          onRequestStatusChange={handleRequestStatusChange}
                          onChangeCopilot={handleChangeCopilot}
                        />
                      ))
                    )}
                  </tbody>
                </table>

                {/* Server-side Pagination Footer */}
                {totalTeammates > 0 && (
                  <div className="flex items-center justify-between border-t border-white/5 bg-[#12131a]/60 px-4 py-2.5 text-xs text-slate-400">
                    <span>
                      Showing{" "}
                      <strong className="text-slate-200">{rangeStart}</strong>–
                      <strong className="text-slate-200">{rangeEnd}</strong> of{" "}
                      <strong className="text-slate-200">
                        {totalTeammates}
                      </strong>
                    </span>
                    <div className="flex items-center gap-1.5">
                      <button
                        type="button"
                        disabled={page <= 1}
                        onClick={() => setPage((p) => Math.max(1, p - 1))}
                        className="rounded-lg border border-white/10 bg-white/5 px-2.5 py-1 font-medium text-slate-300 transition hover:bg-white/10 hover:text-white disabled:opacity-40"
                      >
                        Previous
                      </button>
                      <span className="px-2 text-slate-300">
                        Page {page} / {totalPages}
                      </span>
                      <button
                        type="button"
                        disabled={page >= totalPages}
                        onClick={() =>
                          setPage((p) => Math.min(totalPages, p + 1))
                        }
                        className="rounded-lg border border-white/10 bg-white/5 px-2.5 py-1 font-medium text-slate-300 transition hover:bg-white/10 hover:text-white disabled:opacity-40"
                      >
                        Next
                      </button>
                    </div>
                  </div>
                )}
              </div>
            </div>
          </>
        )}
      </div>

      {/* Teammate Detail & Permissions Drawer */}
      <TeammateDetailDrawer
        teammate={
          selectedTeammateId
            ? teammates.find((t) => t.id === selectedTeammateId) ?? null
            : null
        }
        tenantId={activeTenantId}
        canManage={canManageTeammates}
        isSelf={Boolean(
          selectedTeammateId &&
            currentUserId &&
            teammates.find((t) => t.id === selectedTeammateId)?.userId ===
              currentUserId,
        )}
        teamInboxes={teamInboxes}
        onClose={() => setSelectedTeammateId(null)}
        onUpdated={async () => {
          await loadTeammates();
        }}
        onRemoved={async () => {
          setSelectedTeammateId(null);
          await loadTeammates();
        }}
      />

      {/* Import Teammates CSV Modal */}
      <ImportTeammatesCsvModal
        isOpen={importCsvOpen}
        tenantId={activeTenantId}
        onClose={() => setImportCsvOpen(false)}
        onSuccess={() => {
          setInvitedRefreshKey((k) => k + 1);
          setActiveTab("invited");
        }}
      />

      {/* Confirm Suspend Teammate Modal */}
      <ConfirmModal
        isOpen={!!suspendTarget}
        title="Suspend teammate?"
        description={`Are you sure you want to suspend "${suspendTarget?.name || "this teammate"}"? They will immediately lose access to this workspace and their active seat will be freed.`}
        confirmText="Suspend Teammate"
        cancelText="Cancel"
        variant="danger"
        isLoading={busyMemberId === suspendTarget?.id}
        onConfirm={confirmSuspend}
        onClose={() => setSuspendTarget(null)}
      />
    </div>
  );
}
