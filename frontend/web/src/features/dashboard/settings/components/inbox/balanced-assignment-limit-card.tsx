"use client";

import React from "react";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";

interface BalancedAssignmentLimitCardProps {
  maxAssignmentLimit: number;
  setMaxAssignmentLimit: (limit: number) => void;
  onOpenPlanModal: () => void;
  isBalanced?: boolean;
}

export const BalancedAssignmentLimitCard: React.FC<
  BalancedAssignmentLimitCardProps
> = ({
  maxAssignmentLimit,
  setMaxAssignmentLimit,
  onOpenPlanModal,
  isBalanced = true,
}) => {
  const {
    entitlements,
    hasFeature,
    loading: planLoading,
    error: planError,
    refresh: refreshPlan,
  } = useSubscriptionEntitlements();
  const planUnverified = !planLoading && (Boolean(planError) || !entitlements);
  const planHasLimits =
    planLoading || planUnverified || hasFeature("ASSIGNMENT_LIMITS");
  const isPausedByPlan =
    !planUnverified && maxAssignmentLimit > 0 && !planHasLimits;
  const controlsDisabled = planLoading || !planHasLimits || planUnverified;

  return (
    <>
      {/* Assignment Limit Sub-card */}
      <div className="rounded-xl border border-white/10 bg-[#232632] p-5 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2">
            <h4 className="text-xs font-bold text-white">Assignment limit</h4>
            {isPausedByPlan && (
              <span className="rounded-full border border-amber-500/35 bg-amber-500/15 px-2 py-0.5 text-[9px] font-semibold text-amber-200">
                Paused — Requires Advanced
              </span>
            )}
          </div>
          <span className="rounded-full bg-indigo-500/20 px-2.5 py-0.5 text-[9px] font-semibold text-indigo-300 border border-indigo-500/30">
            {isBalanced ? "Balanced Workload" : "Round Robin Limit"}
          </span>
        </div>
        {planUnverified && (
          <div className="flex items-center justify-between gap-2 rounded-lg border border-white/10 bg-white/[0.04] px-3 py-2 text-[11px] text-slate-300">
            <span>
              Unable to verify plan access for assignment limits right now.
            </span>
            <button
              type="button"
              onClick={() => void refreshPlan()}
              className="shrink-0 rounded-md border border-white/15 bg-white/5 px-2 py-0.5 text-[11px] font-medium text-white transition hover:bg-white/10 cursor-pointer"
            >
              Retry
            </button>
          </div>
        )}
        {isPausedByPlan && (
          <p className="rounded-lg border border-amber-500/25 bg-amber-500/10 px-3 py-2 text-[11px] leading-4 text-amber-200">
            Your saved limit ({maxAssignmentLimit} tickets/teammate) is
            preserved but currently bypassed on your active plan. Upgrade to
            Advanced to re-enable assignment limits.
          </p>
        )}
        <p className="text-xs text-slate-300 leading-relaxed">
          Allocate teammate capacity for this inbox. If set to 0 (Unlimited),
          teammates can receive unlimited assignments. If a limit is specified,
          assignment stops when a teammate reaches their limit.{" "}
          <a
            href="#"
            onClick={(e) => {
              e.preventDefault();
              onOpenPlanModal();
            }}
            className="text-indigo-400 hover:underline font-medium"
          >
            Learn more
          </a>
        </p>

        {/* Selection & Custom Number Input Control */}
        <div className="pt-1 space-y-2">
          <label className="block text-[11px] font-bold uppercase tracking-wider text-slate-400">
            Max active conversations per teammate
          </label>
          <div className="flex flex-wrap items-center gap-2">
            {[0, 5, 10, 15, 20].map((num) => (
              <button
                key={num}
                type="button"
                disabled={controlsDisabled}
                onClick={() => setMaxAssignmentLimit(num)}
                className={`rounded-lg px-3 py-1.5 text-xs font-semibold transition border disabled:cursor-not-allowed disabled:opacity-45 ${
                  maxAssignmentLimit === num
                    ? "border-indigo-500 bg-indigo-500/20 text-indigo-300"
                    : "border-white/10 bg-[#252834] text-slate-300 hover:bg-white/10"
                }`}
              >
                {num === 0 ? "Unlimited (0)" : `${num} tickets`}
              </button>
            ))}

            <div className="flex items-center gap-1.5 pl-2 border-l border-white/10">
              <span className="text-xs text-slate-400 font-semibold">
                Custom:
              </span>
              <input
                type="number"
                min="0"
                max="100"
                disabled={controlsDisabled}
                value={maxAssignmentLimit}
                onChange={(e) =>
                  setMaxAssignmentLimit(
                    Math.min(
                      100,
                      Math.max(0, parseInt(e.target.value, 10) || 0),
                    ),
                  )
                }
                className="w-16 rounded-lg border border-white/10 bg-[#161820] px-2.5 py-1 text-xs font-bold text-white text-center outline-none focus:border-indigo-500 transition disabled:cursor-not-allowed disabled:opacity-45"
              />
            </div>
          </div>
        </div>
      </div>
    </>
  );
};
