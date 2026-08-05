"use client";

import { useState } from "react";

interface ChoosePlanModalProps {
  isOpen: boolean;
  onClose: () => void;
  onSelectPlan?: (plan: "ADVANCED" | "EXPERT") => void;
}

export function ChoosePlanModal({ isOpen, onClose, onSelectPlan }: ChoosePlanModalProps) {
  const [billingCycle, setBillingCycle] = useState<"monthly" | "annual">("annual");

  if (!isOpen) return null;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 backdrop-blur-sm p-4 overflow-y-auto">
      <div className="relative w-full max-w-5xl rounded-2xl border border-white/10 bg-[#12141c] text-white shadow-2xl overflow-hidden my-8 max-h-[90vh] flex flex-col">
        {/* Header */}
        <div className="flex items-center justify-between px-6 py-4 border-b border-white/10 shrink-0">
          <h2 className="text-xl font-bold tracking-tight">Choose a plan</h2>
          <button
            onClick={onClose}
            className="flex h-8 w-8 items-center justify-center rounded-lg text-slate-400 hover:bg-white/10 hover:text-white transition"
          >
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} className="h-5 w-5">
              <path strokeLinecap="round" strokeLinejoin="round" d="M6 18L18 6M6 6l12 12" />
            </svg>
          </button>
        </div>

        {/* Scrollable Body */}
        <div className="p-6 overflow-y-auto space-y-6 flex-1 custom-scrollbar">
          {/* Top Bar: Billing Toggle & Offer Banner */}
          <div className="flex flex-col sm:flex-row items-start sm:items-center justify-between gap-4">
            <div className="flex items-center gap-1.5 rounded-xl border border-white/10 bg-[#1a1c26] p-1 text-xs">
              <button
                type="button"
                onClick={() => setBillingCycle("monthly")}
                className={`rounded-lg px-3 py-1.5 font-medium transition ${
                  billingCycle === "monthly" ? "bg-white/10 text-white" : "text-slate-400 hover:text-slate-200"
                }`}
              >
                Monthly
              </button>
              <button
                type="button"
                onClick={() => setBillingCycle("annual")}
                className={`flex items-center gap-1.5 rounded-lg px-3 py-1.5 font-medium transition ${
                  billingCycle === "annual" ? "bg-white/10 text-white" : "text-slate-400 hover:text-slate-200"
                }`}
              >
                Annual
                <span className="rounded-full bg-emerald-500/20 px-2 py-0.5 text-[10px] font-semibold text-emerald-400">
                  Best value
                </span>
              </button>
            </div>

            <div className="text-xs text-slate-300">
              Are you a startup?{" "}
              <a href="#" className="underline text-orange-400 hover:text-orange-300">
                Get 93% off with Early Stage
              </a>
            </div>
          </div>

          {/* New customer offer banner */}
          <div className="flex items-center gap-3 rounded-xl border border-emerald-500/20 bg-emerald-500/10 px-4 py-3 text-xs text-emerald-300">
            <span className="flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-emerald-500/20 text-emerald-400 font-bold">
              %
            </span>
            <span>New customer offer: <strong>Save 35% on Essential seats</strong></span>
          </div>

          {/* Pricing Cards Grid */}
          <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
            {/* Essential Plan */}
            <div className="rounded-xl border border-white/10 bg-[#161822] p-5 flex flex-col justify-between hover:border-white/20 transition">
              <div>
                <h3 className="text-lg font-bold">Essential</h3>
                <div className="mt-3 flex items-baseline gap-1">
                  <span className="text-3xl font-extrabold">$19</span>
                  <span className="text-xs text-slate-400">
                    <span className="line-through text-slate-500">$29</span> per seat/mo billed annually
                  </span>
                </div>
                <p className="mt-3 text-xs text-slate-300 leading-relaxed">
                  AI-powered customer support tools for individuals and startups.
                </p>

                <div className="mt-5 space-y-2.5 text-xs text-slate-300">
                  <div className="font-semibold text-white">Key features include:</div>
                  {[
                    "Fin AI Agent",
                    "Messenger",
                    "Inbox & Ticketing",
                    "Pre-Built Reports",
                    "Public Help Center",
                  ].map((feat, i) => (
                    <div key={i} className="flex items-center gap-2">
                      <svg className="h-4 w-4 shrink-0 text-emerald-400" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                        <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M5 13l4 4L19 7" />
                      </svg>
                      {feat}
                    </div>
                  ))}
                </div>
              </div>

              <button
                type="button"
                className="mt-6 w-full rounded-xl bg-white py-2.5 text-xs font-bold text-slate-900 hover:bg-slate-200 transition"
              >
                Buy now
              </button>
            </div>

            {/* Advanced Plan (In Trial) */}
            <div className="relative rounded-xl border-2 border-orange-500/50 bg-[#161822] p-5 flex flex-col justify-between shadow-[0_0_25px_rgba(249,115,22,0.15)]">
              <div className="absolute -top-3 right-4 rounded-full bg-orange-500/20 px-3 py-0.5 text-[10px] font-bold text-orange-400 border border-orange-500/30">
                In your trial
              </div>

              <div>
                <h3 className="text-lg font-bold">Advanced</h3>
                <div className="mt-3 flex items-baseline gap-1">
                  <span className="text-3xl font-extrabold">$85</span>
                  <span className="text-xs text-slate-400">per seat/mo billed annually</span>
                </div>
                <p className="mt-3 text-xs text-slate-300 leading-relaxed">
                  Powerful automation tools and AI features for growing support teams.
                </p>

                <div className="mt-5 space-y-2.5 text-xs text-slate-300">
                  <div className="font-semibold text-white">Every Essential feature, plus:</div>
                  {[
                    "Multiple Team Inboxes",
                    "Workflows automation builder",
                    "Private and multilingual Help Center",
                    "Round robin assignment",
                    "20 free Lite seats",
                  ].map((feat, i) => (
                    <div key={i} className="flex items-center gap-2">
                      <svg className="h-4 w-4 shrink-0 text-orange-400" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                        <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M5 13l4 4L19 7" />
                      </svg>
                      {feat}
                    </div>
                  ))}
                </div>
              </div>

              <div className="mt-6 space-y-2">
                <button
                  type="button"
                  onClick={() => {
                    onSelectPlan?.("ADVANCED");
                    onClose();
                  }}
                  className="w-full rounded-xl bg-orange-500 py-2.5 text-xs font-bold text-white hover:bg-orange-600 transition shadow-lg shadow-orange-500/20"
                >
                  Buy now
                </button>
                <button
                  type="button"
                  className="w-full text-center text-xs text-slate-400 hover:text-white py-1 transition"
                >
                  Talk to sales
                </button>
              </div>
            </div>

            {/* Expert Plan */}
            <div className="rounded-xl border border-white/10 bg-[#161822] p-5 flex flex-col justify-between hover:border-white/20 transition">
              <div>
                <h3 className="text-lg font-bold">Expert</h3>
                <div className="mt-3 flex items-baseline gap-1">
                  <span className="text-3xl font-extrabold">$132</span>
                  <span className="text-xs text-slate-400">per seat/mo billed annually</span>
                </div>
                <p className="mt-3 text-xs text-slate-300 leading-relaxed">
                  Collaboration and security tools for larger support organizations.
                </p>

                <div className="mt-5 space-y-2.5 text-xs text-slate-300">
                  <div className="font-semibold text-white">Every Advanced feature, plus:</div>
                  {[
                    "SSO & identity management",
                    "HIPAA Support",
                    "Service level agreements (SLAs)",
                    "Multibrand capabilities",
                    "50 free Lite seats",
                  ].map((feat, i) => (
                    <div key={i} className="flex items-center gap-2">
                      <svg className="h-4 w-4 shrink-0 text-emerald-400" fill="none" viewBox="0 0 24 24" stroke="currentColor">
                        <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M5 13l4 4L19 7" />
                      </svg>
                      {feat}
                    </div>
                  ))}
                </div>
              </div>

              <div className="mt-6 space-y-2">
                <button
                  type="button"
                  onClick={() => {
                    onSelectPlan?.("EXPERT");
                    onClose();
                  }}
                  className="w-full rounded-xl bg-white py-2.5 text-xs font-bold text-slate-900 hover:bg-slate-200 transition"
                >
                  Buy now
                </button>
                <button
                  type="button"
                  className="w-full text-center text-xs text-slate-400 hover:text-white py-1 transition"
                >
                  Talk to sales
                </button>
              </div>
            </div>
          </div>

          {/* Feature Matrix Table */}
          <div className="mt-8 rounded-xl border border-white/10 bg-[#161822] overflow-hidden">
            <div className="grid grid-cols-4 bg-[#1a1c28] p-4 text-xs font-semibold border-b border-white/10">
              <div>Compare all features</div>
              <div className="text-center">Essential</div>
              <div className="text-center text-orange-400">Advanced</div>
              <div className="text-center">Expert</div>
            </div>

            <div className="divide-y divide-white/5 text-xs">
              {[
                { name: "Multiple Team Inboxes", essential: false, advanced: true, expert: true },
                { name: "Round robin assignment", essential: false, advanced: true, expert: true },
                { name: "Balanced workload assignment", essential: false, advanced: true, expert: true },
                { name: "Team office hours & reply times", essential: false, advanced: true, expert: true },
                { name: "Assignment limits per agent", essential: false, advanced: true, expert: true },
                { name: "Skill-based routing", essential: false, advanced: false, expert: true },
                { name: "Service Level Agreements (SLAs)", essential: false, advanced: false, expert: true },
              ].map((row, idx) => (
                <div key={idx} className="grid grid-cols-4 p-3.5 items-center hover:bg-white/[0.02] transition">
                  <div className="text-slate-300 font-medium">{row.name}</div>
                  <div className="text-center">
                    {row.essential ? (
                      <span className="text-emerald-400">✓</span>
                    ) : (
                      <span className="text-slate-600">—</span>
                    )}
                  </div>
                  <div className="text-center">
                    {row.advanced ? (
                      <span className="text-orange-400 font-bold">✓</span>
                    ) : (
                      <span className="text-slate-600">—</span>
                    )}
                  </div>
                  <div className="text-center">
                    {row.expert ? (
                      <span className="text-emerald-400">✓</span>
                    ) : (
                      <span className="text-slate-600">—</span>
                    )}
                  </div>
                </div>
              ))}
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
