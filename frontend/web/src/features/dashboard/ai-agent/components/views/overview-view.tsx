"use client";

import {
  ArrowRight,
  Check,
  Sparkles,
  AlertTriangle,
} from "lucide-react";
import { Progress } from "antd";
import type { AgentTab, ReadinessItem, ReleaseMode } from "../../types";

interface OverviewViewProps {
  onSelectTab: (tab: AgentTab) => void;
  releaseMode: ReleaseMode;
  readiness: number;
  readinessItems: ReadinessItem[];
  readySourceCount: number;
}

export function OverviewView({
  onSelectTab,
  releaseMode,
  readiness,
  readinessItems,
  readySourceCount,
}: OverviewViewProps) {
  const readyCount = readinessItems.filter((i) => i.state === "ready").length;

  return (
    <div className="space-y-6 p-6 sm:p-8 max-w-7xl font-sans text-[#B5BBC5]">
      {/* Page Heading */}
      <div className="flex flex-col gap-4 border-b border-[#1f212e] pb-5 lg:flex-row lg:items-end lg:justify-between">
        <div>
          <div className="text-xs font-medium text-[#8B93A1]">
            Agent Readiness & Overview
          </div>
          <h1 className="mt-1.5 text-xl font-bold tracking-tight text-[#F5F6F8] sm:text-2xl">
            Agent is almost ready to serve customers
          </h1>
          <p className="mt-1.5 max-w-2xl text-xs sm:text-sm leading-relaxed text-[#B5BBC5]">
            Complete the remaining setup checklist, validate model responses in Sandbox, and publish when confident in model outputs.
          </p>
        </div>

        <button
          onClick={() => onSelectTab("test")}
          className="inline-flex h-9 items-center justify-center gap-2 rounded-lg bg-[#DCE6F2] px-4 text-xs font-semibold text-[#090a0d] transition-colors duration-150 ease-out hover:bg-[#EBF1F7] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] focus-visible:ring-offset-2 focus-visible:ring-offset-[#0B0D12]"
        >
          <span>Test Agent</span>
          <ArrowRight className="h-4 w-4" />
        </button>
      </div>

      {/* Main Grid: Readiness Card + Status & Review Cards */}
      <div className="grid gap-5 xl:grid-cols-[1.15fr_0.85fr]">
        {/* Readiness Checklist Card */}
        <section className="rounded-xl border border-[#242A35] bg-[#141820] p-5 sm:p-6">
          <div className="flex items-start justify-between gap-4">
            <div>
              <div className="text-sm font-semibold text-[#F5F6F8]">Deployment Readiness</div>
              <div className="mt-1 text-xs text-[#8B93A1]">
                Completed {readyCount} of {readinessItems.length} required configuration prerequisites
              </div>
            </div>
            <div className="text-3xl font-bold tracking-tight text-[#F5F6F8]">{readiness}%</div>
          </div>

          {/* Progress Bar */}
          <div className="mt-5">
            <Progress
              percent={readiness}
              showInfo={false}
              strokeColor="#DCE6F2"
              railColor="#242A35"
              size={{ height: 8 }}
            />
          </div>

          {/* Checklist Items */}
          <div className="mt-6 divide-y divide-[#242A35]">
            {readinessItems.map((item) => (
              <div key={item.id} className="flex items-center gap-3 py-3">
                <span
                  className={`h-2.5 w-2.5 shrink-0 rounded-full ${
                    item.state === "ready"
                      ? "bg-emerald-400"
                      : item.state === "review"
                      ? "bg-amber-400"
                      : "bg-rose-400"
                  }`}
                />
                <div className="min-w-0 flex-1">
                  <div className="text-xs sm:text-sm font-medium text-[#F5F6F8]">{item.label}</div>
                  <div className="truncate text-xs text-[#8B93A1]">
                    {item.id === "knowledge" ? `${readySourceCount} sources ready for agent ground truth` : item.detail}
                  </div>
                </div>

                {item.state === "ready" ? (
                  <Check className="h-4 w-4 text-emerald-400 shrink-0" />
                ) : (
                  <button
                    onClick={() => item.targetTab && onSelectTab(item.targetTab)}
                    className="inline-flex items-center rounded-md border border-[#242A35] bg-[#191E28] px-2.5 py-1 text-xs font-medium text-[#F5F6F8] hover:bg-[#242A35] hover:border-[#343D4C] transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
                  >
                    Review
                  </button>
                )}
              </div>
            ))}
          </div>
        </section>

        {/* Right Column: Mode Card + Attention Card */}
        <div className="flex flex-col gap-5">
          {/* Operating Mode Card */}
          <section className="rounded-xl border border-[#242A35] bg-[#141820] p-5">
            <div className="flex items-start justify-between gap-3">
              <div>
                <div className="text-sm font-semibold text-[#F5F6F8]">Current Runtime Mode</div>
                <div className="mt-1 text-xs leading-5 text-[#B5BBC5]">
                  {releaseMode === "LIVE"
                    ? "Agent is actively responding to customer messages across enabled channels."
                    : releaseMode === "SHADOW"
                    ? "Agent generates responses internally for evaluation. Customer messages are not dispatched."
                    : "Agent is currently disabled and not processing inbound conversations."}
                </div>
              </div>
              <span
                className={`inline-flex items-center rounded-md border px-2.5 py-0.5 text-xs font-medium shrink-0 ${
                  releaseMode === "LIVE"
                    ? "border-emerald-500/30 bg-emerald-500/10 text-emerald-400"
                    : releaseMode === "SHADOW"
                    ? "border-amber-500/30 bg-amber-500/10 text-amber-400"
                    : "border-[#242A35] bg-[#191E28] text-[#8B93A1]"
                }`}
              >
                {releaseMode}
              </span>
            </div>

            <button
              onClick={() => onSelectTab("release")}
              className="mt-4 inline-flex items-center text-xs font-medium text-[#DCE6F2] hover:text-white transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
            >
              Manage release mode →
            </button>
          </section>

          {/* Attention Card */}
          <section className="rounded-xl border border-[#242A35] bg-[#141820] p-5">
            <div className="flex items-center gap-2 text-sm font-semibold text-[#F5F6F8]">
              <AlertTriangle className="h-4 w-4 text-amber-400" />
              <span>Needs Attention Before Live</span>
            </div>

            <div className="mt-3 space-y-2.5 text-xs text-[#B5BBC5]">
              <button
                onClick={() => onSelectTab("knowledge")}
                className="flex w-full items-start gap-2.5 text-left hover:text-[#F5F6F8] transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
              >
                <span className="mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full bg-amber-400" />
                <span>2 knowledge sources require synchronization or updates</span>
              </button>

              <button
                onClick={() => onSelectTab("test")}
                className="flex w-full items-start gap-2.5 text-left hover:text-[#F5F6F8] transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
              >
                <span className="mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full bg-amber-400" />
                <span>6 test cases are currently below benchmark confidence threshold</span>
              </button>
            </div>
          </section>
        </div>
      </div>

      {/* Suggested 3-step action roadmap */}
      <section className="overflow-hidden rounded-xl border border-[#242A35] bg-[#141820]">
        <div className="flex items-center justify-between border-b border-[#242A35] px-5 py-4">
          <div>
            <div className="text-sm font-semibold text-[#F5F6F8]">Suggested Rollout Roadmap</div>
            <div className="mt-0.5 text-xs text-[#8B93A1]">Shortest path to safe, reliable deployment</div>
          </div>
          <Sparkles className="h-4.5 w-4.5 text-[#DCE6F2]" />
        </div>

        <div className="grid divide-y divide-[#242A35] md:grid-cols-3 md:divide-x md:divide-y-0">
          <button
            onClick={() => onSelectTab("knowledge")}
            className="p-5 text-left hover:bg-[#191E28] transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
          >
            <div className="text-xs font-semibold text-[#8B93A1]">01</div>
            <div className="mt-2 text-sm font-semibold text-[#F5F6F8]">Audit Knowledge</div>
            <div className="mt-1 text-xs leading-5 text-[#B5BBC5]">
              Synchronize documents, resolve identified gaps, and verify citations.
            </div>
          </button>

          <button
            onClick={() => onSelectTab("test")}
            className="p-5 text-left hover:bg-[#191E28] transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
          >
            <div className="text-xs font-semibold text-[#8B93A1]">02</div>
            <div className="mt-2 text-sm font-semibold text-[#F5F6F8]">Run Sandbox Tests</div>
            <div className="mt-1 text-xs leading-5 text-[#B5BBC5]">
              Validate generated answers, confidence scores, and safety rules.
            </div>
          </button>

          <button
            onClick={() => onSelectTab("release")}
            className="p-5 text-left hover:bg-[#191E28] transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
          >
            <div className="text-xs font-semibold text-[#8B93A1]">03</div>
            <div className="mt-2 text-sm font-semibold text-[#F5F6F8]">Controlled Release</div>
            <div className="mt-1 text-xs leading-5 text-[#B5BBC5]">
              Choose Shadow or Live deployment per customer communication channel.
            </div>
          </button>
        </div>
      </section>
    </div>
  );
}
