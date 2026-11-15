"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { TEAMMATES_TABS } from "./teammates.types";
import { StatusBadge } from "./status-badge";
import { NewTeammateDropdown } from "./new-teammate-dropdown";
import { membershipService, Teammate } from "@/services/membership.service";
import { useAuthStore } from "@/stores/auth-store";
import { InvitedTab } from "./invited-tab";
import { RolesTab } from "./roles-tab";
import { Avatar } from "@/components/ui/avatar";
import { SettingsIcon } from "../ui/settings-icon";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";
import { toast } from "@/components/ui/toast";

const TABLE_COLUMNS = [
  { key: "name", label: "Name", hint: false, sortable: true },
  { key: "status", label: "Status", hint: false, sortable: false },
  { key: "seat", label: "Seat", hint: true, sortable: false },
  { key: "copilot", label: "Copilot access", hint: true, sortable: false },
  { key: "permission", label: "Permission", hint: false, sortable: false },
  { key: "teams", label: "Teams", hint: false, sortable: false },
  { key: "alias", label: "Alias", hint: true, sortable: false },
] as const;

function TeammateRow({ tm }: { tm: Teammate }) {
  const seatDisplay = tm.seatType === "FULL_SEAT" ? "FULL" : tm.seatType === "LITE_SEAT" ? "LITE" : "-";
  const statusDisplay = tm.status === "ACTIVE" ? "Active" : "Inactive";

  return (
    <tr className="group hover:bg-white/[0.025] transition">
      {/* Name + Email + Avatar */}
      <td className="px-4 py-3.5">
        <div className="flex items-center gap-3">
          <div className="relative shrink-0">
            <Avatar src={tm.avatarUrl} name={tm.name} seed={tm.userId || tm.id} size={36} className="border border-white/10" />
            <span
              className={[
                "absolute -bottom-0.5 -right-0.5 h-2.5 w-2.5 rounded-full border-2 border-[#0e0f15]",
                tm.status === "ACTIVE" ? "bg-emerald-400" : "bg-slate-600",
              ].join(" ")}
            />
          </div>
          <div className="min-w-0">
            <div className="text-sm font-semibold text-white">{tm.name || "Teammate"}</div>
            <div className="truncate text-xs text-slate-400">{tm.email}</div>
          </div>
        </div>
      </td>

      <td className="px-4 py-3.5">
        <StatusBadge status={statusDisplay} />
      </td>

      <td className="px-4 py-3.5">
        <span className="rounded bg-white/5 px-2 py-0.5 text-xs font-bold uppercase tracking-wider text-slate-300">
          {seatDisplay}
        </span>
      </td>

      <td className="px-4 py-3.5">
        <button type="button" className="flex items-center gap-1.5 text-sm text-slate-300 hover:text-white transition font-medium">
          {tm.copilotAccess || "Unlimited"}
          <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-3.5 w-3.5 text-slate-500">
            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M19 9l-7 7-7-7" />
          </svg>
        </button>
      </td>

      <td className="px-4 py-3.5">
        <span className="text-sm text-slate-300">{tm.permissionSummary || (tm.role === "OWNER" ? "Complete Access" : "Limited Access")}</span>
      </td>

      <td className="px-4 py-3.5">
        <span className="text-sm text-slate-500">{tm.teams && tm.teams.length > 0 ? tm.teams.join(", ") : "-"}</span>
      </td>

      <td className="px-4 py-3.5">
        <span className="text-sm text-slate-500">{tm.alias || "-"}</span>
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

  const displayLabel = value === "Any" ? `${label} is Any` : `${label} is ${value}`;

  return (
    <div ref={ref} className="relative">
      <button
        type="button"
        onClick={() => setOpen((o) => !o)}
        className={`flex items-center gap-1.5 rounded-xl border px-3 py-1.5 text-xs font-medium transition ${value !== "Any"
          ? "border-orange-500/40 bg-orange-500/10 text-orange-300"
          : "border-white/10 bg-white/5 text-slate-300 hover:bg-white/10 hover:text-white"
          }`}
      >
        <span>{displayLabel}</span>
        <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-3.5 w-3.5 text-slate-500">
          <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M19 9l-7 7-7-7" />
        </svg>
      </button>

      {open && (
        <div className="absolute left-0 top-full z-50 mt-1.5 min-w-[160px] rounded-xl border border-white/10 bg-[#12131a] p-1.5 shadow-2xl backdrop-blur-xl">
          {options.map((opt, idx) => {
            if (opt.header) {
              return (
                <div key={idx} className="px-2.5 py-1 text-[11px] font-bold uppercase tracking-wider text-slate-500">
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
                className={`flex w-full items-center justify-between rounded-lg px-2.5 py-1.5 text-xs font-medium transition ${isSelected
                  ? "bg-white/10 text-white"
                  : "text-slate-300 hover:bg-white/5 hover:text-white"
                  }`}
              >
                <span>{opt.label}</span>
                {isSelected && <span className="font-bold text-orange-400">✓</span>}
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
  const [activeTab, setActiveTab] = useState("teammates");
  const [teammates, setTeammates] = useState<Teammate[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [activeAgentCount, setActiveAgentCount] = useState(0);
  const [isLoadingAgentUsage, setIsLoadingAgentUsage] = useState(true);
  const [agentUsageError, setAgentUsageError] = useState<string | null>(null);
  const [agentUsageRefreshKey, setAgentUsageRefreshKey] = useState(0);

  // Reactive workspace / tenant ID subscription
  const lastActiveTenantId = useAuthStore((state) => state.user?.lastActiveTenantId);
  const [activeTenantId, setActiveTenantId] = useState<string>(() => {
    if (typeof window !== "undefined") {
      return localStorage.getItem("activeWorkspaceId") || lastActiveTenantId || "TE0000000002";
    }
    return lastActiveTenantId || "TE0000000002";
  });

  // Automatically update activeTenantId when user switches Workspace
  useEffect(() => {
    const syncWorkspace = () => {
      const storedId = localStorage.getItem("activeWorkspaceId") || useAuthStore.getState().user?.lastActiveTenantId;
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

  // Filter States
  const [search, setSearch] = useState("");
  const [statusFilter, setStatusFilter] = useState("Any");
  const [seatFilter, setSeatFilter] = useState("Any");
  const [inboxFilter, setInboxFilter] = useState("Any");
  const [copilotFilter, setCopilotFilter] = useState("Any");
  const [aliasFilter, setAliasFilter] = useState("Any");

  const loadTeammates = useCallback(async () => {
    if (!activeTenantId) return;
    try {
      setIsLoading(true);
      setLoadError(null);
      const params: Record<string, string> = {};
      if (search.trim()) params.query = search.trim();
      if (statusFilter === "Active") params.status = "ACTIVE";
      if (seatFilter === "Full") params.seatType = "FULL_SEAT";
      if (seatFilter === "Lite") params.seatType = "LITE_SEAT";
      if (copilotFilter !== "Any") params.copilotAccess = copilotFilter;
      if (aliasFilter !== "Any") params.alias = aliasFilter;

      const data = await membershipService.getTeammates(activeTenantId, params);
      if (Array.isArray(data)) {
        setTeammates(data);
      } else {
        setTeammates([]);
      }
    } catch (err) {
      console.error("Failed to fetch teammates for tenantId=", activeTenantId, err);
      setTeammates([]);
      setLoadError("Could not load teammates. Check the connection and try again.");
    } finally {
      setIsLoading(false);
    }
  }, [activeTenantId, aliasFilter, copilotFilter, search, seatFilter, statusFilter]);

  useEffect(() => {
    void (async () => {
      await loadTeammates();
    })();
  }, [loadTeammates]);

  useEffect(() => {
    let cancelled = false;
    const timer = window.setTimeout(() => {
      if (!activeTenantId) {
        setIsLoadingAgentUsage(false);
        return;
      }
      setIsLoadingAgentUsage(true);
      setAgentUsageError(null);
      membershipService
        .getTeammates(activeTenantId, { status: "ACTIVE", limit: 10000 })
        .then((members) => {
          if (!cancelled) setActiveAgentCount(Array.isArray(members) ? members.length : 0);
        })
        .catch((error) => {
          console.error("Failed to load active teammate usage", error);
          if (!cancelled) {
            setAgentUsageError("Active teammate usage could not be loaded.");
            toast.error("Could not check the teammate limit.");
          }
        })
        .finally(() => {
          if (!cancelled) setIsLoadingAgentUsage(false);
        });
    }, 0);
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [activeTenantId, agentUsageRefreshKey]);

  const agentUsageSettled = !plan.loading && !isLoadingAgentUsage;
  const planCheckError = plan.error || agentUsageError;
  const agentUsageReady = agentUsageSettled && !planCheckError;
  const canInviteTeammate = agentUsageReady
    && plan.canAddWithinQuota("MAX_AGENTS", activeAgentCount);
  const handleInviteLimitReached = () => {
    if (planCheckError) {
      toast.error(planCheckError);
      if (plan.error) void plan.refresh();
      if (agentUsageError) setAgentUsageRefreshKey((current) => current + 1);
      return;
    }
    toast.info("Your active teammate limit has been reached. Review your plan to invite more people.");
    router.push("/dashboard/settings?tab=subscription");
  };

  const handleExportCSV = () => {
    if (!teammates || teammates.length === 0) return;
    const headers = ["ID", "Name", "Email", "Role", "Status", "Seat", "Copilot Access", "Permission Summary", "Joined At"];
    const rows = teammates.map((t) => [
      t.id,
      `"${t.name || ""}"`,
      `"${t.email || ""}"`,
      t.role,
      t.status,
      t.seatType,
      t.copilotAccess,
      `"${t.permissionSummary || ""}"`,
      t.joinedAt || "",
    ]);

    const csvContent = "data:text/csv;charset=utf-8," + [headers.join(","), ...rows.map((e) => e.join(","))].join("\n");
    const encodedUri = encodeURI(csvContent);
    const link = document.createElement("a");
    link.setAttribute("href", encodedUri);
    link.setAttribute("download", `teammates_export_${new Date().toISOString().slice(0, 10)}.csv`);
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
  };

  return (
    <div className="flex h-full flex-col overflow-hidden bg-[#090a0d]">
      {/* ── Header ─────────────────────────────────────────────────── */}
      <div className="flex h-[68px] shrink-0 items-center justify-between border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 backdrop-blur-md">
        <div className="flex items-center gap-3">
          <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-gradient-to-b from-white/10 to-white/5 text-white shadow-[inset_0_1px_1px_rgba(255,255,255,0.15)]">
            <SettingsIcon name="teammates" className="h-4.5 w-4.5 text-white" />
          </span>
          <div>
            <h1 className="text-lg font-bold tracking-tight text-white">Teammates</h1>
            <p className="text-xs text-slate-400 hidden sm:block">Manage teammates, permissions, roles, and workspace invitations</p>
          </div>
        </div>

        <div className="flex items-center gap-3">
          <button
            type="button"
            className="flex items-center gap-1.5 rounded-xl border border-white/10 bg-white/5 px-3.5 py-1.5 text-sm font-medium text-slate-300 hover:bg-white/8 hover:text-white transition"
          >
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} className="h-4 w-4">
              <path d="M2 3h6a4 4 0 0 1 4 4v14a3 3 0 0 0-3-3H2z" />
              <path d="M22 3h-6a4 4 0 0 0-4 4v14a3 3 0 0 1 3-3h7z" />
            </svg>
            Learn
            <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-3.5 w-3.5 text-slate-500">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M19 9l-7 7-7-7" />
            </svg>
          </button>
          <NewTeammateDropdown
            canInvite={!agentUsageSettled || (!planCheckError && canInviteTeammate)}
            onLimitReached={handleInviteLimitReached}
            blockedLabel={planCheckError ? "Retry plan check" : "View plans"}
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

        {/* Onboarding Banner */}
        <div className="relative mx-6 mt-6 overflow-hidden rounded-2xl border border-white/5 bg-[#12131a]">
          <div className="flex flex-col gap-4 p-7 lg:max-w-[56%]">
            <div>
              <h2 className="text-lg font-bold text-white">Invite your teammates to NexusHub</h2>
              <p className="mt-1.5 text-sm leading-relaxed text-slate-400">
                You can add them one by one or upload many with a CSV file. You&apos;ll also be able to set up their permissions and roles.
              </p>
            </div>
            <button
              type="button"
              id="add-new-teammates-banner-btn"
              onClick={() => {
                if (agentUsageSettled && (!canInviteTeammate || planCheckError)) {
                  handleInviteLimitReached();
                  return;
                }
                router.push("/dashboard/settings/teammates/invite");
              }}
              className="inline-flex items-center gap-2 self-start rounded-xl border border-white/10 bg-white/8 px-4 py-2 text-sm font-semibold text-white hover:bg-white/12 transition"
            >
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2.5} className="h-4 w-4">
                <line x1="12" y1="5" x2="12" y2="19" />
                <line x1="5" y1="12" x2="19" y2="12" />
              </svg>
              {agentUsageSettled && planCheckError
                ? "Retry plan check"
                : agentUsageReady && !canInviteTeammate
                  ? "View plans"
                  : "Add new teammates"}
            </button>
          </div>

          {/* Decorative illustration */}
          <div className="absolute bottom-0 right-0 hidden h-full w-[44%] items-end justify-center overflow-hidden lg:flex">
            <div className="relative mb-0 flex h-[140px] w-full items-end justify-center">
              <div className="absolute bottom-0 right-6 flex h-[130px] w-[220px] flex-col items-start justify-end rounded-t-2xl bg-gradient-to-br from-[#2563eb] to-[#1d4ed8] p-5">
                <div className="mb-4 flex items-center gap-1.5">
                  <span className="h-3 w-3 rounded-full bg-white/90" />
                  <span className="h-3 w-3 rounded-full bg-white/60" />
                  <span className="h-3 w-3 rounded-full bg-white/30" />
                </div>
                <p className="text-[18px] font-bold leading-tight text-white">
                  Hello, there!<br />How can we help?
                </p>
              </div>
              <div className="absolute right-8 top-4 flex -space-x-2">
                {(["#e879f9", "#fb923c", "#34d399"] as const).map((color, i) => (
                  <div
                    key={color}
                    className="flex h-9 w-9 items-center justify-center rounded-full border-2 border-[#12131a] text-xs font-bold text-white shadow-lg"
                    style={{ backgroundColor: color }}
                  >
                    {["A", "B", "C"][i]}
                  </div>
                ))}
              </div>
            </div>
          </div>
        </div>

        {/* Sub-Tabs */}
        <div className="mx-6 mt-5 flex border-b border-white/5">
          {TEAMMATES_TABS.map((tab) => (
            <button
              key={tab.id}
              type="button"
              onClick={() => setActiveTab(tab.id)}
              className={[
                "relative px-4 pb-3 pt-1 text-sm font-medium transition",
                activeTab === tab.id ? "text-orange-400" : "text-slate-400 hover:text-white",
              ].join(" ")}
            >
              {tab.label}
              {activeTab === tab.id && (
                <span className="absolute bottom-0 left-0 right-0 h-[2px] rounded-full bg-orange-500" />
              )}
            </button>
          ))}
        </div>

        {(activeTab === "invited" || activeTab === "Invited") && (
          <div className="mx-6 mb-6">
            <InvitedTab />
          </div>
        )}

        {(activeTab === "roles" || activeTab === "Roles") && (
          <div className="mx-6 mb-6 mt-4">
            <RolesTab />
          </div>
        )}

        {(activeTab === "scim" || activeTab === "SCIM Provisioning") && (
          <div className="mx-6 mb-6 mt-4 rounded-xl border border-white/5 bg-[#12131a] p-4 text-xs text-slate-400">
            <div className="flex items-center gap-2 text-slate-300">
              <span className="flex h-5 w-5 items-center justify-center rounded-full bg-blue-500/20 text-blue-400 font-bold text-[10px]">i</span>
              <span>To manage SCIM groups, enable SCIM and exclude your account in provisioning settings.</span>
            </div>
          </div>
        )}

        {(activeTab === "logs" || activeTab === "Activity logs") && (
          <div className="mx-6 mb-6 mt-4 flex h-64 flex-col items-center justify-center text-xs text-slate-400">
            <span>No activity logs recorded for this period</span>
          </div>
        )}

        {(activeTab === "teammates" || activeTab === "Teammates") && (
          <>
            {/* Filter Row with Intercom Options */}
            <div className="mx-6 mt-4 flex flex-wrap items-center gap-2">
              {/* Search Input */}
              <div className="relative">
                <span className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-500">
                  <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-4 w-4">
                    <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M21 21l-6-6m2-5a7 7 0 11-14 0 7 7 0 0114 0z" />
                  </svg>
                </span>
                <input
                  type="text"
                  id="search-teammates"
                  placeholder="Search teammates"
                  value={search}
                  onChange={(e) => setSearch(e.target.value)}
                  className="h-9 w-44 rounded-xl border border-white/8 bg-white/5 pl-9 pr-4 text-sm text-white outline-none placeholder:text-slate-500 transition focus:border-orange-500/40 focus:ring-1 focus:ring-orange-500/20"
                />
              </div>

              {/* Filter 1: Status */}
              <FilterDropdown
                label="Status"
                value={statusFilter}
                onChange={setStatusFilter}
                options={[
                  { value: "Any", label: "Any" },
                  { value: "__HEADER_STATUS__", label: "Status", header: true },
                  { value: "Active", label: "Active" },
                  { value: "Away", label: "Away" },
                  { value: "Away & reassigning", label: "Away & reassigning" },
                ]}
              />

              {/* Filter 2: Seat */}
              <FilterDropdown
                label="Seat"
                value={seatFilter}
                onChange={setSeatFilter}
                options={[
                  { value: "Any", label: "Any" },
                  { value: "__HEADER_SEATS__", label: "Seats", header: true },
                  { value: "Lite", label: "Lite" },
                  { value: "Full", label: "Full" },
                ]}
              />

              {/* Filter 3: Team Inbox */}
              <FilterDropdown
                label="Team inbox"
                value={inboxFilter}
                onChange={setInboxFilter}
                options={[
                  { value: "Any", label: "Any" },
                  { value: "No team inbox", label: "No team inbox" },
                  { value: "Team inboxes", label: "Team inboxes" },
                ]}
              />

              {/* Filter 4: Copilot Access */}
              <FilterDropdown
                label="Copilot access"
                value={copilotFilter}
                onChange={setCopilotFilter}
                options={[
                  { value: "Any", label: "Any" },
                  { value: "Unlimited", label: "Unlimited" },
                  { value: "Included", label: "Included" },
                  { value: "Off", label: "Off" },
                ]}
              />

              {/* Filter 5: Alias */}
              <FilterDropdown
                label="Alias"
                value={aliasFilter}
                onChange={setAliasFilter}
                options={[
                  { value: "Any", label: "Any" },
                  { value: "Off", label: "Off" },
                  { value: "On", label: "On" },
                ]}
              />
            </div>

            {/* Table */}
            <div className="mx-6 mb-6 mt-4">
              <div className="mb-3 flex items-center gap-3">
                <span className="text-sm font-bold text-white">
                  {teammates.length} teammate{teammates.length !== 1 ? "s" : ""}
                </span>
                <button
                  type="button"
                  onClick={handleExportCSV}
                  className="flex items-center gap-1.5 rounded-xl border border-white/8 bg-white/5 px-3 py-1 text-xs font-medium text-slate-400 hover:bg-white/8 hover:text-white transition"
                >
                  <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-3.5 w-3.5">
                    <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M4 16v1a3 3 0 0 0 3 3h10a3 3 0 0 0 3-3v-1m-4-4l-4 4m0 0l-4-4m4 4V4" />
                  </svg>
                  Export CSV
                </button>
              </div>

              <div className="overflow-hidden rounded-t-xl border border-white/5 bg-[#0e0f15]">
                <table className="w-full text-left">
                  <thead>
                    <tr className="border-b border-white/5 bg-[#12131a]">
                      {TABLE_COLUMNS.map((col) => (
                        <th key={col.key} className="whitespace-nowrap px-4 py-3 text-[11px] font-semibold uppercase tracking-[0.12em] text-slate-500">
                          <span className="flex items-center gap-1">
                            {col.label}
                            {col.hint && (
                              <span className="flex h-3.5 w-3.5 items-center justify-center rounded-full border border-slate-700 text-[9px] text-slate-600">?</span>
                            )}
                            {col.sortable && (
                              <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-3 w-3 text-slate-600">
                                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M7 16V4m0 0L3 8m4-4l4 4m6 0v12m0 0l4-4m-4 4l-4-4" />
                              </svg>
                            )}
                          </span>
                        </th>
                      ))}
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-white/4">
                    {isLoading ? (
                      <tr>
                        <td colSpan={7} className="px-4 py-12 text-center text-sm text-slate-400">
                          <div className="flex items-center justify-center gap-2">
                            <div className="h-4 w-4 animate-spin rounded-full border-2 border-orange-500 border-t-transparent" />
                            <span>Loading teammates from workspace...</span>
                          </div>
                        </td>
                      </tr>
                    ) : teammates.length === 0 ? (
                      <tr>
                        <td colSpan={7} className="px-4 py-12 text-center text-sm text-slate-500">
                          No teammates found
                        </td>
                      </tr>
                    ) : (
                      teammates.map((tm) => <TeammateRow key={tm.id} tm={tm} />)
                    )}
                  </tbody>
                </table>
              </div>
            </div>
          </>
        )}
      </div>
    </div>
  );
}
