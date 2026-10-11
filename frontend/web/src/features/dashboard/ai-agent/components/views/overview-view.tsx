"use client";

import {
  ArrowRight,
  Check,
  Sparkles,
  AlertTriangle,
  BookOpen,
  FlaskConical,
  Rocket,
  ChevronRight,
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
    <div className="space-y-6 p-5 sm:p-7 max-w-7xl font-sans text-slate-300">
      {/* Page Heading */}
      <div className="flex flex-col gap-4 border-b border-white/8 pb-5 lg:flex-row lg:items-end lg:justify-between">
        <div>
          <div className="text-xs font-semibold uppercase tracking-[0.16em] text-indigo-300">
            Agent Readiness & Overview
          </div>
          <h1 className="mt-2 text-2xl font-semibold tracking-tight text-white">
            Agent is almost ready to serve customers
          </h1>
          <p className="mt-2 max-w-2xl text-sm leading-6 text-slate-400">
            Complete the remaining setup checklist, validate model responses in Sandbox, and publish when confident in model outputs.
          </p>
        </div>

        <button
          onClick={() => onSelectTab("test")}
          className="inline-flex items-center justify-center gap-2 rounded-lg bg-indigo-500 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-indigo-400 cursor-pointer shadow-sm active:scale-95"
        >
          <span>Test Agent</span>
          <ArrowRight className="h-4 w-4" />
        </button>
      </div>

      {/* Main Grid: Readiness Card + Status & Review Cards */}
      <div className="grid gap-5 xl:grid-cols-[1.15fr_0.85fr]">
        {/* Readiness Checklist Card */}
        <section className="rounded-2xl border border-white/8 bg-[#11141b] p-5 sm:p-6 shadow-sm">
          <div className="flex items-start justify-between gap-4">
            <div>
              <div className="text-sm font-medium text-slate-300">Deployment Readiness</div>
              <div className="mt-1 text-sm text-slate-500">
                Completed {readyCount} of {readinessItems.length} required configuration prerequisites
              </div>
            </div>
            <div className="text-3xl font-semibold tracking-tight text-white">{readiness}%</div>
          </div>

          {/* Progress Bar */}
          <div className="mt-5">
            <Progress
              percent={readiness}
              showInfo={false}
              strokeColor={{ "0%": "#6366f1", "100%": "#a78bfa" }}
              trailColor="rgba(255, 255, 255, 0.07)"
              size={{ height: 8 }}
            />
          </div>

          {/* Checklist Items */}
          <div className="mt-6 divide-y divide-white/8">
            {readinessItems.map((item) => (
              <div key={item.id} className="flex items-center gap-3 py-3">
                <span
                  className={`h-2 w-2 shrink-0 rounded-full ${
                    item.state === "ready"
                      ? "bg-emerald-400"
                      : item.state === "review"
                      ? "bg-amber-400"
                      : "bg-rose-400"
                  }`}
                />
                <div className="min-w-0 flex-1">
                  <div className="text-sm font-medium text-slate-200">{item.label}</div>
                  <div className="truncate text-xs text-slate-500">
                    {item.id === "knowledge" ? `${readySourceCount} sources ready for agent ground truth` : item.detail}
                  </div>
                </div>

                {item.state === "ready" ? (
                  <Check className="h-4 w-4 text-emerald-300 shrink-0" />
                ) : (
                  <button
                    onClick={() => item.targetTab && onSelectTab(item.targetTab)}
                    className="text-xs font-medium text-indigo-300 hover:text-indigo-200 cursor-pointer"
                  >
                    Review →
                  </button>
                )}
              </div>
            ))}
          </div>
        </section>

        {/* Right Column: Mode Card + Attention Card */}
        <div className="flex flex-col gap-5">
          {/* Operating Mode Card */}
          <section className="rounded-2xl border border-white/8 bg-[#11141b] p-5 shadow-sm">
            <div className="flex items-start justify-between">
              <div>
                <div className="text-sm font-medium text-white">Current Runtime Mode</div>
                <div className="mt-1 text-xs leading-5 text-slate-400">
                  {releaseMode === "LIVE"
                    ? "Agent is actively responding to customer messages across enabled channels."
                    : releaseMode === "SHADOW"
                    ? "Agent generates responses internally for evaluation. Customer messages are not dispatched."
                    : "Agent is currently disabled and not processing inbound conversations."}
                </div>
              </div>
              <span
                className={`inline-flex items-center rounded-full border px-2.5 py-0.5 text-xs font-medium ${
                  releaseMode === "LIVE"
                    ? "border-emerald-400/20 bg-emerald-400/10 text-emerald-300"
                    : releaseMode === "SHADOW"
                    ? "border-amber-400/20 bg-amber-400/10 text-amber-200"
                    : "border-white/10 bg-white/5 text-slate-400"
                }`}
              >
                {releaseMode}
              </span>
            </div>

            <button
              onClick={() => onSelectTab("release")}
              className="mt-4 text-sm font-medium text-indigo-300 hover:text-indigo-200 cursor-pointer"
            >
              Manage release mode →
            </button>
          </section>

          {/* Attention Card */}
          <section className="rounded-2xl border border-white/8 bg-[#11141b] p-5 shadow-sm">
            <div className="flex items-center gap-2 text-sm font-medium text-white">
              <AlertTriangle className="h-4 w-4 text-amber-300" />
              <span>Needs Attention Before Live</span>
            </div>

            <div className="mt-3 space-y-3 text-sm text-slate-400">
              <button
                onClick={() => onSelectTab("knowledge")}
                className="flex w-full items-start gap-3 text-left hover:text-white transition cursor-pointer"
              >
                <span className="mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full bg-amber-400" />
                <span>2 knowledge sources require synchronization or updates</span>
              </button>

              <button
                onClick={() => onSelectTab("test")}
                className="flex w-full items-start gap-3 text-left hover:text-white transition cursor-pointer"
              >
                <span className="mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full bg-amber-400" />
                <span>6 test cases are currently below benchmark confidence threshold</span>
              </button>
            </div>
          </section>
        </div>
      </div>

      {/* Suggested 3-step action roadmap */}
      <section className="overflow-hidden rounded-2xl border border-white/8 bg-[#11141b]">
        <div className="flex items-center justify-between border-b border-white/8 px-5 py-4">
          <div>
            <div className="text-sm font-semibold text-white">Suggested Rollout Roadmap</div>
            <div className="mt-1 text-xs text-slate-500">Shortest path to safe, reliable deployment</div>
          </div>
          <Sparkles className="h-5 w-5 text-indigo-300" />
        </div>

        <div className="grid divide-y divide-white/8 md:grid-cols-3 md:divide-x md:divide-y-0">
          <button
            onClick={() => onSelectTab("knowledge")}
            className="p-5 text-left hover:bg-white/[0.03] transition cursor-pointer"
          >
            <div className="text-xs font-semibold text-indigo-300">01</div>
            <div className="mt-2 text-sm font-medium text-white">Audit Knowledge</div>
            <div className="mt-1 text-xs leading-5 text-slate-500">
              Synchronize documents, resolve identified gaps, and verify citations.
            </div>
          </button>

          <button
            onClick={() => onSelectTab("test")}
            className="p-5 text-left hover:bg-white/[0.03] transition cursor-pointer"
          >
            <div className="text-xs font-semibold text-indigo-300">02</div>
            <div className="mt-2 text-sm font-medium text-white">Run Sandbox Tests</div>
            <div className="mt-1 text-xs leading-5 text-slate-500">
              Validate generated answers, confidence scores, and safety rules.
            </div>
          </button>

          <button
            onClick={() => onSelectTab("release")}
            className="p-5 text-left hover:bg-white/[0.03] transition cursor-pointer"
          >
            <div className="text-xs font-semibold text-indigo-300">03</div>
            <div className="mt-2 text-sm font-medium text-white">Controlled Release</div>
            <div className="mt-1 text-xs leading-5 text-slate-500">
              Choose Shadow or Live deployment per customer communication channel.
            </div>
          </button>
        </div>
      </section>
    </div>
  );
}
