"use client";

import {
  Workflow,
  Sparkles,
  Lock,
} from "lucide-react";

export function WorkflowsView() {
  const workflows = [
    {
      title: "Order Tracking & Cancellation Flow",
      desc: "Prompt for order code -> Query order API -> Validate SMS OTP -> Issue cancellation and update inventory.",
      steps: ["Extract order code", "Query backend ERP", "Validate customer OTP", "Execute cancellation"],
      status: "In Development",
      tag: "API Integration",
    },
    {
      title: "Lead Qualification & Meeting Scheduler",
      desc: "Classify purchase intent -> Collect contact email and company size -> Sync Google Calendar availability -> Dispatch confirmation.",
      steps: ["Survey intent", "Collect lead info", "Select available slot", "Sync calendar invite"],
      status: "In Development",
      tag: "Sales Automation",
    },
    {
      title: "Account Password Reset & Verification",
      desc: "Authenticate user identity -> Generate time-sensitive token -> Deliver secure reset link via registered email -> Confirm completion.",
      steps: ["Verify identity", "Generate token", "Send reset link", "Confirm in chat"],
      status: "In Development",
      tag: "Security Flow",
    },
  ];

  return (
    <div className="space-y-6 p-5 sm:p-7 max-w-7xl font-sans text-slate-300">
      {/* Page Heading */}
      <div className="flex flex-col gap-4 border-b border-white/8 pb-5 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <div className="text-xs font-semibold uppercase tracking-[0.16em] text-indigo-300">
            Interactive Automation
          </div>
          <h1 className="mt-1 text-2xl font-semibold tracking-tight text-white">
            Multi-step Business Workflows
          </h1>
          <p className="mt-1.5 text-sm text-slate-400">
            Enable the AI agent to execute multi-turn operational flows, backend API calls, and third-party integrations.
          </p>
        </div>

        <button
          disabled
          className="inline-flex cursor-not-allowed items-center gap-2 rounded-lg border border-white/10 bg-white/5 px-3.5 py-2 text-xs font-medium text-slate-500"
        >
          <Lock className="h-3.5 w-3.5" />
          <span>New Workflow (Beta)</span>
        </button>
      </div>

      {/* Integration Roadmap Banner */}
      <div className="rounded-2xl border border-white/8 bg-[#11141b] p-5 shadow-sm">
        <div className="flex items-start gap-3">
          <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-xl bg-indigo-600/15 border border-indigo-500/30 text-indigo-300">
            <Sparkles className="h-4 w-4" />
          </div>
          <div>
            <div className="flex items-center gap-2">
              <span className="text-sm font-semibold text-white">Backend Visual Workflow Engine Under Development</span>
              <span className="rounded-full border border-indigo-500/30 bg-indigo-600/15 px-2.5 py-0.5 text-[10px] font-mono text-indigo-300">
                Phase 2
              </span>
            </div>
            <p className="mt-1.5 text-xs text-slate-400 leading-relaxed max-w-3xl">
              Drag-and-drop node canvas allowing Fin AI Agent to interact with proprietary CRM and ERP endpoints. In the current release, conversational guidelines and handoff rules remain active.
            </p>
          </div>
        </div>
      </div>

      {/* Workflow Preview Cards */}
      <div className="space-y-3">
        <div className="text-xs font-semibold uppercase tracking-wider text-slate-400">
          Planned Standard Templates
        </div>

        <div className="grid gap-4 md:grid-cols-3">
          {workflows.map((wf) => (
            <div
              key={wf.title}
              className="flex flex-col justify-between rounded-2xl border border-white/8 bg-[#11141b] p-5 shadow-sm hover:border-white/15 transition"
            >
              <div>
                <div className="flex items-center justify-between text-[11px]">
                  <span className="font-mono text-indigo-300">{wf.tag}</span>
                  <span className="text-slate-500 rounded-full bg-white/5 px-2 py-0.5 text-[10px] border border-white/5">{wf.status}</span>
                </div>

                <h2 className="mt-2.5 text-sm font-semibold text-white">{wf.title}</h2>
                <p className="mt-1 text-xs leading-relaxed text-slate-400">{wf.desc}</p>

                {/* Steps visual */}
                <div className="mt-4 space-y-1.5 border-t border-white/8 pt-3">
                  <div className="text-[11px] font-medium text-slate-500">Execution steps:</div>
                  {wf.steps.map((st, i) => (
                    <div key={st} className="flex items-center gap-2 text-xs text-slate-300">
                      <span className="flex h-4 w-4 shrink-0 items-center justify-center rounded-md bg-white/5 border border-white/8 text-[10px] font-mono text-slate-400">
                        {i + 1}
                      </span>
                      <span className="truncate">{st}</span>
                    </div>
                  ))}
                </div>
              </div>

              <div className="mt-5 pt-3 border-t border-white/8 flex items-center justify-between text-xs">
                <span className="text-slate-500">Ready in next release</span>
                <span className="font-mono text-[11px] text-slate-500">Preview only</span>
              </div>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}
