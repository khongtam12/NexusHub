"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useState, useRef, useEffect } from "react";
import { LockOutlined } from "@ant-design/icons";
import { primaryNav, secondaryNav } from "@/constants/navigation";
import { planFeatureForRoute } from "@/constants/plan-features";
import { PERMISSIONS } from "@/constants/permission-keys";
import { DashboardIcon } from "./dashboard-icon";
import { authService } from "@/services/auth.service";
import { useAuthStore } from "@/stores/auth-store";
import { usePermissions } from "@/hooks/use-permissions";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";
import { Avatar } from "@/components/ui/avatar";
import { useAgentAvailabilityStore } from "@/stores/agent-availability-store";
import { useAgentAvailabilitySync } from "@/hooks/use-agent-availability-sync";
import { workspaceService } from "@/services/workspace.service";
import { useReportAccess } from "@/features/dashboard/reports/use-report-access";
import { SystemAnnouncementBell } from "@/components/common/system-announcement-bell";
import { isRouteBlockedBySubscription } from "./subscription-access-gate";

type SidebarIcon = "home" | "inbox" | "grid" | "book" | "chart" | "send" | "users" | "gear" | "user";

function SidebarRailIcon({
  href,
  icon,
  active,
  title,
  planLocked = false,
  canManageBilling = false,
}: {
  href: string;
  icon: SidebarIcon;
  active: boolean;
  title: string;
  planLocked?: boolean;
  canManageBilling?: boolean;
}) {
  if (planLocked && !canManageBilling) {
    return (
      <div
        aria-disabled="true"
        title={`${title} — Not included in your workspace's current plan. Contact a workspace owner to upgrade.`}
        className="relative flex h-10 w-10 cursor-not-allowed select-none items-center justify-center rounded-2xl text-slate-600 opacity-60"
      >
        <DashboardIcon name={icon} />
        <span className="absolute bottom-1 right-1 flex h-3.5 w-3.5 items-center justify-center rounded-full bg-[#0c0d11] text-slate-400">
          <LockOutlined className="text-[9px] leading-none" />
        </span>
      </div>
    );
  }

  return (
    <Link
      href={href}
      title={planLocked ? `${title} — Available on another plan` : title}
      aria-current={active ? "page" : undefined}
      className={[
        "group/item relative flex h-10 w-10 items-center justify-center rounded-2xl transition",
        active
          ? "bg-white/12 text-white shadow-[0_0_0_1px_rgba(255,255,255,0.08)]"
          : "text-slate-400 hover:bg-white/8 hover:text-white",
      ].join(" ")}
    >
      <DashboardIcon name={icon} />
      {planLocked && (
        <span className="absolute bottom-1 right-1 flex h-3.5 w-3.5 items-center justify-center rounded-full bg-[#0c0d11] text-violet-300">
          <LockOutlined className="text-[9px] leading-none" />
        </span>
      )}
    </Link>
  );
}

function SidebarRow({
  href,
  label,
  icon,
  active,
  onClick,
  planLocked = false,
  canManageBilling = false,
}: {
  href: string;
  label: string;
  icon: SidebarIcon;
  active: boolean;
  onClick?: () => void;
  planLocked?: boolean;
  canManageBilling?: boolean;
}) {
  if (planLocked && !canManageBilling) {
    return (
      <div
        aria-disabled="true"
        title="Not included in your workspace's current plan. Contact a workspace owner to upgrade."
        className="flex cursor-not-allowed select-none items-center gap-2.5 rounded-xl px-2.5 py-2 text-[13.5px] text-slate-500 opacity-60"
      >
        <span className="inline-flex shrink-0 items-center justify-center">
          <DashboardIcon name={icon} className="text-[15px] leading-none" />
        </span>
        <span className="truncate font-medium">{label}</span>
        <LockOutlined className="ml-auto shrink-0 text-[12px] leading-none text-slate-400" />
      </div>
    );
  }

  return (
    <Link
      href={href}
      onClick={onClick}
      className={[
        "group/row flex items-center gap-2.5 rounded-xl px-2.5 py-2 text-[13.5px] transition",
        active
          ? "bg-white/10 text-white shadow-[0_0_0_1px_rgba(255,255,255,0.06)]"
          : "text-slate-300 hover:bg-white/5 hover:text-white",
      ].join(" ")}
      aria-current={active ? "page" : undefined}
      title={planLocked ? `${label} — Available on another plan` : label}
    >
      <span
        className={[
          "inline-flex shrink-0 items-center justify-center transition",
          active ? "text-white" : "text-slate-400 group-hover/row:text-white",
        ].join(" ")}
      >
        <DashboardIcon name={icon} className="text-[15px] leading-none" />
      </span>
      <span className="truncate font-medium">
        {label}
      </span>
      {planLocked && (
        <LockOutlined className="ml-auto shrink-0 text-[12px] leading-none text-violet-300" />
      )}
    </Link>
  );
}

