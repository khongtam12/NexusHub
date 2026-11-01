"use client";

import {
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
    <div className="space-y-6 p-6 sm:p-8 max-w-7xl font-sans text-[#B5BBC5]">
      {/* Page Heading */}
      <div className="flex flex-col gap-4 border-b border-[#1f212e] pb-5 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <div className="text-xs font-medium text-[#8B93A1]">
            Interactive Automation
          </div>
          <h1 className="mt-1.5 text-xl font-bold tracking-tight text-[#F5F6F8] sm:text-2xl">
            Multi-step Business Workflows
          </h1>
          <p className="mt-1.5 max-w-2xl text-xs sm:text-sm text-[#B5BBC5]">
            Enable the AI agent to execute multi-turn operational flows, backend API calls, and third-party integrations.
          </p>
        </div>

        <button
          disabled
          className="inline-flex h-9 cursor-not-allowed items-center gap-2 rounded-lg border border-[#1f212e] bg-[#0d0e12] px-3.5 text-xs font-medium text-[#8B93A1]"
        >
          <Lock className="h-3.5 w-3.5" />
          <span>New Workflow (Beta)</span>
        </button>
      </div>

      {/* Integration Roadmap Banner */}
      <div className="rounded-xl border border-[#1f212e] bg-[#12131a] p-5 shadow-xs">
        <div className="flex items-start gap-3">
          <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg border border-[#1f212e] bg-[#0d0e12] text-[#DCE6F2]">
            <Sparkles className="h-4 w-4" />
          </div>
          <div>
            <div className="flex items-center gap-2">
              <span className="text-sm font-semibold text-[#F5F6F8]">Backend Visual Workflow Engine Under Development</span>
              <span className="rounded-md border border-[#1f212e] bg-[#0d0e12] px-2 py-0.5 text-[10px] font-mono text-[#DCE6F2]">
                Phase 2
              </span>
            </div>
            <p className="mt-1.5 text-xs text-[#B5BBC5] leading-relaxed max-w-3xl">
              Drag-and-drop node canvas allowing Fin AI Agent to interact with proprietary CRM and ERP endpoints. In the current release, conversational guidelines and handoff rules remain active.
            </p>
          </div>
        </div>
      </div>

      {/* Workflow Preview Cards */}
      <div className="space-y-3">
        <div className="text-xs font-medium text-[#8B93A1]">
          Planned Standard Templates
        </div>

        <div className="grid gap-4 md:grid-cols-3">
          {workflows.map((wf) => (
            <div
              key={wf.title}
              className="flex flex-col justify-between rounded-xl border border-[#1f212e] bg-[#12131a] p-5 shadow-xs hover:border-[#8B93A1] transition"
            >
              <div>
                <div className="flex items-center justify-between text-[11px]">
                  <span className="font-mono text-[#DCE6F2] font-semibold">{wf.tag}</span>
                  <span className="text-[#8B93A1] rounded-md bg-[#0d0e12] px-2 py-0.5 text-[10px] border border-[#1f212e]">{wf.status}</span>
                </div>

                <h2 className="mt-2.5 text-sm font-semibold text-[#F5F6F8]">{wf.title}</h2>
                <p className="mt-1.5 text-xs leading-relaxed text-[#B5BBC5]">{wf.desc}</p>

                {/* Steps visual */}
                <div className="mt-4 space-y-1.5 border-t border-[#1f212e]/60 pt-3">
                  <div className="text-[11px] font-semibold text-[#8B93A1]">Execution steps:</div>
                  {wf.steps.map((st, i) => (
                    <div key={st} className="flex items-center gap-2 text-xs text-[#B5BBC5]">
                      <span className="flex h-4 w-4 shrink-0 items-center justify-center rounded-md bg-[#0d0e12] border border-[#1f212e] text-[10px] font-mono text-[#8B93A1]">
                        {i + 1}
                      </span>
                      <span className="truncate">{st}</span>
                    </div>
                  ))}
                </div>
              </div>

              <div className="mt-5 pt-3 border-t border-[#1f212e]/60 flex items-center justify-between text-xs">
                <span className="text-[#8B93A1]">Ready in next release</span>
                <span className="font-mono text-[11px] text-[#8B93A1]">Preview only</span>
              </div>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}
