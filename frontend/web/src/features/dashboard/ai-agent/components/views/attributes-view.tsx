"use client";

import { useState } from "react";
import {
  Plus,
  FolderTree,
  Check,
  Flame,
  HelpCircle,
  HeartHandshake,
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
    <div className="space-y-6 p-6 sm:p-8 max-w-7xl font-sans text-[#B5BBC5]">
      {/* Page Heading */}
      <div className="flex flex-col gap-4 border-b border-[#242A35] pb-5 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <div className="text-xs font-medium text-[#8B93A1]">
            Metadata & Classification
          </div>
          <h1 className="mt-1.5 text-xl font-bold tracking-tight text-[#F5F6F8] sm:text-2xl">
            Conversation Attributes
          </h1>
          <p className="mt-1.5 max-w-2xl text-xs sm:text-sm text-[#B5BBC5]">
            Configure automated tags, intent categorization, and sentiment classification rules for incoming messages.
          </p>
        </div>

        <button className="inline-flex h-9 items-center gap-1.5 rounded-lg bg-[#DCE6F2] px-4 text-xs font-semibold text-[#0B0D12] transition-colors duration-150 ease-out hover:bg-[#EBF1F7] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] focus-visible:ring-offset-2 focus-visible:ring-offset-[#0B0D12]">
          <Plus className="h-3.5 w-3.5" />
          <span>New Attribute</span>
        </button>
      </div>

      {/* Category Tabs */}
      <div className="flex flex-wrap gap-2 border-b border-[#242A35] pb-4">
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
              className={`flex h-9 items-center gap-2 rounded-lg px-3.5 text-xs font-medium transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] ${
                active
                  ? "border border-[#DCE6F2]/40 bg-[#191E28] ring-1 ring-[#DCE6F2]/30 text-[#F5F6F8] font-semibold"
                  : "border border-[#242A35] bg-[#141820] text-[#B5BBC5] hover:bg-[#191E28] hover:border-[#343D4C] hover:text-[#F5F6F8]"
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
          <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-1 text-xs text-[#8B93A1]">
            <span>Model automatically categorizes topics based on opening customer messages.</span>
            <span className="font-mono text-[#DCE6F2] font-semibold">Classification Accuracy: 94.2%</span>
          </div>

          <div className="rounded-xl border border-[#242A35] bg-[#141820] divide-y divide-[#242A35] overflow-hidden">
            {topics.map((t) => (
              <div key={t.tag} className="flex items-center justify-between p-4 transition-colors duration-150 ease-out hover:bg-[#191E28]/60">
                <div>
                  <div className="flex items-center gap-2.5">
                    <span className="text-xs sm:text-sm font-semibold text-[#F5F6F8]">{t.label}</span>
                    <span className="font-mono text-[11px] text-[#B5BBC5] rounded-md bg-[#0B0D12] border border-[#242A35] px-2 py-0.5">
                      {t.tag}
                    </span>
                  </div>
                  <div className="mt-1 text-xs text-[#8B93A1]">{t.count}</div>
                </div>

                <div className="flex items-center gap-4">
                  <span className="text-xs text-[#B5BBC5] flex items-center gap-1.5">
                    <Check className="h-3.5 w-3.5 text-emerald-400" />
                    <span>Active</span>
                  </span>
                  <button className="text-xs font-medium text-[#B5BBC5] hover:text-[#F5F6F8] transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2]">Edit</button>
                </div>
              </div>
            ))}
          </div>
        </section>
      )}

      {/* Content for Urgency */}
      {activeTabCategory === "urgency" && (
        <section className="space-y-4">
          <div className="text-xs text-[#8B93A1]">
            Automated priority rules based on keyword severity and SLA thresholds.
          </div>

          <div className="grid gap-4 sm:grid-cols-2">
            {urgencyLevels.map((lvl) => (
              <div
                key={lvl.tag}
                className="rounded-xl border border-[#242A35] bg-[#141820] p-5 flex flex-col justify-between transition-colors duration-150 ease-out hover:border-[#343D4C] hover:bg-[#191E28]/60"
              >
                <div>
                  <div className="flex items-center justify-between">
                    <span className="text-xs sm:text-sm font-semibold text-[#F5F6F8]">{lvl.label}</span>
                    <span className="font-mono text-[11px] text-[#B5BBC5] rounded-md bg-[#0B0D12] border border-[#242A35] px-2 py-0.5">{lvl.tag}</span>
                  </div>
                  <div className="mt-3 text-xs text-[#B5BBC5] leading-relaxed">
                    Trigger rule: <span className="text-[#F5F6F8] font-medium">{lvl.rule}</span>
                  </div>
                </div>

                <div className="mt-4 pt-3 border-t border-[#242A35] flex items-center justify-between text-xs">
                  <span className="text-[#8B93A1]">Auto-detected</span>
                  <button className="font-medium text-[#B5BBC5] hover:text-[#F5F6F8] transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2]">Configure →</button>
                </div>
              </div>
            ))}
          </div>
        </section>
      )}

      {/* Content for Sentiment */}
      {activeTabCategory === "sentiment" && (
        <section className="space-y-4">
          <div className="text-xs text-[#8B93A1]">
            Realtime sentiment detection to identify customer dissatisfaction.
          </div>

          <div className="rounded-xl border border-[#242A35] bg-[#141820] divide-y divide-[#242A35] overflow-hidden">
            {sentiments.map((s) => (
              <div key={s.tag} className="p-4 flex items-center justify-between transition-colors duration-150 ease-out hover:bg-[#191E28]/60">
                <div>
                  <div className="flex items-center gap-2.5">
                    <span className="text-xs sm:text-sm font-semibold text-[#F5F6F8]">{s.label}</span>
                    <span className="font-mono text-[11px] text-[#B5BBC5] rounded-md bg-[#0B0D12] border border-[#242A35] px-2 py-0.5">
                      {s.tag}
                    </span>
                  </div>
                  <div className="mt-1 text-xs text-[#8B93A1]">{s.action}</div>
                </div>

                <button className="text-xs font-medium text-[#B5BBC5] hover:text-[#F5F6F8] transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2]">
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
          <div className="text-xs text-[#8B93A1]">
            Intent categorization to route conversation to the appropriate workflow or tier.
          </div>

          <div className="rounded-xl border border-[#242A35] bg-[#141820] divide-y divide-[#242A35] overflow-hidden">
            {requestTypes.map((rt) => (
              <div key={rt.tag} className="p-4 flex items-center justify-between transition-colors duration-150 ease-out hover:bg-[#191E28]/60">
                <div>
                  <div className="flex items-center gap-2.5">
                    <span className="text-xs sm:text-sm font-semibold text-[#F5F6F8]">{rt.label}</span>
                    <span className="font-mono text-[11px] text-[#B5BBC5] rounded-md bg-[#0B0D12] border border-[#242A35] px-2 py-0.5">
                      {rt.tag}
                    </span>
                  </div>
                  <div className="mt-1 text-xs text-[#8B93A1]">{rt.target}</div>
                </div>

                <div className="flex items-center gap-3">
                  <span className="rounded-md bg-[#0B0D12] border border-[#242A35] px-2 py-0.5 text-[10px] text-[#B5BBC5] font-medium">Active</span>
                  <button className="text-xs font-medium text-[#B5BBC5] hover:text-[#F5F6F8] transition-colors duration-150 ease-out cursor-pointer ml-1 focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2]">Edit</button>
                </div>
              </div>
            ))}
          </div>
        </section>
      )}
    </div>
  );
}
