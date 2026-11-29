"use client";

import React from "react";
import { AlertTriangle, ArrowRight, CheckCircle2, Info, RefreshCw } from "lucide-react";

import type { AgentTab } from "../../types";
import type { FinAiReleasePreflight } from "@/services/fin-ai-release.service";

interface ReleaseGatesChecklistProps {
  preflight: FinAiReleasePreflight | null;
  loading: boolean;
  onRetry: () => void;
  onOpenGate: (tab: AgentTab) => void;
  canOpenTab: (tab: AgentTab) => boolean;
}

const FRIENDLY_GATE_TITLES: Record<string, string> = {
  KNOWLEDGE_SYNCED: "Help content ready",
  KNOWLEDGE_READY: "Help content ready",
  PROMPT_PUBLISHED: "Instructions published",
  INSTRUCTIONS_PUBLISHED: "Instructions published",
  POLICY_PUBLISHED: "Policies published",
  POLICIES_PUBLISHED: "Policies published",
  EVALUATION_PASSED: "Sample reply check",
  HANDOFF_AVAILABLE: "Team handoff ready",
  HANDOFF_READY: "Team handoff ready",
};

function friendlyGateDetail(code: string, detail: string): string {
  if (code === "EVALUATION_PASSED" && detail.includes("changed afterward")) {
    return "Help content or settings changed after your last test. Optional: re-run in Test Replies anytime.";
  }
  return detail;
}

export function ReleaseGatesChecklist({
  preflight,
  loading,
  onRetry,
  onOpenGate,
  canOpenTab,
}: ReleaseGatesChecklistProps) {
  return (
    <section className="rounded-xl border border-white/[0.07] bg-[#12151C] p-5 sm:p-6 space-y-4">
      <div className="flex flex-col gap-3 border-b border-white/[0.06] pb-3.5 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h2 className="text-sm sm:text-base font-medium text-[#F5F6F8]">Go-live checklist</h2>
          <p className="mt-0.5 text-xs text-[#8B93A1]">
            Complete the required checks before switching Fin to Live for customers.
          </p>
        </div>
        <button
          type="button"
          disabled={loading}
          onClick={onRetry}
          className="inline-flex h-8.5 items-center gap-1.5 self-start rounded-lg border border-white/[0.08] bg-[#161922] px-3 text-xs font-medium text-[#D1D7E0] transition-colors hover:border-white/[0.16] hover:text-[#F5F6F8] disabled:opacity-50 sm:self-auto cursor-pointer"
        >
          <RefreshCw className={`h-3.5 w-3.5 text-[#8B93A1] ${loading ? "animate-spin" : ""}`} />
          <span>Refresh checks</span>
        </button>
      </div>

      {loading && !preflight ? (
        <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-5">
          {[1, 2, 3, 4, 5].map((i) => (
            <div key={i} className="h-24 animate-pulse rounded-lg border border-white/[0.06] bg-[#161922]/60" />
          ))}
        </div>
      ) : preflight ? (
        <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-5">
          {preflight.gates.map((gate) => {
            const isOptional = gate.blocking === false || gate.code === "EVALUATION_PASSED";
            const cardTone = gate.passed
              ? "border-white/[0.07] bg-[#161922]/70 hover:bg-[#161922] hover:border-white/[0.14]"
              : isOptional
                ? "border-white/[0.07] bg-[#161922]/45 hover:bg-[#161922] hover:border-white/[0.14]"
                : "border-amber-500/25 bg-amber-500/[0.06] hover:bg-amber-500/[0.1] hover:border-amber-500/40";
            return (
              <button
                key={gate.code}
                type="button"
                disabled={!canOpenTab(gate.actionTab)}
                onClick={() => onOpenGate(gate.actionTab)}
                className={`group flex flex-col justify-between min-h-26 rounded-xl border p-3.5 text-left transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] cursor-pointer ${cardTone}`}
              >
                <div className="flex items-start justify-between gap-2 w-full">
                  <div className="flex items-center gap-2">
                    {gate.passed ? (
                      <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-emerald-400" />
                    ) : isOptional ? (
                      <Info className="mt-0.5 h-4 w-4 shrink-0 text-[#8B93A1]" />
                    ) : (
                      <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-amber-300" />
                    )}
                    {isOptional && (
                      <span className="rounded-full border border-white/[0.09] bg-white/[0.04] px-1.5 py-0.5 text-[10px] font-medium text-[#9BA3B2]">
                        Optional
                      </span>
                    )}
                  </div>
                  <ArrowRight className="h-3.5 w-3.5 text-[#8B93A1] transition-transform group-hover:translate-x-0.5" />
                </div>
                <div className="mt-3">
                  <div
                    className={`text-xs font-medium ${
                      gate.passed || isOptional ? "text-[#F5F6F8]" : "text-amber-200"
                    }`}
                  >
                    {FRIENDLY_GATE_TITLES[gate.code] ?? gate.title}
                  </div>
                  <p className="mt-1 text-[11px] leading-4 text-[#8B93A1]">
                    {friendlyGateDetail(gate.code, gate.detail)}
                  </p>
                </div>
              </button>
            );
          })}
        </div>
      ) : (
        <div className="rounded-xl border border-rose-500/25 bg-rose-500/10 p-4 text-xs text-rose-200">
          Go-live checklist could not be loaded right now. Try refreshing in a moment.
        </div>
      )}
    </section>
  );
}
