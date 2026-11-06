"use client";

import { useState } from "react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { SettingsIcon } from "./ui/settings-icon";

interface SidebarItem {
  id: string;
  name: string;
  tabKey: string;
  icon?: string;
  /** Chưa có trang cấu hình — hiển thị badge "Coming soon" */
  comingSoon?: boolean;
}

interface SidebarGroup {
  name: string;
  iconName?: string;
  items?: SidebarItem[];
  /** Cả nhóm chưa có tính năng — hiển thị badge "Coming soon" */
  comingSoon?: boolean;
}

function ComingSoonBadge() {
  return (
    <span className="ml-auto shrink-0 rounded-md border border-orange-500/20 bg-orange-500/10 px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wide text-orange-400">
      Coming soon
    </span>
  );
}

export function SettingsSidebar() {
  const searchParams = useSearchParams();
  const activeTab = searchParams.get("tab") || "general";

  // Accordion open/close states
  const [openGroups, setOpenGroups] = useState<Record<string, boolean>>({
    Workspace: true,
    Subscription: false,
    Channels: false,
    Inbox: false,
    "AI & Automation": false,
    Integrations: false,
    Data: false,
  });

  const toggleGroup = (groupName: string) => {
    setOpenGroups((prev) => ({
      ...prev,
      [groupName]: !prev[groupName],
    }));
  };

  // State for setup checklist card at the bottom
  const [setupExpanded, setSetupExpanded] = useState(false);
  const [setupSteps, setSetupSteps] = useState([
    { id: "step1", text: "Create your workspace", completed: true },
    { id: "step2", text: "Invite teammate members", completed: false },
    { id: "step3", text: "Connect inbox channel", completed: false },
    { id: "step4", text: "Add brand details", completed: false },
  ]);

  const toggleStep = (id: string, e: React.MouseEvent) => {
    e.stopPropagation(); // Avoid expanding/collapsing card on checkbox click
    setSetupSteps((prev) =>
      prev.map((step) => (step.id === id ? { ...step, completed: !step.completed } : step))
    );
  };

  const completedCount = setupSteps.filter((s) => s.completed).length;
  const progressPercent = Math.round((completedCount / setupSteps.length) * 100);

  const groups: SidebarGroup[] = [
    {
      name: "Workspace",
      items: [
        { id: "general", name: "General", tabKey: "general", icon: "general" },
        { id: "teammates", name: "Teammates", tabKey: "teammates", icon: "teammates" },
        { id: "owners", name: "Workspace owners", tabKey: "owners", icon: "owners" },
        { id: "hours", name: "Office hours", tabKey: "hours", icon: "hours" },
        { id: "brands", name: "Brands", tabKey: "brands", icon: "brands" },
        { id: "security", name: "Security", tabKey: "security", icon: "security" },
        { id: "multilingual", name: "Multilingual", tabKey: "multilingual", icon: "multilingual", comingSoon: true },

      ],
    },
    { name: "Subscription", comingSoon: true },
    {
      name: "Channels", items: [
        { id: "web-widget", name: "Web Widget", tabKey: "web-widget" },
        { id: "email", name: "Email", tabKey: "email" },
        { id: "whatsapp", name: "WhatsApp", tabKey: "whatsapp", comingSoon: true },
        { id: "facebook", name: "Facebook", tabKey: "facebook" },
        { id: "instagram", name: "Instagram", tabKey: "instagram", comingSoon: true },
        { id: "telegram", name: "Telegram", tabKey: "telegram" },
        { id: "viber", name: "Viber", tabKey: "viber", comingSoon: true },
        { id: "tiktok", name: "TikTok", tabKey: "tiktok", comingSoon: true },
        { id: "line", name: "Line", tabKey: "line", comingSoon: true },
        { id: "wechat", name: "WeChat", tabKey: "wechat", comingSoon: true },
      ]
    },

    {
      name: "Inbox", items: [
        { id: "team-inbox", name: "Team Inboxes", tabKey: "team-inbox" },
        { id: "assignments", name: "Assignments", tabKey: "assignments" },
        { id: "macros", name: "Macros", tabKey: "macros", comingSoon: true },
        { id: "tickets", name: "Tickets", tabKey: "tickets", comingSoon: true },
        { id: "slas", name: "SLAs", tabKey: "slas", comingSoon: true }
      ]
    },
    { name: "AI & Automation", comingSoon: true },
    { name: "Integrations", comingSoon: true },
    {
      name: "Data", items: [
        { id: "tags", name: "Tags", tabKey: "tags" },
        { id: "attributes", name: "Attributes", tabKey: "attributes" },
      ]
    },

  ];

  return (
    <div className="flex h-full w-[260px] shrink-0 flex-col border-r border-[#1e202c]/80 bg-[#0d0e12] select-none">
      {/* Settings Title */}
      <div className="px-6 py-5">
        <h2 className="text-xl font-bold tracking-tight text-white">Settings</h2>
      </div>

      {/* Navigation Scrollable Panel */}
      <div className="flex-1 overflow-y-auto px-3 py-1 space-y-1">
        <Link
          href="/dashboard"
          className="flex items-center gap-3 rounded-xl px-3 py-2 text-[14px] font-medium  hover:bg-white/5 hover:text-white transition duration-150"
        >
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" className="h-4 w-4 text-slate-500">
            <polyline points="15 18 9 12 15 6" />
          </svg>
          Home
        </Link>

        {groups.map((group) => {
          const hasItems = !!group.items;
          const isOpen = openGroups[group.name];

          return (
            <div key={group.name} className="flex flex-col">
              {/* Group Trigger */}
              <button
                type="button"
                onClick={() => toggleGroup(group.name)}
                className="flex w-full items-center justify-between rounded-xl px-3 py-2.5 text-[14px] font-semibold  hover:bg-white/5 hover:text-white transition"
              >
                <span>{group.name}</span>
                {group.comingSoon && <ComingSoonBadge />}
                {hasItems && (
                <span className="ml-2">
                  <svg
                    viewBox="0 0 24 24"
                    fill="none"
                    stroke="currentColor"
                    strokeWidth="2.5"
                    strokeLinecap="round"
                    strokeLinejoin="round"
                    className={[
                      "h-3.5 w-3.5 transition-transform duration-200",
                      isOpen ? "rotate-90 " : "rotate-0",
                    ].join(" ")}
                  >
                    <polyline points="9 18 15 12 9 6" />
                  </svg>
                </span>
                )}
              </button>

              {/* Group Items Accordion */}
              {hasItems && (
                <div
                  className={[
                    "overflow-hidden transition-[max-height] duration-300 ease-in-out pl-2 space-y-0.5",
                    isOpen ? "max-h-[500px]" : "max-h-0",
                  ].join(" ")}
                >
                  {group.items?.map((item) => {
                    const isActive = activeTab === item.tabKey;
                    return (
                      <Link
                        key={item.id}
                        href={`/dashboard/settings?tab=${item.tabKey}`}
                        className={[
                          "flex items-center gap-3 rounded-lg px-3 py-2 text-[14px] transition duration-150 relative",
                          isActive
                            ? "bg-white/10 text-white font-medium shadow-[0_0_0_1px_rgba(255,255,255,0.05)]"
                            : " hover:bg-white/5 hover:text-white",
                        ].join(" ")}
                      >
                        {item.icon && (
                          <span className={isActive ? "text-white" : "text-slate-500"}>
                            <SettingsIcon name={item.icon} />
                          </span>
                        )}
                        <span>{item.name}</span>
                        {item.comingSoon && <ComingSoonBadge />}
                      </Link>
                    );
                  })}
                </div>
              )}
            </div>
          );
        })}
      </div>

      {/* Get Set Up Widget Footer */}
      <div className="p-4 border-t border-[#1e202c]/50 bg-[#0d0e12]">
        <div
          onClick={() => setSetupExpanded((e) => !e)}
          className={[
            "group/setup rounded-2xl border border-white/5 bg-[#14151b] p-3.5 cursor-pointer transition-all duration-200 hover:bg-white/5 select-none",
            setupExpanded ? "ring-1 ring-white/10 shadow-lg" : "",
          ].join(" ")}
        >
          {/* Card Header */}
          <div className="flex items-center gap-3">
            {/* Live Progress Ring */}
            <div className="relative flex h-8 w-8 shrink-0 items-center justify-center">
              <svg className="absolute h-full w-full -rotate-95">
                <circle
                  cx="16"
                  cy="16"
                  r="13"
                  className="stroke-slate-800"
                  strokeWidth="2.5"
                  fill="transparent"
                />
                <circle
                  cx="16"
                  cy="16"
                  r="13"
                  className="stroke-orange-500 transition-all duration-500"
                  strokeWidth="2.5"
                  fill="transparent"
                  strokeDasharray={81.68}
                  strokeDashoffset={81.68 - (81.68 * progressPercent) / 100}
                />
              </svg>
              <span className="text-[10px] font-bold text-slate-300">
                {completedCount}/{setupSteps.length}
              </span>
            </div>

            <div className="flex-1 min-w-0">
              <div className="flex items-center justify-between gap-1">
                <span className="block text-[13px] font-bold text-white leading-none">Get set up</span>
                <span className="text-slate-500 group-hover/setup:text-white transition">
                  <svg
                    viewBox="0 0 24 24"
                    fill="none"
                    stroke="currentColor"
                    strokeWidth="3"
                    strokeLinecap="round"
                    strokeLinejoin="round"
                    className={[
                      "h-3.5 w-3.5 transition-transform duration-200",
                      setupExpanded ? "rotate-180" : "rotate-0",
                    ].join(" ")}
                  >
                    <polyline points="18 15 12 9 6 15" />
                  </svg>
                </span>
              </div>
              <span className="mt-1 block truncate text-xs text-slate-400">
                Set up channels to connect with users
              </span>
            </div>
          </div>

          {/* Checklist Items Accordion */}
          <div
            className={[
              "overflow-hidden transition-all duration-300 ease-in-out space-y-2",
              setupExpanded ? "mt-3.5 max-h-[250px] opacity-100" : "max-h-0 opacity-0",
            ].join(" ")}
          >
            <div className="h-px bg-white/5 my-2" />
            {setupSteps.map((step) => (
              <div
                key={step.id}
                onClick={(e) => toggleStep(step.id, e)}
                className="flex items-center gap-3 px-1 py-0.5 rounded hover:bg-white/5 transition"
              >
                <div
                  className={[
                    "flex h-4 w-4 shrink-0 items-center justify-center rounded border transition",
                    step.completed
                      ? "border-orange-500 bg-orange-500 text-white"
                      : "border-slate-700 bg-[#0d0e12] text-transparent hover:border-slate-600",
                  ].join(" ")}
                >
                  {step.completed && (
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="4" className="h-2.5 w-2.5">
                      <polyline points="20 6 9 17 4 12" />
                    </svg>
                  )}
                </div>
                <span
                  className={[
                    "text-xs leading-none transition-all",
                    step.completed ? "text-slate-500 line-through" : "text-slate-300",
                  ].join(" ")}
                >
                  {step.text}
                </span>
              </div>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
}
