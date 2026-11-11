"use client";

import React, { useState, useMemo, useEffect, useRef } from "react";
import { Can } from "@/components/auth/can";
import { UserPermissionState } from "@/hooks/use-permissions";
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
}

export function InboxSidebar({ inboxCategory, onSelectCategory, user, realtimeRefreshKey }: InboxSidebarProps) {
  const [searchQuery, setSearchQuery] = useState("");
  const [summaryData, setSummaryData] = useState<SidebarSummaryResponse | null>(null);
  const searchInputRef = useRef<HTMLInputElement>(null);
  const currentUser = useAuthStore((state) => state.user);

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
    const memberId = currentUser?.agentId || currentUser?.id;
    if (!memberId) return;

    const tenantId = currentUser?.lastActiveTenantId;

    const fetchSummary = async () => {
      try {
        const data = await conversationService.getSidebarSummary(memberId, tenantId);
        setSummaryData(data);
      } catch (error) {
        console.error("Failed to fetch sidebar summary:", error);
      }
    };
    fetchSummary();
  }, [currentUser?.agentId, currentUser?.id, currentUser?.lastActiveTenantId, realtimeRefreshKey]);

  const normalizedQuery = searchQuery.trim().toLowerCase();
  const matchesQuery = (label: string) => {
    if (!normalizedQuery) return true;
    return label.toLowerCase().includes(normalizedQuery);
  };

  return (
    <section className="flex flex-col bg-[#090a0d] border-r border-white/5 p-3 overflow-y-auto no-scrollbar w-full shrink-0 text-slate-300 min-w-0">
      {/* Header & Search Bar với Ctrl+K */}
      <div className="flex items-center justify-between px-2 pb-3 pt-1">
        <h2 className="text-base font-bold text-white truncate">Inbox</h2>
        <button className="flex h-7 w-7 items-center justify-center rounded-lg bg-indigo-600 text-white hover:bg-indigo-500 cursor-pointer">+</button>
      </div>

      <div className="relative mb-4 px-1">
        <input
          ref={searchInputRef}
          type="text"
          value={searchQuery}
          onChange={(e) => setSearchQuery(e.target.value)}
          placeholder="Search inbox views..."
          className="w-full rounded-xl bg-white/5 border border-white/8 pl-8 pr-12 py-1.5 text-xs text-white placeholder-slate-500 outline-none focus:border-indigo-500/50"
        />
        <span className="absolute left-3.5 top-1/2 -translate-y-1/2 text-slate-500 text-xs pointer-events-none">⌕</span>
      </div>

      <div className="space-y-4 min-w-0">
        {/* LẶP TỰ ĐỘNG THEO TẤT CẢ CÁC SECTION TRONG FILE CONFIG */}
        {SIDEBAR_SECTIONS.map((section) => (
          <Can key={section.key} permission={section.permission || "inbox:view_assigned_to_me"} user={user}>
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
        title={`${label} is coming soon`}
        className="flex w-full items-center justify-between rounded-xl px-2.5 py-1.5 text-left text-xs font-medium min-w-0 cursor-not-allowed text-slate-500"
      >
        <div className="flex items-center gap-2 truncate min-w-0">
          {icon && <span className="text-[11px] shrink-0 opacity-60">{icon}</span>}
          <span className="truncate">{label}</span>
        </div>
        <span className="shrink-0 ml-1 rounded-md border border-orange-500/20 bg-orange-500/10 px-1.5 py-0.5 text-[9px] font-semibold uppercase tracking-wide text-orange-400">
          Coming soon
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
        "flex w-full items-center justify-between rounded-xl px-2.5 py-1.5 text-left text-xs font-medium transition-all duration-200 ease-out cursor-pointer min-w-0 active:scale-[0.98]",
        isActive
          ? "bg-indigo-600/15 text-indigo-300 font-semibold  border-indigo-500/30 shadow-sm shadow-indigo-500/10"
          : "hover:bg-white/5 hover:text-white hover:translate-x-0.5 text-slate-300",
      ].join(" ")}
    >
      <div className="flex items-center gap-2 truncate min-w-0">
        {icon && <span className="text-[11px] shrink-0">{icon}</span>}
        <span className="truncate">{label}</span>
      </div>
      {typeof count === "number" && count > 0 && (
        <span className={`rounded-full px-1.5 py-0.5 text-[10px] font-bold tabular-nums shrink-0 ml-1 ${badgeColor}`}>
          {count}
        </span>
      )}
    </button>
  );
}
