"use client";

import React, { useState, useMemo, useEffect, useRef } from "react";
import { Can } from "@/components/auth/can";
import { usePermissions, type UserPermissionState } from "@/hooks/use-permissions";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { PERMISSIONS } from "@/constants/permission-keys";
import { conversationService, SidebarSummaryResponse, TeamInboxItem } from "@/services/conversation.service";
import { useAuthStore } from "@/stores/auth-store";
import { InboxCategory } from "../types/inbox.types";
import { isSameInboxCategory } from "../utils/inbox-helpers";
import { SIDEBAR_SECTIONS } from "../config/sidebar-config";

interface InboxSidebarProps {
  inboxCategory: InboxCategory;
  onSelectCategory: (category: InboxCategory) => void;
  user?: UserPermissionState;
  realtimeRefreshKey?: number;
  onCollapse?: () => void;
}

export function InboxSidebar({ inboxCategory, onSelectCategory, user, realtimeRefreshKey, onCollapse }: InboxSidebarProps) {
  const [searchQuery, setSearchQuery] = useState("");
  const [summaryData, setSummaryData] = useState<SidebarSummaryResponse | null>(null);
  const searchInputRef = useRef<HTMLInputElement>(null);
  const currentUser = useAuthStore((state) => state.user);
  const authInitialized = useAuthStore((state) => state.initialized);
  const activeTenantId = useActiveWorkspace();
  const { hasPermission, isLoading: permissionsLoading } = usePermissions(user);
  const canLoadSidebarSummary =
    hasPermission(PERMISSIONS.inbox.viewAssigned) ||
    hasPermission(PERMISSIONS.inbox.viewTeams) ||
    hasPermission(PERMISSIONS.inbox.viewQueue) ||
    hasPermission(PERMISSIONS.inbox.viewManagement);

  // Trạng thái đóng/mở section
  const [collapsedSections, setCollapsedSections] = useState<Record<string, boolean>>({
    myWorkspace: false,
    serviceQueue: false,
    views: false,
    teamInboxes: false,
    management: false,
  });

  const toggleSection = (key: string) => {
    setCollapsedSections((prev) => ({ ...prev, [key]: !prev[key] }));
  };

  useEffect(() => {
    if (!authInitialized || permissionsLoading || !canLoadSidebarSummary) return;
    const memberId = currentUser?.agentId || currentUser?.id;
    const tenantId = activeTenantId || currentUser?.lastActiveTenantId;
    if (!memberId || !tenantId) return;

    const fetchSummary = async () => {
      try {
        const data = await conversationService.getSidebarSummary(memberId, tenantId);
        setSummaryData(data);
      } catch (error) {
        console.error("Failed to fetch sidebar summary:", error);
      }
    };
    fetchSummary();
  }, [
    authInitialized,
    permissionsLoading,
    canLoadSidebarSummary,
    activeTenantId,
    currentUser?.agentId,
    currentUser?.id,
    currentUser?.lastActiveTenantId,
    realtimeRefreshKey,
  ]);

  const normalizedQuery = searchQuery.trim().toLowerCase();
  const matchesQuery = (label: string) => {
    if (!normalizedQuery) return true;
    return label.toLowerCase().includes(normalizedQuery);
  };

  return (
    <section className="flex flex-col bg-[#0D1017] p-2.5 overflow-y-auto no-scrollbar w-full shrink-0 text-slate-300 min-w-0">
      {/* Header & Search Bar */}
      <div className="flex items-center justify-between px-2 pb-2.5 pt-0.5">
        <h2 className="text-[15px] font-semibold tracking-tight text-slate-100 truncate">Inbox</h2>
        {onCollapse && (
          <button
            type="button"
            onClick={onCollapse}
            title="Hide views sidebar"
            aria-label="Hide views sidebar"
            className="flex h-7 w-7 items-center justify-center rounded-md text-slate-400 hover:bg-white/[0.07] hover:text-slate-100 transition cursor-pointer"
          >
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.75" className="h-3.5 w-3.5">
              <rect x="3" y="4" width="18" height="16" rx="2" />
              <path d="M9 4v16" />
            </svg>
          </button>
        )}
      </div>

      <div className="relative mb-3.5 px-0.5">
        <input
          ref={searchInputRef}
          type="text"
          value={searchQuery}
          onChange={(e) => setSearchQuery(e.target.value)}
          placeholder="Filter views..."
          className="w-full rounded-lg bg-white/[0.04] border border-white/[0.07] pl-8 pr-3 py-1.5 text-xs text-slate-100 placeholder-slate-500 outline-none transition focus:border-blue-500/50 focus:bg-white/[0.06]"
        />
        <svg
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth="2"
          className="absolute left-3 top-1/2 -translate-y-1/2 h-3.5 w-3.5 text-slate-500 pointer-events-none"
        >
          <circle cx="11" cy="11" r="7" />
          <path strokeLinecap="round" d="m20 20-3.5-3.5" />
        </svg>
      </div>

      <div className="space-y-3 min-w-0">
        {/* LẶP TỰ ĐỘNG THEO TẤT CẢ CÁC SECTION TRONG FILE CONFIG */}
        {SIDEBAR_SECTIONS.map((section) => (
          <Can key={section.key} permission={section.permission || section.items.map((item) => item.permission)} user={user}>
            <div className="space-y-0.5 min-w-0">
              <SectionHeader
                title={section.title}
                isCollapsed={collapsedSections[section.key]}
                onToggle={() => toggleSection(section.key)}
              />

              {!collapsedSections[section.key] && (
                <div className="space-y-0.5 animate-in fade-in duration-150 min-w-0">
                  {section.items
                    .filter((item) => matchesQuery(item.label))
                    .map((item) => (
                      <Can key={item.id} permission={item.permission} user={user}>
                        <SidebarNavItem
                          label={item.label}
                          count={item.countKey && !item.comingSoon ? summaryData?.counts?.[item.countKey] || 0 : undefined}
                          isActive={isSameInboxCategory(inboxCategory, item.category)}
                          onClick={() => onSelectCategory(item.category)}
                          icon={item.icon}
                          badgeColor={item.badgeColor}
                          comingSoon={item.comingSoon}
                        />
                      </Can>
                    ))}
                </div>
              )}
            </div>
          </Can>
        ))}

        {/* NHÓM HỘP THƯ NHÓM (TEAM INBOXES - LẤY ĐỘNG TỪ BACKEND) */}
        <Can permission="inbox:view_team_inboxes" user={user}>
          <div className="space-y-0.5 min-w-0">
            <SectionHeader
              title="Team Inboxes"
              isCollapsed={collapsedSections.teamInboxes}
              onToggle={() => toggleSection("teamInboxes")}
              actionButton={<button className="hover:text-white transition cursor-pointer px-1">+</button>}
            />

            {!collapsedSections.teamInboxes && (
              <div className="space-y-0.5 animate-in fade-in duration-150 min-w-0">
                {(summaryData?.teamInboxes || [])
                  .filter((t: TeamInboxItem) => matchesQuery(t.name))
                  .map((team: TeamInboxItem) => (
                    <SidebarNavItem
                      key={team.id}
                      label={team.name}
                      count={team.unreadCount}
                      isActive={inboxCategory.kind === "team" && inboxCategory.id === team.id}
                      onClick={() => onSelectCategory({ kind: "team", id: team.id })}
                      icon="🏢"
                    />
                  ))}
              </div>
            )}
          </div>
        </Can>
      </div>
    </section>
  );
}

