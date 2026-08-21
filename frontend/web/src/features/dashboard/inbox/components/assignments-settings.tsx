"use client";

import React, { useState } from "react";
import { AssignmentsGeneralTab } from "./assignments-general-tab";
import { AssignmentsWorkloadTab } from "./assignments-workload-tab";
import { AssignmentsTeammateLimitTab } from "./assignments-teammate-limit-tab";

type TabKey = "general" | "workload" | "limit";

export function AssignmentsSettings() {
    const [activeTab, setActiveTab] = useState<TabKey>("general");

    return (
        <div className="flex-1 flex flex-col overflow-hidden bg-[#090a0d] text-white">
            {/* Tab Navigation Header */}
            <div className="px-8 pt-6 pb-2 border-b border-white/5">
                <h1 className="text-xl font-bold tracking-tight text-white mb-4">Assignments Settings</h1>
                <div className="flex gap-6 text-xs font-semibold text-slate-400">
                    <button
                        onClick={() => setActiveTab("general")}
                        className={`pb-3 border-b-2 hover:text-white transition ${activeTab === "general" ? "border-indigo-500 text-white" : "border-transparent"
                            }`}
                    >
                        General
                    </button>
                    <button
                        onClick={() => setActiveTab("workload")}
                        className={`pb-3 border-b-2 hover:text-white transition ${activeTab === "workload" ? "border-indigo-500 text-white" : "border-transparent"
                            }`}
                    >
                        Workload management
                    </button>
                    <button
                        onClick={() => setActiveTab("limit")}
                        className={`pb-3 border-b-2 hover:text-white transition ${activeTab === "limit" ? "border-indigo-500 text-white" : "border-transparent"
                            }`}
                    >
                        Teammate assignment limit
                    </button>
                </div>
            </div>

            {/* Tab Contents */}
            <div className="flex-1 overflow-y-auto p-8">
                <div className="max-w-4xl space-y-6">
                    {activeTab === "general" && <AssignmentsGeneralTab />}
                    {activeTab === "workload" && <AssignmentsWorkloadTab />}
                    {activeTab === "limit" && <AssignmentsTeammateLimitTab />}
                </div>
            </div>
        </div>
    );
}
