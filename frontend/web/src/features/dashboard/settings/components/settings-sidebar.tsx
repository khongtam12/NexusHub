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
    </div>
  );
}
