"use client";

import React, { useEffect, useState } from "react";
import { AssignmentsGeneralTab } from "./assignments-general-tab";
import { AssignmentsTeammateLimitTab } from "./assignments-teammate-limit-tab";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";

type TabKey = "general" | "limit";

export function AssignmentsSettings() {
  const { can } = usePermissions();
  const canGeneral = can(PERMISSIONS.settings.teams);
  const canLimit = can(PERMISSIONS.inbox.workloadManage);

  const [activeTab, setActiveTab] = useState<TabKey>(() =>
    canGeneral ? "general" : "limit",
  );

  useEffect(() => {
    if (!canGeneral && canLimit && activeTab === "general") {
      setActiveTab("limit");
    } else if (canGeneral && !canLimit && activeTab === "limit") {
      setActiveTab("general");
    }
  }, [canGeneral, canLimit, activeTab]);

  return (
    <div className="flex flex-1 flex-col overflow-hidden bg-[#090a0d] text-white">
      {/* Tab Navigation Header */}
      <div className="shrink-0 border-b border-white/5 px-8 pt-6">
        <h1 className="mb-1 text-lg font-bold tracking-tight text-white">
          Assignments Settings
        </h1>
        <p className="mb-4 text-xs text-slate-400">
          Configure default inbox routing, auto-assignment on reply, agent
          presence, and teammate workload limits.
        </p>
        <div className="flex gap-6 text-xs font-semibold">
          {canGeneral && (
            <button
              type="button"
              onClick={() => setActiveTab("general")}
              className={`cursor-pointer border-b-2 pb-3 transition ${
                activeTab === "general"
                  ? "border-orange-500 text-white"
                  : "border-transparent text-slate-400 hover:text-slate-200"
              }`}
            >
              General
            </button>
          )}
          {canLimit && (
            <button
              type="button"
              onClick={() => setActiveTab("limit")}
              className={`cursor-pointer border-b-2 pb-3 transition ${
                activeTab === "limit"
                  ? "border-orange-500 text-white"
                  : "border-transparent text-slate-400 hover:text-slate-200"
              }`}
            >
              Teammate assignment limit
            </button>
          )}
        </div>
      </div>

      {/* Tab Contents */}
      <div className="flex-1 overflow-y-auto p-8">
        <div className="max-w-4xl space-y-6">
          {activeTab === "general" && canGeneral && <AssignmentsGeneralTab />}
          {activeTab === "limit" && canLimit && <AssignmentsTeammateLimitTab />}
        </div>
      </div>
    </div>
  );
}