// ----------------------------------------------------------------------
// Component con 1: Tiêu đề Nhóm có tính năng Đóng/Mở (Collapsible Header)
// ----------------------------------------------------------------------
interface SectionHeaderProps {
  title: string;
  isCollapsed: boolean;
  onToggle: () => void;
  actionButton?: React.ReactNode;
}

function SectionHeader({ title, isCollapsed, onToggle, actionButton }: SectionHeaderProps) {
  return (
    <div className="flex items-center justify-between px-2 py-1 text-slate-400 hover:text-slate-200 transition cursor-pointer select-none group min-w-0">
      <button
        type="button"
        onClick={onToggle}
        className="flex items-center gap-1.5 text-[10px] font-bold uppercase tracking-wider focus:outline-none cursor-pointer truncate min-w-0"
      >
        <svg
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth="2.5"
          className={`h-3 w-3 shrink-0 transition-transform duration-200 ${isCollapsed ? "-rotate-90 text-slate-500" : "rotate-0 text-slate-400"}`}
        >
          <path strokeLinecap="round" strokeLinejoin="round" d="M19 9l-7 7-7-7" />
        </svg>
        <span className="truncate">{title}</span>
      </button>

      {actionButton}
    </div>
  );
}


interface SidebarNavItemProps {
  label: string;
  count?: number;
  isActive: boolean;
  onClick: () => void;
  icon?: string;
  badgeColor?: string;
  comingSoon?: boolean;
}

function SidebarNavItem({
  label,
  count,
  isActive,
  onClick,
  icon,
  badgeColor = "bg-white/5 text-slate-400 border border-white/5",
  comingSoon = false,
}: SidebarNavItemProps) {
  if (comingSoon) {
    return (
      <button
        type="button"
        disabled
        title={`${label} — coming soon`}
        className="flex w-full items-center justify-between rounded-lg px-2.5 py-1.5 text-left text-xs font-medium min-w-0 cursor-not-allowed text-slate-500/75"
      >
        <div className="flex items-center gap-2 truncate min-w-0">
          {icon && <span className="text-[11px] shrink-0 opacity-45">{icon}</span>}
          <span className="truncate">{label}</span>
        </div>
        <span className="shrink-0 ml-1.5 text-[10px] font-medium text-slate-600">
          Soon
        </span>
      </button>
    );
  }

  return (
    <button
      type="button"
      onClick={onClick}
      title={label}
      className={[
        "flex w-full items-center justify-between rounded-lg px-2.5 py-1.5 text-left text-xs transition-colors duration-150 cursor-pointer min-w-0 border",
        isActive
          ? "bg-blue-500/[0.13] text-blue-200 font-semibold border-blue-500/25 shadow-xs shadow-blue-950/40"
          : "border-transparent hover:bg-white/[0.045] hover:text-slate-100 text-slate-300 font-medium",
      ].join(" ")}
    >
      <div className="flex items-center gap-2 truncate min-w-0">
        {icon && <span className="text-[11px] shrink-0 opacity-90">{icon}</span>}
        <span className="truncate">{label}</span>
      </div>
      {typeof count === "number" && count > 0 && (
        <span className={`rounded-full px-1.5 py-0.5 text-[10px] font-semibold tabular-nums shrink-0 ml-1.5 ${badgeColor}`}>
          {count}
        </span>
      )}
    </button>
  );
}
