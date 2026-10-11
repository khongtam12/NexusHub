"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useState, useRef, useEffect, useSyncExternalStore } from "react";
import { primaryNav, secondaryNav } from "@/constants/navigation";
import { DashboardIcon } from "./dashboard-icon";
import { authService } from "@/services/auth.service";
import { useAuthStore } from "@/stores/auth-store";
import { Avatar } from "@/components/ui/avatar";
import { workspaceService } from "@/services/workspace.service";
import { conversationService } from "@/services/conversation.service";
import { useReportAccess } from "@/features/dashboard/reports/use-report-access";

type SidebarIcon = "inbox" | "grid" | "book" | "chart" | "send" | "users" | "gear" | "user";

const AWAY_MODE_KEY = "agent_away_mode";
const AWAY_MODE_EVENT = "agent-away-mode-changed";

function subscribeAwayMode(onChange: () => void) {
  window.addEventListener(AWAY_MODE_EVENT, onChange);
  return () => window.removeEventListener(AWAY_MODE_EVENT, onChange);
}

function readAwayMode() {
  return localStorage.getItem(AWAY_MODE_KEY) === "true";
}

function writeAwayMode(away: boolean) {
  localStorage.setItem(AWAY_MODE_KEY, String(away));
  window.dispatchEvent(new Event(AWAY_MODE_EVENT));
}

function SidebarRailIcon({
  href,
  icon,
  active,
  title,
}: {
  href: string;
  icon: SidebarIcon;
  active: boolean;
  title: string;
}) {
  return (
    <Link
      href={href}
      title={title}
      aria-current={active ? "page" : undefined}
      className={[
        "group/item flex h-11 w-11 items-center justify-center rounded-2xl transition",
        active
          ? "bg-white/12 text-white shadow-[0_0_0_1px_rgba(255,255,255,0.08)]"
          : "text-slate-500 hover:bg-white/8 hover:text-white",
      ].join(" ")}
    >
      <DashboardIcon name={icon} />
    </Link>
  );
}

