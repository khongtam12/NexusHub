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
    <div className="space-y-6 p-5 sm:p-7 max-w-7xl font-sans text-slate-300">
      {/* Page Heading */}
      <div className="flex flex-col gap-4 border-b border-white/8 pb-5 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <div className="text-xs font-semibold uppercase tracking-[0.16em] text-indigo-300">
            Escalation & Safety
          </div>
          <h1 className="mt-1 text-2xl font-semibold tracking-tight text-white">
            Clarification & Handoff Safeguards
          </h1>
          <p className="mt-1.5 text-sm text-slate-400">
            Define boundary guardrails: when to clarify, when to transfer to staff, and target routing inboxes.
          </p>
        </div>

        <button className="inline-flex items-center gap-1.5 rounded-lg bg-indigo-500 px-3.5 py-2 text-xs font-semibold text-white transition hover:bg-indigo-400 cursor-pointer shadow-sm active:scale-95">
          <Plus className="h-3.5 w-3.5" />
          <span>New Rule</span>
        </button>
      </div>

      <div className="grid gap-5 xl:grid-cols-2">
        {/* Section 1: Clarification Rules */}
        <section className="rounded-2xl border border-white/8 bg-[#11141b] p-5 sm:p-6 shadow-sm space-y-4">
          <div className="flex items-center gap-2.5">
            <div className="flex h-7 w-7 items-center justify-center rounded-lg bg-white/5 border border-white/8 text-indigo-300">
              <HelpCircle className="h-4 w-4" />
            </div>
            <div>
              <h2 className="text-sm font-semibold text-white">1. Clarification Triggers</h2>
              <p className="text-xs text-slate-500">Conditions requiring proactive customer inquiry</p>
            </div>
          </div>

          <div className="space-y-2.5">
            {clarifyRules.map((rule) => (
              <div
                key={rule.title}
                className="rounded-xl border border-white/8 bg-white/[0.02] p-3.5 flex items-start gap-3 hover:bg-white/[0.04] transition"
              >
                <div className="mt-0.5 flex h-4 w-4 shrink-0 items-center justify-center rounded-md bg-indigo-600/20 text-indigo-300 border border-indigo-500/30">
                  <Check className="h-2.5 w-2.5" />
                </div>
                <div className="min-w-0 flex-1">
                  <div className="text-xs font-semibold text-white">{rule.title}</div>
                  <div className="mt-1 text-xs leading-relaxed text-slate-400">{rule.desc}</div>
                </div>
                <button className="text-xs text-slate-400 hover:text-white transition cursor-pointer">Edit</button>
              </div>
            ))}
          </div>

          <div className="pt-3 border-t border-white/8 flex items-center justify-between text-xs text-slate-400">
            <span>Minimum confidence threshold for direct answers:</span>
            <span className="font-mono text-indigo-300 font-semibold">&gt;= {clarifyMinConfidence}%</span>
          </div>
        </section>

        {/* Section 2: Handoff Triggers */}
        <section className="rounded-2xl border border-white/8 bg-[#11141b] p-5 sm:p-6 shadow-sm space-y-4">
          <div className="flex items-center gap-2.5">
            <div className="flex h-7 w-7 items-center justify-center rounded-lg bg-white/5 border border-white/8 text-indigo-300">
              <UserCheck className="h-4 w-4" />
            </div>
            <div>
              <h2 className="text-sm font-semibold text-white">2. Escalation & Handoff Triggers</h2>
              <p className="text-xs text-slate-500">Thresholds that immediately route to human agents</p>
            </div>
          </div>

          <div className="space-y-2.5">
            {handoffTriggers.map((trig) => (
              <div
                key={trig.title}
                className="rounded-xl border border-white/8 bg-white/[0.02] p-3.5 flex items-start gap-3 hover:bg-white/[0.04] transition"
              >
                <span className="rounded-md border border-white/8 bg-white/5 px-2 py-0.5 text-[10px] font-mono text-slate-400 shrink-0 mt-0.5">
                  {trig.tag}
                </span>
                <div className="min-w-0 flex-1">
                  <div className="text-xs font-semibold text-white">{trig.title}</div>
                  <div className="mt-1 text-xs leading-relaxed text-slate-400">{trig.desc}</div>
                </div>
                <button className="text-xs text-slate-400 hover:text-white transition cursor-pointer">Edit</button>
              </div>
            ))}
          </div>

          <div className="pt-3 border-t border-white/8 flex items-center justify-between text-xs text-slate-400">
            <span>Max retry attempts before handoff:</span>
            <span className="font-mono text-indigo-300 font-semibold">{handoffAfterAttempts} turns</span>
          </div>
        </section>
      </div>

      {/* Section 3: Target Inboxes */}
      <section className="rounded-2xl border border-white/8 bg-[#11141b] p-5 sm:p-6 shadow-sm space-y-4">
        <div className="flex items-center gap-2.5">
          <div className="flex h-7 w-7 items-center justify-center rounded-lg bg-white/5 border border-white/8 text-indigo-300">
            <Inbox className="h-4 w-4" />
          </div>
          <div>
            <h2 className="text-sm font-semibold text-white">3. Target Team Inboxes</h2>
            <p className="text-xs text-slate-500">Select where escalated conversations should land</p>
          </div>
        </div>

        <div className="grid gap-3 sm:grid-cols-3">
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
              className={`rounded-xl border p-4 text-left transition cursor-pointer ${
                inbox.active
                  ? "border-indigo-500/40 bg-indigo-600/10 text-white shadow-xs"
                  : "border-white/8 bg-white/[0.02] text-slate-400 hover:border-white/15 hover:bg-white/5"
              }`}
            >
              <div className="flex items-center justify-between">
                <span className={`text-xs font-semibold ${inbox.active ? "text-indigo-300" : "text-white"}`}>
                  {inbox.title}
                </span>
                {inbox.active && <Check className="h-4 w-4 text-indigo-400" />}
              </div>
              <p className="mt-1.5 text-xs leading-relaxed text-slate-400">{inbox.desc}</p>
            </button>
          ))}
        </div>

        {/* Auto Summary Option */}
        <div className="pt-3.5 border-t border-white/8 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3 text-xs">
          <div className="flex items-center gap-2.5">
            <Sparkles className="h-4 w-4 text-indigo-300" />
            <div>
              <div className="font-semibold text-white">Attach AI Conversation Summary on Transfer</div>
              <div className="text-xs text-slate-500">
                Automatically summarize customer issues and attempted knowledge lookups for the receiving staff agent.
              </div>
            </div>
          </div>
          <button
            onClick={() => setAutoSummary(!autoSummary)}
            className={`rounded-xl border px-3 py-1.5 text-xs font-medium transition cursor-pointer ${
              autoSummary
                ? "border-indigo-500/40 bg-indigo-600/15 text-indigo-300 font-semibold"
                : "border-white/10 bg-white/5 text-slate-400 hover:text-white"
            }`}
          >
            {autoSummary ? "Active (ON)" : "Disabled (OFF)"}
          </button>
        </div>
      </section>
    </div>
  );
}
