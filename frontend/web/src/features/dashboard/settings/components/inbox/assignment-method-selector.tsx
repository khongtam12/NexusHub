"use client";

import React from "react";
import { usePermissions } from "@/hooks/use-permissions";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";
import { PERMISSIONS } from "@/constants/permission-keys";

export type AssignmentMethod = "MANUAL" | "ROUND_ROBIN" | "BALANCED";

interface AssignmentMethodSelectorProps {
  assignmentMethod: AssignmentMethod;
  onSelectMethod: (method: AssignmentMethod) => void;
  onOpenPlanModal: () => void;
}

export const AssignmentMethodSelector: React.FC<
  AssignmentMethodSelectorProps
> = ({ assignmentMethod, onSelectMethod, onOpenPlanModal }) => {
  const { hasPermission } = usePermissions();
  const {
    entitlements,
    hasFeature,
    loading: planLoading,
    error: planError,
    refresh: refreshPlan,
  } = useSubscriptionEntitlements();
  const canManageRoundRobin = hasPermission(PERMISSIONS.inbox.roundRobin);
  const canManageBalanced = hasPermission(PERMISSIONS.inbox.workloadManage);
  const planUnverified = !planLoading && (Boolean(planError) || !entitlements);
  const planHasRoundRobin =
    planLoading || planUnverified || hasFeature("ROUND_ROBIN_ASSIGNMENT");
  const planHasBalanced =
    planLoading || planUnverified || hasFeature("BALANCED_ASSIGNMENT");
  const roundRobinPaused =
    !planUnverified && assignmentMethod === "ROUND_ROBIN" && !planHasRoundRobin;
  const balancedPaused =
    !planUnverified && assignmentMethod === "BALANCED" && !planHasBalanced;

  return (
    <div className="space-y-3 pt-2">
      <div className="flex flex-wrap items-center gap-2">
        <h3 className="text-xs font-bold text-white">
          Choose an assignment method
        </h3>
        {(roundRobinPaused || balancedPaused) && (
          <span className="inline-flex items-center rounded-full border border-amber-500/35 bg-amber-500/15 px-2 py-0.5 text-[10px] font-semibold text-amber-200">
            Paused — Requires Advanced
          </span>
        )}
      </div>
      {planUnverified && (
        <div className="flex items-center justify-between gap-2 rounded-xl border border-white/10 bg-white/[0.04] px-3.5 py-2 text-[11px] text-slate-300">
          <span>
            Unable to verify plan access for assignment methods right now.
          </span>
          <button
            type="button"
            onClick={() => void refreshPlan()}
            className="shrink-0 rounded-md border border-white/15 bg-white/5 px-2.5 py-1 text-[11px] font-medium text-white transition hover:bg-white/10 cursor-pointer"
          >
            Retry
          </button>
        </div>
      )}
      {(roundRobinPaused || balancedPaused) && (
        <p className="rounded-xl border border-amber-500/25 bg-amber-500/10 px-3.5 py-2.5 text-[11px] leading-4 text-amber-200">
          Your saved{" "}
          <strong className="text-white">
            {roundRobinPaused ? "Round robin" : "Balanced"}
          </strong>{" "}
          configuration is preserved, but automatic assignment is currently
          paused and falling back to{" "}
          <strong className="text-white">Manual</strong> on your current plan.
          Upgrade to Advanced to resume automatically.
        </p>
      )}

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
              <svg
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth={2.5}
                className="h-4.5 w-4.5"
                aria-hidden="true"
              >
                <path
                  strokeLinecap="round"
                  strokeLinejoin="round"
                  d="M15 15l-2 5L9 9l11 4-5 2zm0 0l5 5"
                />
              </svg>
            </div>
            <div>
              <h4
                className={
                  assignmentMethod === "MANUAL"
                    ? "text-xs font-bold text-indigo-400"
                    : "text-xs font-bold text-white"
                }
              >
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
              if (!canManageRoundRobin || planLoading || planUnverified) return;
              if (!planHasRoundRobin) {
                onOpenPlanModal();
                return;
              }
              onSelectMethod("ROUND_ROBIN");
            }}
            title={
              !canManageRoundRobin
                ? "Requires 'Can manage Round Robin assignment' permission"
                : planLoading
                  ? "Checking workspace plan access..."
                  : planUnverified
                    ? "Unable to verify plan access right now"
                    : !planHasRoundRobin
                      ? "Requires Advanced plan — click to view upgrade options"
                      : undefined
            }
            className={`space-y-3 text-center px-2 py-2 flex flex-col items-center justify-start group pt-4 md:pt-2 ${
              canManageRoundRobin && !planLoading && !planUnverified && planHasRoundRobin
                ? "cursor-pointer"
                : canManageRoundRobin && !planLoading && !planUnverified && !planHasRoundRobin
                  ? "cursor-pointer opacity-70"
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
              <svg
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth={2.5}
                className="h-4.5 w-4.5"
                aria-hidden="true"
              >
                <path
                  strokeLinecap="round"
                  strokeLinejoin="round"
                  d="M4 4v5h.582m15.356 2A8.001 8.001 0 004.582 9m0 0H9m11 11v-5h-.581m0 0a8.003 8.003 0 01-15.357-2m15.357 2H15"
                />
              </svg>
            </div>
            <div>
              <div className="flex items-center justify-center gap-1.5 flex-wrap">
                <h4
                  className={
                    assignmentMethod === "ROUND_ROBIN"
                      ? "text-xs font-bold text-indigo-400"
                      : "text-xs font-bold text-white"
                  }
                >
                  Round robin
                </h4>
                {roundRobinPaused ? (
                  <span className="rounded-full border border-amber-500/35 bg-amber-500/15 px-1.5 py-0.5 text-[9px] font-semibold text-amber-200">
                    Paused · Advanced
                  </span>
                ) : !planHasRoundRobin ? (
                  <span className="rounded-full border border-white/10 bg-white/10 px-1.5 py-0.5 text-[9px] font-medium text-slate-300">
                    Requires Advanced
                  </span>
                ) : !canManageRoundRobin ? (
                  <span className="rounded-full bg-white/10 px-1.5 py-0.5 text-[9px] font-medium text-slate-400">
                    Locked
                  </span>
                ) : null}
              </div>
              <p className="mt-1.5 text-[11px] text-slate-400 leading-relaxed">
                Conversations are automatically assigned to teammates in
                sequential order.
              </p>
            </div>
          </div>

          {/* Balanced Option */}
          <div
            onClick={() => {
              if (!canManageBalanced || planLoading || planUnverified) return;
              if (!planHasBalanced) {
                onOpenPlanModal();
                return;
              }
              onSelectMethod("BALANCED");
            }}
            title={
              !canManageBalanced
                ? "Requires 'Can manage Balanced assignment and Workload management' permission"
                : planLoading
                  ? "Checking workspace plan access..."
                  : planUnverified
                    ? "Unable to verify plan access right now"
                    : !planHasBalanced
                      ? "Requires Advanced plan — click to view upgrade options"
                      : undefined
            }
            className={`space-y-3 text-center px-2 py-2 flex flex-col items-center justify-start group pt-4 md:pt-2 ${
              canManageBalanced && !planLoading && !planUnverified && planHasBalanced
                ? "cursor-pointer"
                : canManageBalanced && !planLoading && !planUnverified && !planHasBalanced
                  ? "cursor-pointer opacity-70"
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
              <svg
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth={2.5}
                className="h-4.5 w-4.5"
                aria-hidden="true"
              >
                <path
                  strokeLinecap="round"
                  strokeLinejoin="round"
                  d="M8 7h12m0 0l-4-4m4 4l-4 4m0 6H4m0 0l4 4m-4-4l4-4"
                />
              </svg>
            </div>
            <div>
              <div className="flex items-center justify-center gap-1.5 flex-wrap">
                <h4
                  className={
                    assignmentMethod === "BALANCED"
                      ? "text-xs font-bold text-indigo-400"
                      : "text-xs font-bold text-white"
                  }
                >
                  Balanced
                </h4>
                {balancedPaused ? (
                  <span className="rounded-full border border-amber-500/35 bg-amber-500/15 px-1.5 py-0.5 text-[9px] font-semibold text-amber-200">
                    Paused · Advanced
                  </span>
                ) : !planHasBalanced ? (
                  <span className="rounded-full border border-white/10 bg-white/10 px-1.5 py-0.5 text-[9px] font-medium text-slate-300">
                    Requires Advanced
                  </span>
                ) : !canManageBalanced ? (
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
                Conversations are automatically assigned to the teammate with
                the fewest open conversations.
              </p>
            </div>
          </div>
        </div>
      </div>

      {/* Ghi chú dưới Balanced Method (chỉ xuất hiện khi chọn BALANCED) */}
      {assignmentMethod === "BALANCED" && (
        <p className="text-[11px] text-slate-400 mt-2">
          This method does not assign conversations to teammates when the active
          conversations in their inbox exceed the{" "}
          <a
            href="#"
            onClick={(e) => {
              e.preventDefault();
              onOpenPlanModal();
            }}
            className="text-slate-300 underline font-medium hover:text-white"
          >
            assignment limit
          </a>
          .
        </p>
      )}
    </div>
  );
};
