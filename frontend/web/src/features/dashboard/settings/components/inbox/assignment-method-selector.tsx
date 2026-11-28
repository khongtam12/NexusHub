"use client";

import React from "react";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";

export type AssignmentMethod = "MANUAL" | "ROUND_ROBIN" | "BALANCED";

interface AssignmentMethodSelectorProps {
  assignmentMethod: AssignmentMethod;
  onSelectMethod: (method: AssignmentMethod) => void;
  onOpenPlanModal: () => void;
}

export const AssignmentMethodSelector: React.FC<AssignmentMethodSelectorProps> = ({
  assignmentMethod,
  onSelectMethod,
  onOpenPlanModal,
}) => {
  const { hasPermission } = usePermissions();
  const canManageRoundRobin = hasPermission(PERMISSIONS.inbox.roundRobin);
  const canManageBalanced = hasPermission(PERMISSIONS.inbox.workloadManage);

  return (
    <div className="space-y-3 pt-2">
      <h3 className="text-xs font-bold text-white">Choose an assignment method</h3>

      {/* Sub-card Container Holding the 3 Columns with vertical dividers */}
      <div className="rounded-xl border border-white/10 bg-[#232632] p-5">
        <div className="grid grid-cols-1 md:grid-cols-3 gap-6 divide-y md:divide-y-0 md:divide-x divide-white/10">
          {/* Manual Option */}
          <div
            onClick={() => onSelectMethod("MANUAL")}
            className="cursor-pointer space-y-3 text-center px-2 py-2 flex flex-col items-center justify-start group"
          >
            <div
              className={
                assignmentMethod === "MANUAL"
                  ? "flex h-9 w-9 items-center justify-center rounded-full transition bg-indigo-600 text-white shadow-lg shadow-indigo-500/30"
                  : "flex h-9 w-9 items-center justify-center rounded-full transition bg-white/5 text-slate-400 group-hover:text-white"
              }
            >
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2.5} className="h-4.5 w-4.5" aria-hidden="true">
                <path strokeLinecap="round" strokeLinejoin="round" d="M15 15l-2 5L9 9l11 4-5 2zm0 0l5 5" />
              </svg>
            </div>
            <div>
              <h4 className={assignmentMethod === "MANUAL" ? "text-xs font-bold text-indigo-400" : "text-xs font-bold text-white"}>
                Manual
              </h4>
              <p className="mt-1.5 text-[11px] text-slate-400 leading-relaxed">
                Conversations must be manually assigned to your teammates.
              </p>
            </div>
          </div>

          {/* Round Robin Option */}
          <div
            onClick={() => {
              if (canManageRoundRobin) onSelectMethod("ROUND_ROBIN");
            }}
            title={
              canManageRoundRobin
                ? undefined
                : "Requires 'Can manage Round Robin assignment' permission"
            }
            className={`space-y-3 text-center px-2 py-2 flex flex-col items-center justify-start group pt-4 md:pt-2 ${
              canManageRoundRobin
                ? "cursor-pointer"
                : "cursor-not-allowed opacity-45"
            }`}
          >
            <div
              className={
                assignmentMethod === "ROUND_ROBIN"
                  ? "flex h-9 w-9 items-center justify-center rounded-full transition bg-indigo-600 text-white shadow-lg shadow-indigo-500/30"
                  : "flex h-9 w-9 items-center justify-center rounded-full transition bg-white/5 text-slate-400 group-hover:text-white"
              }
            >
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2.5} className="h-4.5 w-4.5" aria-hidden="true">
                <path strokeLinecap="round" strokeLinejoin="round" d="M4 4v5h.582m15.356 2A8.001 8.001 0 004.582 9m0 0H9m11 11v-5h-.581m0 0a8.003 8.003 0 01-15.357-2m15.357 2H15" />
              </svg>
            </div>
            <div>
              <div className="flex items-center justify-center gap-1.5">
                <h4 className={assignmentMethod === "ROUND_ROBIN" ? "text-xs font-bold text-indigo-400" : "text-xs font-bold text-white"}>
                  Round robin
                </h4>
                {!canManageRoundRobin && (
                  <span className="rounded-full bg-white/10 px-1.5 py-0.5 text-[9px] font-medium text-slate-400">
                    Locked
                  </span>
                )}
              </div>
              <p className="mt-1.5 text-[11px] text-slate-400 leading-relaxed">
                Conversations are automatically assigned to teammates in sequential order.
              </p>
            </div>
          </div>

          {/* Balanced Option */}
          <div
            onClick={() => {
              if (canManageBalanced) onSelectMethod("BALANCED");
            }}
            title={
              canManageBalanced
                ? undefined
                : "Requires 'Can manage Balanced assignment and Workload management' permission"
            }
            className={`space-y-3 text-center px-2 py-2 flex flex-col items-center justify-start group pt-4 md:pt-2 ${
              canManageBalanced
                ? "cursor-pointer"
                : "cursor-not-allowed opacity-45"
            }`}
          >
            <div
              className={
                assignmentMethod === "BALANCED"
                  ? "flex h-9 w-9 items-center justify-center rounded-full transition bg-indigo-600 text-white shadow-lg shadow-indigo-500/30"
                  : "flex h-9 w-9 items-center justify-center rounded-full transition bg-white/5 text-slate-400 group-hover:text-white"
              }
            >
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2.5} className="h-4.5 w-4.5" aria-hidden="true">
                <path strokeLinecap="round" strokeLinejoin="round" d="M8 7h12m0 0l-4-4m4 4l-4 4m0 6H4m0 0l4 4m-4-4l4-4" />
              </svg>
            </div>
            <div>
              <div className="flex items-center justify-center gap-1.5">
                <h4 className={assignmentMethod === "BALANCED" ? "text-xs font-bold text-indigo-400" : "text-xs font-bold text-white"}>
                  Balanced
                </h4>
                {!canManageBalanced ? (
                  <span className="rounded-full bg-white/10 px-1.5 py-0.5 text-[9px] font-medium text-slate-400">
                    Locked
                  </span>
                ) : (
                  <span className="rounded-full bg-indigo-500/20 px-2 py-0.5 text-[9px] font-bold text-indigo-300 border border-indigo-500/30">
                    Get feature
                  </span>
                )}
              </div>
              <p className="mt-1.5 text-[11px] text-slate-400 leading-relaxed">
                Conversations are automatically assigned to the teammate with the fewest open conversations.
              </p>
            </div>
          </div>
        </div>
      </div>

      {/* Ghi chú dưới Balanced Method (chỉ xuất hiện khi chọn BALANCED) */}
      {assignmentMethod === "BALANCED" && (
        <p className="text-[11px] text-slate-400 mt-2">
          This method does not assign conversations to teammates when the active conversations in their inbox exceed the{" "}
          <a
            href="#"
            onClick={(e) => {
              e.preventDefault();
              onOpenPlanModal();
            }}
            className="text-slate-300 underline font-medium hover:text-white"
          >
            assignment limit
          </a>.
        </p>
      )}
    </div>
  );
};
