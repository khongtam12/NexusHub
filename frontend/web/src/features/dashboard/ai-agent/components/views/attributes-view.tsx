"use client";

import { useState } from "react";
import {
  Plus,
  FolderTree,
  Check,
  Flame,
  HelpCircle,
  HeartHandshake,
  Tag,
} from "lucide-react";

export function AttributesView() {
  const [activeTabCategory, setActiveTabCategory] = useState<string>("topic");

  const [topics] = useState([
    { label: "Return & Warranty Policy", tag: "topic:return_policy", count: "34% of conversations" },
    { label: "Shipping & Order Tracking", tag: "topic:shipping_tracking", count: "28% of conversations" },
    { label: "Pricing & Active Promotions", tag: "topic:pricing_promo", count: "19% of conversations" },
    { label: "Technical Support & Troubleshooting", tag: "topic:tech_troubleshoot", count: "12% of conversations" },
    { label: "Billing & VAT Invoices", tag: "topic:billing_invoice", count: "7% of conversations" },
  ]);

  const [urgencyLevels] = useState([
    { label: "Urgent (P1)", tag: "urgency:critical", rule: "Auto-escalate immediately to shift lead" },
    { label: "High (P2)", tag: "urgency:high", rule: "Prioritize response under 2 minutes" },
    { label: "Medium (P3)", tag: "urgency:medium", rule: "Standard response SLA" },
    { label: "Low (P4)", tag: "urgency:low", rule: "Routine automated answering" },
  ]);

  const [sentiments] = useState([
    { label: "Frustrated / Negative", tag: "sentiment:negative", action: "Flag conversation and prompt agent handoff" },
    { label: "Neutral", tag: "sentiment:neutral", action: "Continue standard automated response flow" },
    { label: "Satisfied / Positive", tag: "sentiment:positive", action: "Log high CSAT signal and offer feedback prompt" },
  ]);

  const [requestTypes] = useState([
    { label: "Information Inquiry", tag: "type:inquiry", target: "Handled directly by Knowledge Base ground truth" },
    { label: "Complaint / Escalation", tag: "type:complaint", target: "Transfer with structured AI conversation summary" },
    { label: "Transactional Request", tag: "type:transaction", target: "Trigger Order Lookup multi-step workflow" },
    { label: "Feedback / Suggestions", tag: "type:feedback", target: "Save directly to customer CRM history" },
  ]);

  return (
    <div className="space-y-6 p-5 sm:p-7 max-w-7xl font-sans text-slate-300">
      {/* Page Heading */}
      <div className="flex flex-col gap-4 border-b border-white/8 pb-5 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <div className="text-xs font-semibold uppercase tracking-[0.16em] text-indigo-300">
            Metadata & Classification
          </div>
          <h1 className="mt-1 text-2xl font-semibold tracking-tight text-white">
            Conversation Attributes
          </h1>
          <p className="mt-1.5 text-sm text-slate-400">
            Configure automated tags, intent categorization, and sentiment classification rules for incoming messages.
          </p>
        </div>

        <button className="inline-flex items-center gap-1.5 rounded-lg bg-indigo-500 px-3.5 py-2 text-xs font-semibold text-white transition hover:bg-indigo-400 cursor-pointer shadow-sm active:scale-95">
          <Plus className="h-3.5 w-3.5" />
          <span>New Attribute</span>
        </button>
      </div>

      {/* Category Tabs */}
      <div className="flex flex-wrap gap-2 border-b border-white/8 pb-4">
        {[
          { id: "topic", label: "Topics", icon: FolderTree },
          { id: "urgency", label: "Urgency", icon: Flame },
          { id: "sentiment", label: "Sentiment", icon: HeartHandshake },
          { id: "type", label: "Intent Type", icon: HelpCircle },
        ].map((tab) => {
          const Icon = tab.icon;
          const active = activeTabCategory === tab.id;
          return (
            <button
              key={tab.id}
              onClick={() => setActiveTabCategory(tab.id)}
              className={`flex items-center gap-2 rounded-xl px-3.5 py-2 text-xs font-medium transition cursor-pointer ${
                active
                  ? "bg-indigo-600/15 text-indigo-300 font-semibold border border-indigo-500/30 shadow-xs"
                  : "border border-white/8 bg-white/[0.02] text-slate-400 hover:bg-white/5 hover:text-white"
              }`}
            >
              <Icon className="h-3.5 w-3.5" />
              <span>{tab.label}</span>
            </button>
          );
        })}
      </div>

      {/* Content for Topic */}
      {activeTabCategory === "topic" && (
        <section className="space-y-4">
          <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-1 text-xs text-slate-400">
            <span>Model automatically categorizes topics based on opening customer messages.</span>
            <span className="font-mono text-indigo-300">Classification Accuracy: 94.2%</span>
          </div>

          <div className="rounded-2xl border border-white/8 bg-[#11141b] divide-y divide-white/5 overflow-hidden shadow-sm">
            {topics.map((t) => (
              <div key={t.tag} className="flex items-center justify-between p-4 transition hover:bg-white/[0.03]">
                <div>
                  <div className="flex items-center gap-2.5">
                    <span className="text-xs font-semibold text-white">{t.label}</span>
                    <span className="font-mono text-[11px] text-slate-400 rounded-md bg-white/5 border border-white/8 px-2 py-0.5">
                      {t.tag}
                    </span>
                  </div>
                  <div className="mt-1 text-xs text-slate-500">{t.count}</div>
                </div>

                <div className="flex items-center gap-4">
                  <span className="text-xs text-slate-400 flex items-center gap-1.5">
                    <Check className="h-3.5 w-3.5 text-indigo-400" />
                    <span>Active</span>
                  </span>
                  <button className="text-xs text-slate-400 hover:text-white transition cursor-pointer">Edit</button>
                </div>
              </div>
            ))}
          </div>
        </section>
      )}

      {/* Content for Urgency */}
      {activeTabCategory === "urgency" && (
        <section className="space-y-4">
          <div className="text-xs text-slate-400">
            Automated priority rules based on keyword severity and SLA thresholds.
          </div>

          <div className="grid gap-4 sm:grid-cols-2">
            {urgencyLevels.map((lvl) => (
              <div
                key={lvl.tag}
                className="rounded-2xl border border-white/8 bg-[#11141b] p-5 flex flex-col justify-between shadow-sm"
              >
                <div>
                  <div className="flex items-center justify-between">
                    <span className="text-xs font-semibold text-white">{lvl.label}</span>
                    <span className="font-mono text-[11px] text-slate-400 rounded-md bg-white/5 border border-white/8 px-2 py-0.5">{lvl.tag}</span>
                  </div>
                  <div className="mt-3 text-xs text-slate-400 leading-relaxed">
                    Trigger rule: <span className="text-slate-200">{lvl.rule}</span>
                  </div>
                </div>

                <div className="mt-4 pt-3 border-t border-white/8 flex items-center justify-between text-xs">
                  <span className="text-slate-500">Auto-detected</span>
                  <button className="text-slate-400 hover:text-white transition cursor-pointer">Configure →</button>
                </div>
              </div>
            ))}
          </div>
        </section>
      )}

      {/* Content for Sentiment */}
      {activeTabCategory === "sentiment" && (
        <section className="space-y-4">
          <div className="text-xs text-slate-400">
            Realtime sentiment detection to identify customer dissatisfaction.
          </div>

          <div className="rounded-2xl border border-white/8 bg-[#11141b] divide-y divide-white/5 overflow-hidden shadow-sm">
            {sentiments.map((s) => (
              <div key={s.tag} className="p-4 flex items-center justify-between transition hover:bg-white/[0.03]">
                <div>
                  <div className="flex items-center gap-2.5">
                    <span className="text-xs font-semibold text-white">{s.label}</span>
                    <span className="font-mono text-[11px] text-slate-400 rounded-md bg-white/5 border border-white/8 px-2 py-0.5">
                      {s.tag}
                    </span>
                  </div>
                  <div className="mt-1 text-xs text-slate-400">{s.action}</div>
                </div>

                <button className="text-xs text-slate-400 hover:text-white transition cursor-pointer">
                  Customize
                </button>
              </div>
            ))}
          </div>
        </section>
      )}

      {/* Content for Request Type */}
      {activeTabCategory === "type" && (
        <section className="space-y-4">
          <div className="text-xs text-slate-400">
            Intent categorization to route conversation to the appropriate workflow or tier.
          </div>

          <div className="rounded-2xl border border-white/8 bg-[#11141b] divide-y divide-white/5 overflow-hidden shadow-sm">
            {requestTypes.map((rt) => (
              <div key={rt.tag} className="p-4 flex items-center justify-between transition hover:bg-white/[0.03]">
                <div>
                  <div className="flex items-center gap-2.5">
                    <span className="text-xs font-semibold text-white">{rt.label}</span>
                    <span className="font-mono text-[11px] text-slate-400 rounded-md bg-white/5 border border-white/8 px-2 py-0.5">
                      {rt.tag}
                    </span>
                  </div>
                  <div className="mt-1 text-xs text-slate-400">{rt.target}</div>
                </div>

                <div className="flex items-center gap-3">
                  <span className="rounded-full bg-white/5 border border-white/8 px-2 py-0.5 text-[10px] text-slate-400 font-medium">Active</span>
                  <button className="text-xs text-slate-400 hover:text-white transition cursor-pointer ml-1">Edit</button>
                </div>
              </div>
            ))}
          </div>
        </section>
      )}
    </div>
  );
}