function SidebarRow({
  href,
  label,
  icon,
  active,
  onClick,
}: {
  href: string;
  label: string;
  icon: SidebarIcon;
  active: boolean;
  onClick?: () => void;
}) {
  return (
    <Link
      href={href}
      onClick={onClick}
      className={[
        "flex items-center gap-3 rounded-2xl px-3 py-2.5 text-sm transition",
        active
          ? "bg-white/10 text-white shadow-[0_0_0_1px_rgba(255,255,255,0.05)]"
          : " hover:bg-white/5 hover:text-white",
      ].join(" ")}
      aria-current={active ? "page" : undefined}
      title={label}
    >
      <span className="shrink-0 text-[15px]">
        <DashboardIcon name={icon} />
      </span>
      <span className="whitespace-nowrap text-[15px] font-medium">
        {label}
      </span>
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

  const awayMode = useSyncExternalStore(subscribeAwayMode, readAwayMode, () => false);

  const handleToggleAwayMode = async () => {
    const nextMode = !awayMode;
    writeAwayMode(nextMode);

    const agentId = cachedUser?.agentId;
    if (agentId) {
      try {
        await conversationService.updateAgentStatus(agentId, nextMode ? "AWAY" : "ONLINE");
      } catch (err) {
        console.error("Failed to sync away mode status with backend:", err);
      }
    }
  };
  useEffect(() => {
    if (!cachedUser?.agentId) return;

    const idleMs = 15 * 60 * 1000;
    let timer: ReturnType<typeof setTimeout>;

    const markActive = () => {
      clearTimeout(timer);
      timer = setTimeout(() => {
        if (!awayMode) {
          writeAwayMode(true);
          conversationService.updateAgentStatus(cachedUser.agentId!, "AWAY").catch(() => { });
        }
      }, idleMs);
    };

    const events = ["mousemove", "keydown", "click", "scroll", "touchstart"];
    events.forEach((event) => window.addEventListener(event, markActive));
    markActive();

    return () => {
      clearTimeout(timer);
      events.forEach((event) => window.removeEventListener(event, markActive));
    };
  }, [cachedUser?.agentId, awayMode]);

  // Fetch workspaces from the backend dynamically when the user logs in / profile loads
  useEffect(() => {
    if (!cachedUser?.id) return;

    const fetchWorkspaces = async () => {
      try {
        const data = await workspaceService.getWorkspacesByUserId(cachedUser.id);
        if (data && data.length > 0) {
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
        } else {
          // No workspaces found in DB - clear storage & redirect to create first workspace
          setWorkspaces([]);
          localStorage.removeItem("workspaces");
          localStorage.removeItem("activeWorkspaceId");
          router.push("/workspace/new");
        }
      } catch (err) {
        console.error("Failed to load workspaces from backend:", err);
      }
    };

    fetchWorkspaces();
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

  const railItems = [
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
        "group/sidebar sticky top-3 hidden h-[calc(100vh-1.5rem)] shrink-0 rounded-[28px] border border-white/8 bg-[#0c0d11] shadow-[0_30px_80px_rgba(0,0,0,0.45)] transition-[width] duration-300 ease-out lg:flex z-50",
        pinned ? "w-[356px]" : "w-[50px]",
      ].join(" ")}
    >
      <div className="relative flex h-full w-full overflow-visible">
        {/* Static Icon Rail (76px always visible) */}
        <div className="flex w-[50px] h-full shrink-0 flex-col items-center gap-3 border-r border-[#191c24]/50 px-2 py-3 z-20">
          <div className="flex h-10 w-10 items-center justify-center rounded-2xl bg-white text-sm font-bold text-slate-950 shadow-md">
            {/* Intercom Smile Logo */}
            <svg viewBox="0 0 32 32" className="h-6 w-6 fill-current text-black">
              <path d="M6 8h2v16H6zm4-3h2v22h-2zm4 6h2v10h-2zm4-3h2v16h-2zm4 6h2v10h-2zm4-3h2v22h-2z" />
            </svg>
          </div>

          <div className="mt-1 flex flex-1 flex-col items-center gap-2">
            {railItems.map((item) => (
              <SidebarRailIcon
                key={item.href}
                href={item.href}
                icon={item.icon}
                active={pathname === item.href}
                title={item.title}
              />
            ))}
          </div>

          <div className="mt-auto flex flex-col items-center gap-3">
            <Link
              href="/dashboard/settings"
              title="Search"
              className="flex h-10 w-10 items-center justify-center rounded-full text-slate-400 hover:bg-white/5 hover:text-white"
            >
              <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-5 w-5">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M21 21l-6-6m2-5a7 7 0 11-14 0 7 7 0 0114 0z" />
              </svg>
            </Link>
            <Link
              href="/dashboard/settings"
              title="Settings"
              className="flex h-10 w-10 items-center justify-center rounded-full text-slate-400 hover:bg-white/5 hover:text-white"
            >
              <DashboardIcon name="gear" />
            </Link>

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
                    onClick={handleToggleAwayMode} // <-- SỬ DỤNG HÀM MỚI
                    className={[
                      "relative inline-flex h-6 w-11 items-center rounded-full transition-colors duration-200",
                      awayMode ? "bg-[#e28a3b]" : "bg-slate-700", // Thêm màu cam đặc trưng khi Away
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

                {/* Theme / Language / Workspace */}
                <div className="border-b border-white/8">
                  {[
                    { label: "Theme", value: "Match system" },
                    { label: "Language", value: "English (US)" },
                  ].map((item) => (
                    <button
                      key={item.label}
                      type="button"
                      className="flex w-full items-center justify-between px-4 py-3 text-[14px] text-white hover:bg-white/5 transition"
                    >
                      <span>
                        <span className="font-medium">{item.label}:</span>{" "}
                        <span className="text-slate-400">{item.value}</span>
                      </span>
                      <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-4 w-4 text-slate-500">
                        <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M9 5l7 7-7 7" />
                      </svg>
                    </button>
                  ))}

                  {/* Workspace trigger & sub-popover */}
                  <div
                    className="relative"
                    onMouseEnter={() => setWorkspaceSubmenuOpen(true)}
                    onMouseLeave={() => setWorkspaceSubmenuOpen(false)}
                  >
                    <button
                      type="button"
                      className={[
                        "flex w-full items-center justify-between px-4 py-3 text-[14px] text-white hover:bg-white/5 transition",
                        workspaceSubmenuOpen ? "bg-white/5" : ""
                      ].join(" ")}
                    >
                      <span>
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
                      {workspaces.map((ws) => (
                        <button
                          key={ws.id}
                          type="button"
                          onClick={() => {
                            setActiveWorkspaceId(ws.id);
                            localStorage.setItem("activeWorkspaceId", ws.id);
                            setWorkspaceSubmenuOpen(false);
                            // Persist active workspace to backend & trigger global workspace-changed event
                            authService.updateActiveTenant(ws.id);
                            window.dispatchEvent(new Event("workspace-changed"));
                          }}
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

                {/* Help links */}
                <div className="border-b border-white/8 py-1">
                  {[
                    "Help Center",
                    "Community Forum",
                    "Status page",
                    "Terms & policies",
                  ].map((item) => (
                    <button
                      key={item}
                      type="button"
                      className="block w-full px-4 py-2.5 text-left text-[14px] text-slate-300 hover:bg-white/5 hover:text-white transition"
                    >
                      {item}
                    </button>
                  ))}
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

        {/* Global Navigation Drawer (280px width panel) */}
        <div
          className={[
            "flex w-[280px] h-full flex-col px-4 py-3 bg-[#0c0d11] transition-all duration-300 ease-out z-10 border-r border-[#191c24]/50 rounded-r-[28px]",
            pinned
              ? "relative"
              : "absolute left-[75px] top-0 shadow-[20px_0_50px_rgba(0,0,0,0.55)]",
            isDrawerOpen
              ? "opacity-100 translate-x-0 visible pointer-events-auto"
              : "opacity-0 -translate-x-12 invisible pointer-events-none",
          ].join(" ")}
        >
          {/* Drawer Header */}
          <div className="flex items-center justify-between gap-3 px-1 pb-4 border-b border-[#191c24]/50">
            <div className="flex items-center gap-3 overflow-hidden">
              <div className="text-left">
                <div className="text-[15px] font-semibold tracking-tight text-white flex items-center gap-1.5">
                  NexusHub
                  <span className="rounded bg-sky-500/10 px-1.5 py-0.5 text-[10px] font-bold text-sky-400">PRO</span>
                </div>
                <div className="text-xs text-slate-500">Intercom support workspace</div>
              </div>
            </div>

            <div className="flex items-center gap-1">
              {/* Pin Switch Action */}
              <button
                type="button"
                onClick={() => setPinned(!pinned)}
                className={[
                  "flex h-8 w-8 items-center justify-center rounded-xl border text-sm transition",
                  pinned
                    ? "border-sky-500/20 bg-sky-500/15 text-sky-400"
                    : "border-white/10 bg-white/5 text-slate-400 hover:bg-white/10 hover:text-white"
                ].join(" ")}
                title={pinned ? "Unpin sidebar" : "Pin sidebar"}
              >
                {/* Pushpin symbol SVG */}
                <svg fill="currentColor" viewBox="0 0 24 24" className="h-4.5 w-4.5">
                  <path d="M16 12V4h1V2H7v2h1v8l-2 2v2h5.2v6l.8.8.8-.8v-6H18v-2l-2-2z" />
                </svg>
              </button>

              {/* Manual Close if unpinned */}
              {!pinned && (
                <button
                  type="button"
                  onClick={() => setHovered(false)}
                  className="flex h-8 w-8 items-center justify-center rounded-xl border border-white/10 bg-white/5 text-sm text-slate-400 transition hover:bg-white/10 hover:text-white"
                  title="Close menu"
                >
                  ✕
                </button>
              )}
            </div>
          </div>

          {/* Setup CTA */}
          <button
            type="button"
            onClick={() => router.push("/dashboard")}
            className="mt-4 flex items-center justify-between rounded-2xl border border-white/10 bg-white/5 px-4 py-3.5 text-left text-sm text-slate-200 transition hover:bg-white/10"
          >
            <span className="flex items-center gap-3">
              <span className="flex h-10 w-10 items-center justify-center rounded-xl border border-white/10 bg-white/8 text-sm text-white">
                ○
              </span>
              <span>
                <span className="block font-semibold text-white">Get set up</span>
                <span className="mt-0.5 block text-xs text-slate-400">0 / 4 steps complete</span>
              </span>
            </span>
            <span className="rounded-full bg-white/10 px-2 py-0.5 text-xs text-slate-400">
              8d
            </span>
          </button>

          {/* Workspace Links group */}
          <div className="mt-4 flex-1 space-y-1 overflow-y-auto no-scrollbar pr-1">
            <div className="px-2 pb-1.5 text-[11px] font-semibold uppercase tracking-[0.2em] text-slate-500">
              Workspace
            </div>
            {primaryNav.filter((item) => isNavVisible(item.href)).map((item) => (
              <SidebarRow
                key={item.href}
                href={item.href}
                label={item.label}
                icon={item.icon as SidebarIcon}
                active={pathname === item.href}
                onClick={pinned ? undefined : () => setHovered(false)}
              />
            ))}

            <div className="pt-4 px-2 pb-1.5 text-[11px] font-semibold uppercase tracking-[0.2em] text-slate-500">
              Settings
            </div>
            {secondaryNav.map((item) => (
              <SidebarRow
                key={item.href}
                href={item.href}
                label={item.label}
                icon={item.icon as SidebarIcon}
                active={pathname === item.href}
                onClick={pinned ? undefined : () => setHovered(false)}
              />
            ))}
          </div>

          {/* Drawer Helper card bottom */}
          <div className="mt-auto pt-4">
            <button
              type="button"
              onClick={() => router.push("/dashboard")}
              className="w-full text-left rounded-2xl border border-white/8 bg-white/5 p-4 transition duration-200 hover:bg-white/8"
            >
              <div className="text-[13px] font-semibold text-white">Need help moving faster?</div>
              <p className="mt-1 text-xs leading-relaxed text-slate-400">
                Connect channels, invite teammates, and seed your knowledge base.
              </p>
            </button>
          </div>
        </div>
      </div>
    </aside>
  );
}
