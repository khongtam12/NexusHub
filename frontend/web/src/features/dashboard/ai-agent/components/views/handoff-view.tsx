"use client";

import { useState } from "react";
import {
  HelpCircle,
  UserCheck,
  Inbox,
  Plus,
  Check,
  Sparkles,
} from "lucide-react";

export function HandoffView() {
  const [clarifyMinConfidence] = useState(75);
  const [handoffAfterAttempts] = useState(2);

  const [clarifyRules] = useState([
    {
      title: "Missing entity or order identifier",
      desc: "If the customer requests return or shipping status without an order ID or phone number, prompt for clarification first.",
    },
    {
      title: "Multiple matching policy provisions",
      desc: "Ask the customer to clarify product category before retrieving specific policy terms.",
    },
    {
      title: "Confidence score below 75%",
      desc: "Agent provides tentative answer with clarification prompt rather than confident assertion.",
    },
  ]);

  const [handoffTriggers] = useState([
    {
      title: "Explicit human agent request",
      desc: "Customer specifically asks to speak with a human support representative.",
      tag: "Direct",
    },
    {
      title: "Repeated customer frustration or negative sentiment",
      desc: "Detected frustration sentiment twice consecutively during session.",
      tag: "Sentiment",
    },
    {
      title: "No primary knowledge match after 1 clarification attempt",
      desc: "Avoid repetitive generic replies by escalating quickly to a specialist.",
      tag: "Knowledge",
    },
    {
      title: "Sensitive topics: Legal claims, security, or large refunds",
      desc: "Immediate bypass of AI response to protect organizational compliance.",
      tag: "Security",
    },
  ]);

  const [targetInbox, setTargetInbox] = useState("general");
  const [autoSummary, setAutoSummary] = useState(true);

  return (
    <div className="space-y-6 p-6 sm:p-8 max-w-7xl font-sans text-[#B5BBC5]">
      {/* Page Heading */}
      <div className="flex flex-col gap-4 border-b border-[#1f212e] pb-5 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <div className="text-xs font-medium text-[#8B93A1]">
            Escalation & Safety
          </div>
          <h1 className="mt-1.5 text-xl font-bold tracking-tight text-[#F5F6F8] sm:text-2xl">
            Clarification & Handoff Safeguards
          </h1>
          <p className="mt-1.5 max-w-2xl text-xs sm:text-sm text-[#B5BBC5]">
            Define boundary guardrails: when to clarify, when to transfer to staff, and target routing inboxes.
          </p>
        </div>

        <button className="inline-flex h-9 items-center gap-1.5 rounded-lg bg-[#DCE6F2] px-4 text-xs font-semibold text-[#090a0d] transition hover:bg-[#EBF1F7] cursor-pointer shadow-xs active:scale-98">
          <Plus className="h-3.5 w-3.5" />
          <span>New Rule</span>
        </button>
      </div>

      <div className="grid gap-5 xl:grid-cols-2">
        {/* Section 1: Clarification Rules */}
        <section className="rounded-xl border border-[#1f212e] bg-[#12131a] p-5 sm:p-6 shadow-xs space-y-4">
          <div className="flex items-center gap-2.5">
            <div className="flex h-7 w-7 items-center justify-center rounded-lg border border-[#1f212e] bg-[#0d0e12] text-[#DCE6F2]">
              <HelpCircle className="h-4 w-4" />
            </div>
            <div>
              <h2 className="text-sm font-semibold text-[#F5F6F8]">1. Clarification Triggers</h2>
              <p className="text-xs text-[#8B93A1]">Conditions requiring proactive customer inquiry</p>
            </div>
          </div>

          <div className="space-y-2.5">
            {clarifyRules.map((rule) => (
              <div
                key={rule.title}
                className="rounded-lg border border-[#1f212e] bg-[#0d0e12] p-3.5 flex items-start gap-3 hover:bg-[#181a24]/50 transition"
              >
                <div className="mt-0.5 flex h-4 w-4 shrink-0 items-center justify-center rounded-md bg-emerald-500/15 text-emerald-400 border border-emerald-500/30">
                  <Check className="h-2.5 w-2.5" />
                </div>
                <div className="min-w-0 flex-1">
                  <div className="text-xs sm:text-sm font-semibold text-[#F5F6F8]">{rule.title}</div>
                  <div className="mt-1 text-xs leading-relaxed text-[#B5BBC5]">{rule.desc}</div>
                </div>
                <button className="text-xs font-semibold text-[#DCE6F2] hover:text-white transition cursor-pointer">Edit</button>
              </div>
            ))}
          </div>

          <div className="pt-3 border-t border-[#1f212e]/60 flex items-center justify-between text-xs text-[#8B93A1]">
            <span>Minimum confidence threshold for direct answers:</span>
            <span className="font-mono text-[#DCE6F2] font-semibold">&gt;= {clarifyMinConfidence}%</span>
          </div>
        </section>

        {/* Section 2: Handoff Triggers */}
        <section className="rounded-xl border border-[#1f212e] bg-[#12131a] p-5 sm:p-6 shadow-xs space-y-4">
          <div className="flex items-center gap-2.5">
            <div className="flex h-7 w-7 items-center justify-center rounded-lg border border-[#1f212e] bg-[#0d0e12] text-[#DCE6F2]">
              <UserCheck className="h-4 w-4" />
            </div>
            <div>
              <h2 className="text-sm font-semibold text-[#F5F6F8]">2. Escalation & Handoff Triggers</h2>
              <p className="text-xs text-[#8B93A1]">Thresholds that immediately route to human agents</p>
            </div>
          </div>

          <div className="space-y-2.5">
            {handoffTriggers.map((trig) => (
              <div
                key={trig.title}
                className="rounded-lg border border-[#1f212e] bg-[#0d0e12] p-3.5 flex items-start gap-3 hover:bg-[#181a24]/50 transition"
              >
                <span className="rounded-md border border-[#1f212e] bg-[#12131a] px-2 py-0.5 text-[11px] font-mono text-[#B5BBC5] shrink-0 mt-0.5">
                  {trig.tag}
                </span>
                <div className="min-w-0 flex-1">
                  <div className="text-xs sm:text-sm font-semibold text-[#F5F6F8]">{trig.title}</div>
                  <div className="mt-1 text-xs leading-relaxed text-[#B5BBC5]">{trig.desc}</div>
                </div>
                <button className="text-xs font-semibold text-[#DCE6F2] hover:text-white transition cursor-pointer">Edit</button>
              </div>
            ))}
          </div>

          <div className="pt-3 border-t border-[#1f212e]/60 flex items-center justify-between text-xs text-[#8B93A1]">
            <span>Max retry attempts before handoff:</span>
            <span className="font-mono text-[#DCE6F2] font-semibold">{handoffAfterAttempts} turns</span>
          </div>
        </section>
      </div>

      {/* Section 3: Target Inboxes */}
      <section className="rounded-xl border border-[#1f212e] bg-[#12131a] p-5 sm:p-6 shadow-xs space-y-4">
        <div className="flex items-center gap-2.5">
          <div className="flex h-7 w-7 items-center justify-center rounded-lg border border-[#1f212e] bg-[#0d0e12] text-[#DCE6F2]">
            <Inbox className="h-4 w-4" />
          </div>
          <div>
            <h2 className="text-sm font-semibold text-[#F5F6F8]">3. Target Team Inboxes</h2>
            <p className="text-xs text-[#8B93A1]">Select where escalated conversations should land</p>
          </div>
        </div>

        <div className="grid gap-3.5 sm:grid-cols-3">
          {[
            {
              id: "general",
              title: "General Support Inbox",
              desc: "Tier 1 triage team handles unclassified inbound escalations.",
              active: targetInbox === "general",
            },
            {
              id: "tier2",
              title: "Tier 2 Technical Support",
              desc: "Automatic routing for software bugs and API integration errors.",
              active: targetInbox === "tier2",
            },
            {
              id: "sales",
              title: "Sales & Account Executive",
              desc: "Direct handover for pricing requests and enterprise demo leads.",
              active: targetInbox === "sales",
            },
          ].map((inbox) => (
            <button
              key={inbox.id}
              onClick={() => setTargetInbox(inbox.id)}
              className={`rounded-lg border p-4 text-left transition cursor-pointer ${
                inbox.active
                  ? "border-[#DCE6F2] bg-[#181a24] text-[#F5F6F8] shadow-xs"
                  : "border-[#1f212e] bg-[#0d0e12] text-[#B5BBC5] hover:border-[#8B93A1] hover:bg-[#181a24]/50"
              }`}
            >
              <div className="flex items-center justify-between">
                <span className={`text-xs sm:text-sm font-semibold ${inbox.active ? "text-[#F5F6F8]" : "text-[#B5BBC5]"}`}>
                  {inbox.title}
                </span>
                {inbox.active && <Check className="h-4 w-4 text-[#DCE6F2]" />}
              </div>
              <p className="mt-2 text-xs leading-relaxed text-[#8B93A1]">{inbox.desc}</p>
            </button>
          ))}
        </div>

        {/* Auto Summary Option */}
        <div className="pt-3.5 border-t border-[#1f212e]/60 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3 text-xs">
          <div className="flex items-center gap-2.5">
            <Sparkles className="h-4 w-4 text-[#DCE6F2]" />
            <div>
              <div className="font-semibold text-[#F5F6F8]">Attach AI Conversation Summary on Transfer</div>
              <div className="text-xs text-[#8B93A1]">
                Automatically summarize customer issues and attempted knowledge lookups for the receiving staff agent.
              </div>
            </div>
          </div>
          <button
            onClick={() => setAutoSummary(!autoSummary)}
            className={`rounded-lg border px-3 py-1.5 text-xs font-semibold transition cursor-pointer active:scale-98 ${
              autoSummary
                ? "border-[#DCE6F2] bg-[#DCE6F2] text-[#090a0d]"
                : "border-[#1f212e] bg-[#181a24] text-[#8B93A1] hover:text-[#F5F6F8]"
            }`}
          >
            {autoSummary ? "Active (ON)" : "Disabled (OFF)"}
          </button>
        </div>
      </section>
    </div>
  );
}
