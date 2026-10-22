"use client";

import {
  ArrowRight,
  BarChart3,
  AlertCircle,
} from "lucide-react";

export function QualityView() {
  const qualityMetrics = [
    { label: "Citation Groundedness", value: "91%", detail: "Last 7 days" },
    { label: "Human Handoff Rate", value: "14%", detail: "-3% from last week" },
    { label: "Clarification Rate", value: "8%", detail: "Within SLA target" },
    { label: "Flagged Sessions", value: "6", detail: "Requires human audit" },
  ];

  const recentAlerts = [
    {
      title: "Document 'Pricing Sheet 2025' low relevance index",
      meta: "12 responses affected in the past 2 hours · Source sync required",
    },
    {
      title: "Surge in customer handoffs on regional shipping",
      meta: "8 transfers in 24 hours · Missing detailed postal breakdown",
    },
    {
      title: "2 crawled web connectors pending scheduled re-crawl",
      meta: "Last refreshed 48 hours ago",
    },
  ];

  const flaggedSessions = [
    {
      query: "Customer inquiring on rural delivery surcharge",
      tag: "Missing Source Grounding",
      channel: "Web Widget",
      time: "1 hour ago",
    },
    {
      query: "Post-fulfillment VAT invoice amendment request",
      tag: "Agent Handoff Triggered",
      channel: "Facebook Messenger",
      time: "2 hours ago",
    },
    {
      query: "Promotional wireless headphone replacement policy",
      tag: "Clarification Prompt",
      channel: "Web Widget",
      time: "3 hours ago",
    },
  ];

  return (
    <div className="space-y-6 p-6 sm:p-8 max-w-7xl font-sans text-[#B5BBC5]">
      {/* Page Heading */}
      <div className="flex flex-col gap-4 border-b border-[#1f212e] pb-5 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <div className="text-xs font-medium text-[#8B93A1]">
            Analytics & Signals
          </div>
          <h1 className="mt-1.5 text-xl font-bold tracking-tight text-[#F5F6F8] sm:text-2xl">
            Operational Quality & Health
          </h1>
          <p className="mt-1.5 max-w-2xl text-xs sm:text-sm text-[#B5BBC5]">
            Monitor short-term response signals, citation coverage, and flagged customer sessions.
          </p>
        </div>

        {/* Link to Reports */}
        <a
          href="/dashboard/reports"
          className="inline-flex h-9 items-center gap-2 rounded-lg border border-[#1f212e] bg-[#12131a] px-3.5 text-xs font-medium text-[#F5F6F8] transition hover:bg-[#181a24]"
        >
          <BarChart3 className="h-4 w-4 text-[#DCE6F2]" />
          <span>Full Analytics Reports</span>
          <ArrowRight className="h-3.5 w-3.5 text-[#8B93A1]" />
        </a>
      </div>

      {/* 4 Metric Cards */}
      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        {qualityMetrics.map((m) => (
          <div key={m.label} className="rounded-xl border border-[#1f212e] bg-[#12131a] p-5 shadow-xs">
            <div className="text-xs font-medium text-[#8B93A1]">{m.label}</div>
            <div className="mt-2 text-2xl font-bold text-[#F5F6F8]">{m.value}</div>
            <div className="mt-1 text-xs text-[#8B93A1] font-mono">{m.detail}</div>
          </div>
        ))}
      </div>

      {/* 2-column layout: Active Alerts | Flagged Sessions */}
      <div className="grid gap-5 xl:grid-cols-[1.1fr_0.9fr]">
        {/* Left: Active Alerts */}
        <section className="rounded-xl border border-[#1f212e] bg-[#12131a] p-5 sm:p-6 shadow-xs space-y-4">
          <div className="flex items-center justify-between border-b border-[#1f212e] pb-3">
            <div>
              <h2 className="text-sm font-semibold text-[#F5F6F8]">Active Quality Signals</h2>
              <p className="text-xs text-[#8B93A1]">Realtime detections requiring attention</p>
            </div>
            <span className="font-mono text-[11px] text-[#F5F6F8] rounded-md bg-[#0d0e12] border border-[#1f212e] px-2 py-0.5">
              3 open alerts
            </span>
          </div>

          <div className="divide-y divide-[#1f212e]/60">
            {recentAlerts.map((alt) => (
              <div key={alt.title} className="py-3.5 first:pt-0 last:pb-0 flex items-start gap-3">
                <div className="mt-0.5 flex h-5 w-5 shrink-0 items-center justify-center rounded-md bg-amber-500/10 text-amber-400 border border-amber-500/30">
                  <AlertCircle className="h-3.5 w-3.5" />
                </div>
                <div className="min-w-0 flex-1">
                  <div className="text-xs font-semibold text-[#F5F6F8]">{alt.title}</div>
                  <div className="mt-1 text-xs text-[#8B93A1] leading-relaxed">{alt.meta}</div>
                </div>
              </div>
            ))}
          </div>
        </section>

        {/* Right: Flagged Sessions */}
        <section className="rounded-xl border border-[#1f212e] bg-[#12131a] p-5 sm:p-6 shadow-xs space-y-4">
          <div className="flex items-center justify-between border-b border-[#1f212e] pb-3">
            <div>
              <h2 className="text-sm font-semibold text-[#F5F6F8]">Flagged Conversations</h2>
              <p className="text-xs text-[#8B93A1]">Sessions marked for audit</p>
            </div>
            <span className="font-mono text-xs text-[#8B93A1]">Audit log</span>
          </div>

          <div className="space-y-3">
            {flaggedSessions.map((session) => (
              <div
                key={session.query}
                className="rounded-lg border border-[#1f212e] bg-[#0d0e12] p-3.5 space-y-2 hover:bg-[#181a24]/50 transition"
              >
                <div className="text-xs font-semibold text-[#F5F6F8] line-clamp-1">
                  &ldquo;{session.query}&rdquo;
                </div>
                <div className="flex items-center justify-between text-[11px] text-[#8B93A1]">
                  <span className="rounded-md bg-[#12131a] border border-[#1f212e] px-2 py-0.5 text-[#B5BBC5] font-mono text-[11px]">
                    {session.tag}
                  </span>
                  <div className="flex items-center gap-2">
                    <span className="text-[#B5BBC5]">{session.channel}</span>
                    <span>·</span>
                    <span className="text-[#8B93A1]">{session.time}</span>
                  </div>
                </div>
              </div>
            ))}
          </div>
        </section>
      </div>
    </div>
  );
}
