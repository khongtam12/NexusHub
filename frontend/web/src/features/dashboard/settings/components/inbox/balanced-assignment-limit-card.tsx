"use client";

import React from "react";

interface BalancedAssignmentLimitCardProps {
  maxAssignmentLimit: number;
  setMaxAssignmentLimit: (limit: number) => void;
  onOpenPlanModal: () => void;
  isBalanced?: boolean;
}

export const BalancedAssignmentLimitCard: React.FC<BalancedAssignmentLimitCardProps> = ({
  maxAssignmentLimit,
  setMaxAssignmentLimit,
  onOpenPlanModal,
  isBalanced = true,
}) => {
  return (
    <>
      {/* Assignment Limit Sub-card */}
      <div className="rounded-xl border border-white/10 bg-[#232632] p-5 space-y-4">
        <div className="flex items-center justify-between">
          <h4 className="text-xs font-bold text-white">Assignment limit</h4>
          <span className="rounded-full bg-indigo-500/20 px-2.5 py-0.5 text-[9px] font-semibold text-indigo-300 border border-indigo-500/30">
            {isBalanced ? "Balanced Workload" : "Round Robin Limit"}
          </span>
        </div>
        <p className="text-xs text-slate-300 leading-relaxed">
          Allocate teammate capacity for this inbox. If set to 0 (Unlimited), teammates can receive unlimited assignments. If a limit is specified, assignment stops when a teammate reaches their limit.{" "}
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
                onClick={() => setMaxAssignmentLimit(num)}
                className={`rounded-lg px-3 py-1.5 text-xs font-semibold transition border ${
                  maxAssignmentLimit === num
                    ? "border-indigo-500 bg-indigo-500/20 text-indigo-300"
                    : "border-white/10 bg-[#252834] text-slate-300 hover:bg-white/10"
                }`}
              >
                {num === 0 ? "Unlimited (0)" : `${num} tickets`}
              </button>
            ))}

            <div className="flex items-center gap-1.5 pl-2 border-l border-white/10">
              <span className="text-xs text-slate-400 font-semibold">Custom:</span>
              <input
                type="number"
                min="0"
                max="100"
                value={maxAssignmentLimit}
                onChange={(e) => setMaxAssignmentLimit(Math.min(100, Math.max(0, parseInt(e.target.value, 10) || 0)))}
                className="w-16 rounded-lg border border-white/10 bg-[#161820] px-2.5 py-1 text-xs font-bold text-white text-center outline-none focus:border-indigo-500 transition"
              />
            </div>
          </div>
        </div>
      </div>

    </>
  );
};
