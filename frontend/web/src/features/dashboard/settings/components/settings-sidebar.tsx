"use client";

import { useState } from "react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import {
  DEFAULT_SETTINGS_TAB,
  SETTINGS_NAV_GROUPS,
  visibleSettingsNav,
  type SettingsNavGroup,
} from "../settings-nav";
import { SettingsIcon } from "./ui/settings-icon";
import { useSetupChecklist } from "../../home/use-setup-checklist";
import { LockKeyhole } from "lucide-react";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";
import { SETTINGS_TAB_FEATURES } from "@/constants/plan-features";

function ComingSoonBadge() {
  return (
    <span className="ml-auto shrink-0 rounded-md border border-orange-500/20 bg-orange-500/10 px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wide text-orange-400">
      Coming soon
    </span>
  );
}

export function SettingsSidebar() {
  const searchParams = useSearchParams();
  const activeTab = searchParams.get("tab") || DEFAULT_SETTINGS_TAB;
  const { can, canAny, isLoading } = usePermissions();
  const canManageBilling = can(PERMISSIONS.settings.billing);
  const plan = useSubscriptionEntitlements();

  // Chỉ hiện tab người dùng mở được; lúc đang tải quyền hiển thị skeleton để không lóe tab bị chặn / coming soon.
  const groups: SettingsNavGroup[] = isLoading ? [] : visibleSettingsNav(canAny);

  // Accordion: mở sẵn nhóm Workspace và nhóm chứa tab đang chọn.
  const [openGroups, setOpenGroups] = useState<Record<string, boolean>>(() => {
    const activeGroup = SETTINGS_NAV_GROUPS.find((g) => g.items?.some((item) => item.tabKey === activeTab));
    return { Workspace: true, ...(activeGroup ? { [activeGroup.name]: true } : {}) };
  });

  const toggleGroup = (groupName: string) => {
    setOpenGroups((prev) => ({
      ...prev,
      [groupName]: !prev[groupName],
    }));
  };

  const [setupExpanded, setSetupExpanded] = useState(false);
  const setup = useSetupChecklist();
  const progressPercent = Math.round((setup.completedCount / setup.total) * 100);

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

        {isLoading ? (
          <div className="space-y-2 px-2 pt-2" aria-busy="true" aria-label="Loading settings menu">
            {Array.from({ length: 6 }).map((_, idx) => (
              <div
                key={idx}
                className="h-9 w-full animate-pulse rounded-xl bg-white/[0.04]"
              />
            ))}
          </div>
        ) : (
          groups.map((group) => {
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
                    const requiredFeature = SETTINGS_TAB_FEATURES[item.tabKey];
                    const planLocked = Boolean(
                      requiredFeature && !plan.loading && plan.entitlements && !plan.hasFeature(requiredFeature),
                    );
                    if (planLocked && !canManageBilling) {
                      return (
                        <div
                          key={item.id}
                          aria-disabled="true"
                          title="Not included in your workspace's current plan. Contact a workspace owner to upgrade."
                          className="relative flex cursor-not-allowed select-none items-center gap-3 rounded-lg px-3 py-2 text-[14px] text-slate-500 opacity-60"
                        >
                          {item.icon && (
                            <span className="text-slate-600">
                              <SettingsIcon name={item.icon} />
                            </span>
                          )}
                          <span>{item.name}</span>
                          <span className="ml-auto text-slate-400">
                            <LockKeyhole className="h-3.5 w-3.5" />
                          </span>
                        </div>
                      );
                    }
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
                        {planLocked && (
                          <span title="Available on another plan" className="ml-auto text-violet-300">
                            <LockKeyhole className="h-3.5 w-3.5" />
                          </span>
                        )}
                        {item.comingSoon && <ComingSoonBadge />}
                      </Link>
                    );
                  })}
                </div>
              )}
            </div>
          );
        })
        )}
      </div>

      {setup.visible && setup.ready && !setup.allDone && (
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
                {setup.completedCount}/{setup.total}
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
                {setup.steps.find((step) => !step.completed)?.title}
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
            {setup.steps.map((step) => (
              <Link
                key={step.id}
                href={step.href}
                onClick={(e) => e.stopPropagation()}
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
                  {step.title}
                </span>
              </Link>
            ))}
          </div>
        </div>
      </div>
      )}
    </div>
  );
}