export function DashboardSidebar() {
  const pathname = usePathname();
  const router = useRouter();
  const [pinned, setPinned] = useState(false);
  const [hovered, setHovered] = useState(false);
  const [profileOpen, setProfileOpen] = useState(false);
  const hoverTimeoutRef = useRef<NodeJS.Timeout | null>(null);
  const profileRef = useRef<HTMLDivElement>(null);
  const profileHoverTimeoutRef = useRef<NodeJS.Timeout | null>(null);

  // Cached user info
  const cachedUser = useAuthStore((state) => state.user);
  const displayName = cachedUser
    ? [cachedUser.firstName, cachedUser.lastName].filter(Boolean).join(" ") ||
    cachedUser.name ||
    cachedUser.email
    : "User";

  // Workspace integration
  const [workspaces, setWorkspaces] = useState<{ id: string; name: string; status?: string }[]>([]);
  const [activeWorkspaceId, setActiveWorkspaceId] = useState<string>("");
  const [workspaceSubmenuOpen, setWorkspaceSubmenuOpen] = useState(false);
  const [switchingWorkspaceId, setSwitchingWorkspaceId] = useState<string | null>(null);
  const [workspaceSwitchError, setWorkspaceSwitchError] = useState<string | null>(null);

  const handleWorkspaceSwitch = async (tenantId: string) => {
    if (switchingWorkspaceId) return;
    setWorkspaceSwitchError(null);
    if (tenantId === activeWorkspaceId) {
      setWorkspaceSubmenuOpen(false);
      return;
    }

    setSwitchingWorkspaceId(tenantId);
    try {
      await authService.persistActiveTenant(tenantId);
      localStorage.setItem("activeWorkspaceId", tenantId);
      // Bootstrap the new workspace at Home, not on the old workspace's page.
      window.location.replace("/dashboard");
    } catch {
      setWorkspaceSwitchError("Couldn't switch workspaces. Please try again.");
      setSwitchingWorkspaceId(null);
    }
  };

  const awayMode = useAgentAvailabilityStore((state) => state.status === "AWAY");
  const awayUpdating = useAgentAvailabilityStore((state) => state.updating);
  useAgentAvailabilitySync(!!cachedUser?.id);

  const handleToggleAwayMode = () => {
    useAgentAvailabilityStore.getState().setAway(!awayMode);
  };

  // Fetch workspaces from the backend dynamically when the user logs in / profile loads
  useEffect(() => {
    if (!cachedUser?.id) return;
    let cancelled = false;

    const fetchWorkspaces = async () => {
      try {
        const data = await workspaceService.getWorkspacesByUserId(cachedUser.id);
        if (cancelled) return;
        if (Array.isArray(data) && data.length > 0) {
          const list = data.map((ws) => ({ id: ws.id!, name: ws.name, status: ws.status }));
          setWorkspaces(list);
          localStorage.setItem("workspaces", JSON.stringify(list));

          // Priority: lastActiveTenantId from user profile > localStorage > first in list
          const serverActiveId = cachedUser.lastActiveTenantId;
          const storedActiveId = localStorage.getItem("activeWorkspaceId");
          const preferredId = serverActiveId && list.some((w) => w.id === serverActiveId)
            ? serverActiveId
            : storedActiveId && list.some((w) => w.id === storedActiveId)
              ? storedActiveId
              : list[0].id;

          setActiveWorkspaceId(preferredId);
          localStorage.setItem("activeWorkspaceId", preferredId);
        } else if (Array.isArray(data) && data.length === 0) {
          // Confirmed 0 workspaces from backend - clear storage & redirect to create first workspace
          setWorkspaces([]);
          localStorage.removeItem("workspaces");
          localStorage.removeItem("activeWorkspaceId");
          router.push("/workspace/new");
        }
      } catch (err) {
        console.error("Failed to load workspaces from backend:", err);
        if (cancelled) return;
        const storedWorkspaces = localStorage.getItem("workspaces");
        const storedActiveId = localStorage.getItem("activeWorkspaceId");
        if (storedWorkspaces) {
          try {
            const parsed = JSON.parse(storedWorkspaces);
            if (Array.isArray(parsed) && parsed.length > 0) {
              setWorkspaces(parsed);
            }
          } catch {
            // Ignore malformed storage
          }
        }
        if (storedActiveId) {
          setActiveWorkspaceId(storedActiveId);
        }
      }
    };

    fetchWorkspaces();
    return () => {
      cancelled = true;
    };
  }, [cachedUser?.id, cachedUser?.lastActiveTenantId, router]);

  // Listen to storage events so changes in the standalone page reflect here immediately if they are open in different tabs
  useEffect(() => {
    const handleStorageChange = () => {
      const storedWorkspaces = localStorage.getItem("workspaces");
      const storedActiveId = localStorage.getItem("activeWorkspaceId");
      if (storedWorkspaces) {
        try {
          setWorkspaces(JSON.parse(storedWorkspaces));
        } catch {
          // Ignore malformed storage
        }
      }
      if (storedActiveId) {
        setActiveWorkspaceId(storedActiveId);
      }
    };

    window.addEventListener("storage", handleStorageChange);
    // Custom event dispatching from the same window
    window.addEventListener("workspace-created", handleStorageChange);
    return () => {
      window.removeEventListener("storage", handleStorageChange);
      window.removeEventListener("workspace-created", handleStorageChange);
    };
  }, []);

  const activeWorkspace = workspaces.find((w) => w.id === activeWorkspaceId) || workspaces[0] || { id: "", name: "Select workspace..." };

  // Ẩn mục điều hướng mà role hiện tại không được vào; khi auth chưa khởi tạo chỉ hiện Home để không lóe tab bị chặn
  const authInitialized = useAuthStore((state) => state.initialized);
  const authUser = useAuthStore((state) => state.user);
  const { can, canAccessRoute } = usePermissions();
  const canManageBilling = can(PERMISSIONS.settings.billing);
  const plan = useSubscriptionEntitlements();
  const canSee = (href: string) =>
    authInitialized ? canAccessRoute(href) : href === "/dashboard";
  const isCleanupAdmin =
    authUser?.tenantRole === "OWNER" ||
    authUser?.tenantRole === "ADMIN" ||
    authUser?.systemRole === "SUPER_ADMIN" ||
    authUser?.systemRole === "SYSTEM_ADMIN";
  const isPlanLocked = (href: string) => {
    if (!plan.loading && (plan.isExpiredRecovery || plan.isSuspendedLocked)) {
      if (
        href !== "/dashboard" &&
        isRouteBlockedBySubscription({
          pathname: href,
          isExpiredRecovery: plan.isExpiredRecovery,
          isSuspendedLocked: plan.isSuspendedLocked,
          canManageBilling,
        })
      ) {
        return true;
      }
    }
    const req = planFeatureForRoute(href);
    if (!req || plan.loading || !plan.entitlements) return false;
    if (plan.isExpiredRecovery && req === "KNOWLEDGE_BASE" && isCleanupAdmin) {
      return false;
    }
    return !plan.hasFeature(req);
  };

  // Clean timeouts on unmount
  useEffect(() => {
    return () => {
      if (hoverTimeoutRef.current) clearTimeout(hoverTimeoutRef.current);
      if (profileHoverTimeoutRef.current) clearTimeout(profileHoverTimeoutRef.current);
    };
  }, []);

  const handleProfileMouseEnter = () => {
    if (profileHoverTimeoutRef.current) {
      clearTimeout(profileHoverTimeoutRef.current);
      profileHoverTimeoutRef.current = null;
    }
    setProfileOpen(true);
  };

  const handleProfileMouseLeave = () => {
    profileHoverTimeoutRef.current = setTimeout(() => {
      setProfileOpen(false);
      setWorkspaceSubmenuOpen(false);
    }, 200);
  };

  const handleMouseEnter = () => {
    if (hoverTimeoutRef.current) {
      clearTimeout(hoverTimeoutRef.current);
      hoverTimeoutRef.current = null;
    }
    setHovered(true);
  };

  const handleMouseLeave = () => {
    hoverTimeoutRef.current = setTimeout(() => setHovered(false), 250);
  };

  const handleLogout = async () => {
    setProfileOpen(false);
    await authService.logout();
    router.push("/login");
  };

  const isDrawerOpen = pinned || hovered;
  const { canViewReports } = useReportAccess();
  const isNavVisible = (href: string) => canViewReports || href !== "/dashboard/reports";

  const isRouteActive = (href: string) =>
    href === "/dashboard"
      ? pathname === "/dashboard"
      : pathname === href || pathname.startsWith(`${href}/`);

  const railItems = [
    { href: "/dashboard", icon: "home" as const, title: "Dashboard home" },
    { href: "/dashboard/inbox", icon: "inbox" as const, title: "Inbox" },
    { href: "/dashboard/ai-agent", icon: "grid" as const, title: "Fin AI Agent" },
    { href: "/dashboard/knowledge", icon: "book" as const, title: "Knowledge" },
    { href: "/dashboard/reports", icon: "chart" as const, title: "Reports" },
    { href: "/dashboard/outbound", icon: "send" as const, title: "Outbound" },
    { href: "/dashboard/contacts", icon: "users" as const, title: "Contacts" },
  ].filter((item) => isNavVisible(item.href));

  return (
    <aside
      onMouseEnter={handleMouseEnter}
      onMouseLeave={handleMouseLeave}
      className={[
        "group/sidebar sticky top-3 hidden h-[calc(100vh-1.5rem)] shrink-0 rounded-[22px] border border-white/8 bg-[#0c0d11] shadow-[0_24px_60px_rgba(0,0,0,0.45)] transition-[width] duration-200 ease-out lg:flex z-50",
        pinned ? "w-[248px]" : "w-[50px]",
      ].join(" ")}
    >
      <div className="relative flex h-full w-full overflow-visible">
        {/* Static Icon Rail */}
        <div className="flex w-[50px] h-full shrink-0 flex-col items-center gap-3 border-r border-[#191c24]/50 px-2 py-3 z-20">
          <Link
            href="/dashboard"
            title="Back to Dashboard"
            aria-label="Back to Dashboard"
            className="flex h-10 w-10 items-center justify-center rounded-2xl bg-white text-sm font-bold text-slate-950 shadow-md transition hover:bg-slate-200 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-white"
          >
            <svg viewBox="0 0 32 32" className="h-6 w-6 fill-current text-black">
              <path d="M6 8h2v16H6zm4-3h2v22h-2zm4 6h2v10h-2zm4-3h2v16h-2zm4 6h2v10h-2zm4-3h2v22h-2z" />
            </svg>
          </Link>

          <div className="mt-1 flex flex-1 flex-col items-center gap-2">
            {railItems.filter((item) => canSee(item.href)).map((item) => (
              <SidebarRailIcon
                key={item.href}
                href={item.href}
                icon={item.icon}
                active={isRouteActive(item.href)}
                title={item.title}
                planLocked={isPlanLocked(item.href)}
                canManageBilling={canManageBilling}
              />
            ))}
          </div>

          <div className="mt-auto flex flex-col items-center gap-2">
            <SystemAnnouncementBell placement="rail" />
            {canSee("/dashboard/settings") && (
              <SidebarRailIcon
                href="/dashboard/settings"
                icon="gear"
                active={isRouteActive("/dashboard/settings")}
                title="Settings"
                planLocked={isPlanLocked("/dashboard/settings")}
                canManageBilling={canManageBilling}
              />
            )}

            {/* Profile button + popup */}
            <div
              ref={profileRef}
              className="relative"
              onMouseEnter={handleProfileMouseEnter}
              onMouseLeave={handleProfileMouseLeave}
            >
              <button
                type="button"
                title="Profile"
                className={[
                  "flex h-10 w-10 items-center justify-center rounded-full shadow-[0_0_0_1px_rgba(255,255,255,0.08)] transition",
                  profileOpen
                    ? "bg-white/15 text-white ring-2 ring-white/20"
                    : "bg-[#11151b] text-white hover:bg-[#161a22]",
                ].join(" ")}
              >
                <Avatar src={cachedUser?.avatarUrl} name={displayName} seed={cachedUser?.id} size={32} />
              </button>

              {/* Profile Popup Menu — luôn mount, ẩn/hiện bằng CSS */}
              <div
                className={[
                  "absolute bottom-12 left-12 z-[200] w-[280px] rounded-2xl border border-white/10 bg-[#12141a] shadow-[0_24px_60px_rgba(0,0,0,0.7)]",
                  "transition-all duration-150 ease-out",
                  profileOpen
                    ? "opacity-100 translate-y-0 pointer-events-auto visible"
                    : "opacity-0 translate-y-2 pointer-events-none invisible",
                ].join(" ")}
                style={{ minWidth: 260 }}
              >
                {/* User info header */}
                <Link
                  href="/dashboard/profile"
                  onClick={() => setProfileOpen(false)}
                  className="flex items-center gap-3 px-4 py-4 border-b border-white/8 rounded-t-2xl hover:bg-white/5 transition"
                >
                  <Avatar src={cachedUser?.avatarUrl} name={displayName} seed={cachedUser?.id} size={36} />
                  <span className="min-w-0">
                    <span className="block truncate text-[15px] font-semibold text-white">{displayName}</span>
                    <span className="block text-xs text-slate-400">View profile</span>
                  </span>
                </Link>

                {/* Away mode */}
                <div className="flex items-center justify-between px-4 py-3.5 border-b border-white/8">
                  <span className="text-[14px] font-medium text-white">Away mode</span>
                  <button
                    type="button"
                    onClick={handleToggleAwayMode}
                    disabled={awayUpdating}
                    className={[
                      "relative inline-flex h-6 w-11 items-center rounded-full transition-colors duration-200",
                      awayMode ? "bg-[#e28a3b]" : "bg-slate-700",
                    ].join(" ")}
                    role="switch"
                    aria-checked={awayMode}
                  >

                    <span
                      className={[
                        "inline-block h-4 w-4 transform rounded-full bg-white shadow transition-transform duration-200",
                        awayMode ? "translate-x-6" : "translate-x-1",
                      ].join(" ")}
                    />
                  </button>
                </div>

                {/* Workspace */}
                <div className="border-b border-white/8">
                  {/* Workspace trigger & sub-popover */}
                  <div
                    className="relative"
                    onMouseEnter={() => setWorkspaceSubmenuOpen(true)}
                    onMouseLeave={() => setWorkspaceSubmenuOpen(false)}
                  >
                    <button
                      type="button"
                      className={[
                        "flex w-full items-center justify-between gap-3 px-4 py-3 text-left text-[14px] text-white hover:bg-white/5 transition",
                        workspaceSubmenuOpen ? "bg-white/5" : ""
                      ].join(" ")}
                    >
                      <span className="min-w-0">
                        <span className="font-medium">Workspace:</span>{" "}
                        <span className="text-slate-400">{activeWorkspace.name}</span>
                      </span>
                      <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-4 w-4 text-slate-500">
                        <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M9 5l7 7-7 7" />
                      </svg>
                    </button>

                    {/* Workspace Submenu Popover — Opens to the right */}
                    <div
                      className={[
                        "absolute bottom-0 left-[272px] z-[300] w-[220px] rounded-2xl border border-white/10 bg-[#12141a] py-1.5 shadow-[0_24px_60px_rgba(0,0,0,0.8)]",
                        "transition-all duration-150 ease-out",
                        workspaceSubmenuOpen
                          ? "opacity-100 translate-x-0 visible pointer-events-auto"
                          : "opacity-0 translate-x-2 invisible pointer-events-none"
                      ].join(" ")}
                    >
                      {workspaceSwitchError && (
                        <p role="alert" className="px-4 py-2 text-sm text-red-300">
                          {workspaceSwitchError}
                        </p>
                      )}
                      {workspaces.map((ws) => (
                        <button
                          key={ws.id}
                          type="button"
                          disabled={switchingWorkspaceId !== null}
                          aria-busy={switchingWorkspaceId === ws.id}
                          onClick={() => void handleWorkspaceSwitch(ws.id)}
                          className="flex w-full items-center justify-between px-4 py-2 text-left text-[14px] text-white hover:bg-white/5 transition"
                        >
                          <span className="flex items-center gap-2 min-w-0">
                            <span
                              className={[
                                "truncate",
                                activeWorkspaceId === ws.id ? "font-semibold text-white" : "text-slate-300",
                              ].join(" ")}
                            >
                              {ws.name}
                            </span>
                            {ws.status && ws.status !== "ACTIVE" && (
                              <span
                                title={`Workspace status: ${ws.status}`}
                                className="h-1.5 w-1.5 shrink-0 rounded-full bg-red-500"
                              />
                            )}
                          </span>
                          {activeWorkspaceId === ws.id && (
                            <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-4 w-4 text-orange-500 shrink-0">
                              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M5 13l4 4L19 7" />
                            </svg>
                          )}
                        </button>
                      ))}

                      <div className="my-1 border-t border-white/8" />

                      <Link
                        href="/workspace/new"
                        onClick={() => {
                          setWorkspaceSubmenuOpen(false);
                          setProfileOpen(false);
                        }}
                        className="block w-full px-4 py-2 text-left text-[14px] text-[#ff7a59] font-medium hover:bg-white/5 hover:text-[#ff9278] transition"
                      >
                        Add a new workspace...
                      </Link>
                    </div>
                  </div>
                </div>

                {/* Help Center */}
                <div className="border-b border-white/8 py-1">
                  <Link
                    href={
                      activeWorkspace.id
                        ? `/help/${activeWorkspace.id}`
                        : "/dashboard/knowledge/help-center"
                    }
                    target={activeWorkspace.id ? "_blank" : undefined}
                    rel={activeWorkspace.id ? "noopener noreferrer" : undefined}
                    onClick={() => setProfileOpen(false)}
                    className="block w-full px-4 py-2.5 text-left text-[14px] text-slate-300 hover:bg-white/5 hover:text-white transition"
                  >
                    Help Center
                  </Link>
                </div>

                {/* Log out */}
                <div className="py-1 rounded-b-2xl">
                  <button
                    type="button"
                    onClick={handleLogout}
                    className="block w-full px-4 py-3 text-left text-[14px] text-slate-300 hover:bg-white/5 hover:text-red-400 transition"
                  >
                    Log out
                  </button>
                </div>
              </div>
            </div>
          </div>
        </div>

        {/* Global Navigation Drawer */}
        <div
          className={[
            "flex h-full flex-col bg-[#0c0d11] px-3 py-3 transition-all duration-200 ease-out z-10",
            pinned
              ? "relative min-w-0 flex-1 rounded-r-[22px]"
              : "absolute left-[58px] top-0 w-[216px] rounded-2xl border border-white/10 shadow-[20px_0_50px_rgba(0,0,0,0.55)]",
            isDrawerOpen
              ? "opacity-100 translate-x-0 visible pointer-events-auto"
              : "opacity-0 -translate-x-8 invisible pointer-events-none",
          ].join(" ")}
        >
          {/* Drawer Header */}
          <div className="flex items-center justify-between gap-2 px-1 pb-3 border-b border-[#191c24]/60">
            <Link
              href="/dashboard"
              onClick={pinned ? undefined : () => setHovered(false)}
              className="flex min-w-0 items-center gap-2.5 overflow-hidden rounded-lg px-1.5 py-1 transition hover:bg-white/5"
            >
              <div className="min-w-0 text-left">
                <div className="truncate text-sm font-semibold tracking-tight text-white">
                  NexusHub
                </div>
                <div className="truncate text-[11px] text-slate-400">{activeWorkspace.name}</div>
              </div>
            </Link>

            <div className="flex shrink-0 items-center gap-1">
              {/* Pin Switch Action */}
              <button
                type="button"
                onClick={() => setPinned(!pinned)}
                className={[
                  "flex h-7 w-7 cursor-pointer items-center justify-center rounded-lg border text-xs transition",
                  pinned
                    ? "border-sky-500/25 bg-sky-500/15 text-sky-400"
                    : "border-white/10 bg-white/5 text-slate-400 hover:bg-white/10 hover:text-white"
                ].join(" ")}
                title={pinned ? "Unpin sidebar" : "Pin sidebar"}
              >
                <svg fill="currentColor" viewBox="0 0 24 24" className="h-3.5 w-3.5">
                  <path d="M16 12V4h1V2H7v2h1v8l-2 2v2h5.2v6l.8.8.8-.8v-6H18v-2l-2-2z" />
                </svg>
              </button>

              {/* Manual Close if unpinned */}
              {!pinned && (
                <button
                  type="button"
                  onClick={() => setHovered(false)}
                  className="flex h-7 w-7 cursor-pointer items-center justify-center rounded-lg border border-white/10 bg-white/5 text-xs text-slate-400 transition hover:bg-white/10 hover:text-white"
                  title="Close menu"
                >
                  ✕
                </button>
              )}
            </div>
          </div>

          {/* Workspace Links group */}
          <div className="mt-3 flex-1 space-y-0.5 overflow-y-auto no-scrollbar">
            <div className="px-2 pb-1 text-[10px] font-semibold uppercase tracking-wider text-slate-500">
              Workspace
            </div>
            {primaryNav.filter((item) => isNavVisible(item.href) && canSee(item.href)).map((item) => (
              <SidebarRow
                key={item.href}
                href={item.href}
                label={item.label}
                icon={item.icon as SidebarIcon}
                active={isRouteActive(item.href)}
                onClick={pinned ? undefined : () => setHovered(false)}
                planLocked={isPlanLocked(item.href)}
                canManageBilling={canManageBilling}
              />
            ))}

            <div className="pt-3 px-2 pb-1 text-[10px] font-semibold uppercase tracking-wider text-slate-500">
              Settings
            </div>
            {secondaryNav.filter((item) => canSee(item.href)).map((item) => (
              <SidebarRow
                key={item.href}
                href={item.href}
                label={item.label}
                icon={item.icon as SidebarIcon}
                active={isRouteActive(item.href)}
                onClick={pinned ? undefined : () => setHovered(false)}
                planLocked={isPlanLocked(item.href)}
                canManageBilling={canManageBilling}
              />
            ))}
          </div>
        </div>
      </div>
    </aside>
  );
}
