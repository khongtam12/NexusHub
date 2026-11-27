"use client";

import { useState } from "react";
import {
  BookOpen,
  Bot,
  Check,
  Inbox,
  ShieldCheck,
  Sparkles,
  UserCheck,
} from "lucide-react";

type HeroTab = "inbox" | "rag" | "release";

const HERO_TABS: { id: HeroTab; label: string }[] = [
  { id: "inbox", label: "Team Inbox" },
  { id: "rag", label: "Fin AI + RAG" },
  { id: "release", label: "Release Gate" },
];

const HERO_THREADS = [
  {
    id: "t1",
    customer: "Minh Nguyen",
    channel: "Web Widget",
    subject: "Need invoice PDF for October renewal",
    inbox: "Billing Support",
    assignee: "Balanced · Linh T.",
    sla: "3m 40s left",
  },
  {
    id: "t2",
    customer: "Thu Ha",
    channel: "Email",
    subject: "Connect IMAP mailbox for support@",
    inbox: "Onboarding",
    assignee: "Fin AI · Grounded",
    sla: "Auto-replied",
  },
  {
    id: "t3",
    customer: "Quoc Bao",
    channel: "Telegram",
    subject: "Order tracking update #NH-4821",
    inbox: "Operations",
    assignee: "Round-robin · Nam P.",
    sla: "6m 12s left",
  },
];

export function HeroWorkspacePreview() {
  const [activeTab, setActiveTab] = useState<HeroTab>("inbox");
  const [selectedThreadId, setSelectedThreadId] = useState("t1");
  const [handoffSimulated, setHandoffSimulated] = useState(false);
  const [aiMode, setAiMode] = useState<"SHADOW" | "LIVE">("LIVE");

  const activeThread =
    HERO_THREADS.find((item) => item.id === selectedThreadId) ?? HERO_THREADS[0];

  return (
    <div className="overflow-hidden rounded-2xl border border-slate-200 bg-[#0B0D12] text-slate-100 shadow-[0_24px_64px_rgba(15,23,42,0.12)]">
      {/* Window Chrome */}
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-white/10 bg-[#11151E] px-4 py-3">
        <div className="flex items-center gap-2 text-xs text-slate-400">
          <span className="h-2 w-2 rounded-full bg-emerald-400" aria-hidden="true" />
          <span className="font-mono text-[11px] text-slate-300">
            acme-support.nexushub
          </span>
        </div>

        <div
          role="tablist"
          aria-label="Workspace workflow preview"
          className="flex items-center gap-1 rounded-lg border border-white/10 bg-[#0B0D12] p-0.5"
        >
          {HERO_TABS.map((tab) => {
            const active = activeTab === tab.id;
            return (
              <button
                key={tab.id}
                type="button"
                role="tab"
                aria-selected={active}
                onClick={() => setActiveTab(tab.id)}
                className={[
                  "rounded-md px-2.5 py-1 text-xs font-medium transition focus-visible:outline-2 focus-visible:outline-sky-400",
                  active
                    ? "bg-white text-slate-950"
                    : "text-slate-400 hover:text-white",
                ].join(" ")}
              >
                {tab.label}
              </button>
            );
          })}
        </div>
      </div>

      {/* Tab Body */}
      <div className="p-4 sm:p-5">
        {activeTab === "inbox" && (
          <div className="space-y-3">
            <div className="flex items-center justify-between text-xs text-slate-400">
              <span>Active omnichannel queue</span>
              <span className="font-mono text-[11px] text-sky-400">
                Balanced routing · SLA enabled
              </span>
            </div>

            <div className="space-y-2">
              {HERO_THREADS.map((thread) => {
                const selected = thread.id === selectedThreadId;
                return (
                  <button
                    key={thread.id}
                    type="button"
                    onClick={() => setSelectedThreadId(thread.id)}
                    className={[
                      "w-full rounded-xl border p-3 text-left transition focus-visible:outline-2 focus-visible:outline-sky-400",
                      selected
                        ? "border-sky-500/40 bg-[#141820]"
                        : "border-white/8 bg-[#10141C] hover:border-white/15",
                    ].join(" ")}
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="text-xs font-semibold text-white">
                        {thread.customer}
                      </span>
                      <span className="rounded bg-white/8 px-2 py-0.5 font-mono text-[11px] text-slate-300">
                        {thread.channel}
                      </span>
                    </div>
                    <div className="mt-1 text-xs text-slate-300">
                      {thread.subject}
                    </div>
                    <div className="mt-2 flex flex-wrap items-center justify-between gap-2 text-[11px] text-slate-400">
                      <span>
                        {thread.inbox} · {thread.assignee}
                      </span>
                      <span className="text-emerald-400">{thread.sla}</span>
                    </div>
                  </button>
                );
              })}
            </div>

            <div className="rounded-xl border border-white/8 bg-[#141820] px-3.5 py-2.5 text-xs text-slate-300">
              <div className="flex items-center justify-between text-[11px] text-slate-400">
                <span>Selected thread · {activeThread.inbox}</span>
                <span>{activeThread.channel}</span>
              </div>
              <p className="mt-1 text-xs leading-5 text-slate-200">
                Customer identity and previous tickets across Web Widget, Email, Facebook, and Telegram stay linked in one timeline.
              </p>
            </div>
          </div>
        )}

        {activeTab === "rag" && (
          <div className="space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="text-xs text-slate-400">
                Hybrid retrieval (Vector + BM25 → RRF → MMR)
              </span>
              <button
                type="button"
                onClick={() => setHandoffSimulated((v) => !v)}
                className={[
                  "rounded-md border px-2.5 py-1 text-[11px] font-medium transition focus-visible:outline-2 focus-visible:outline-sky-400",
                  handoffSimulated
                    ? "border-amber-400/40 bg-amber-400/10 text-amber-300"
                    : "border-white/15 bg-white/5 text-slate-200 hover:border-white/25",
                ].join(" ")}
              >
                {handoffSimulated ? "Show grounded answer" : "Simulate handoff fallback"}
              </button>
            </div>

            <div className="rounded-xl border border-white/8 bg-[#141820] p-3">
              <div className="text-[11px] text-slate-400">Customer message</div>
              <div className="mt-1 text-xs font-medium text-white">
                {handoffSimulated
                  ? '"Can you make a custom legal addendum for our 200-seat contract?"'
                  : '"What happens when our 14-day Essential trial ends?"'}
              </div>
            </div>

            {handoffSimulated ? (
              <div className="rounded-xl border border-amber-400/30 bg-[#141820] p-3.5 space-y-2">
                <div className="flex items-center justify-between text-xs">
                  <span className="font-semibold text-amber-300">
                    Escalated to teammate (PENDING_AGENT)
                  </span>
                  <span className="font-mono text-[11px] text-slate-400">
                    Handoff safeguard
                  </span>
                </div>
                <p className="text-xs leading-5 text-slate-300">
                  Confidence below answerability threshold after clarification limit. Internal diagnostic summary attached for the assigned agent before notifying the customer.
                </p>
              </div>
            ) : (
              <div className="rounded-xl border border-emerald-500/30 bg-[#141820] p-3.5 space-y-2.5">
                <div className="flex items-center justify-between text-xs">
                  <span className="font-semibold text-emerald-400">
                    Verified grounded response
                  </span>
                  <span className="font-mono text-[11px] text-slate-400">
                    Confidence 0.89 · Citation check passed
                  </span>
                </div>
                <p className="text-xs leading-5 text-slate-200">
                  Every new workspace starts with a 14-day Essential trial. Before it expires, you can convert to Essential, Advanced, or Expert in Billing Settings without losing team inbox data.
                </p>
                <div className="flex flex-wrap items-center gap-2 pt-1">
                  <span className="rounded border border-sky-400/30 bg-sky-400/10 px-2 py-0.5 text-[11px] text-sky-300">
                    [1] Subscription Lifecycle Guide §2.1
                  </span>
                  <span className="rounded border border-white/10 bg-white/5 px-2 py-0.5 font-mono text-[11px] text-slate-400">
                    Verified cache ready
                  </span>
                </div>
              </div>
            )}
          </div>
        )}

        {activeTab === "release" && (
          <div className="space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="text-xs text-slate-400">
                Pre-release safety gate &amp; mode control
              </span>
              <div className="flex items-center gap-1 rounded-md border border-white/10 bg-[#141820] p-0.5 text-[11px]">
                {(["SHADOW", "LIVE"] as const).map((mode) => (
                  <button
                    key={mode}
                    type="button"
                    onClick={() => setAiMode(mode)}
                    className={[
                      "rounded px-2 py-0.5 font-mono font-medium transition",
                      aiMode === mode
                        ? "bg-sky-500 text-slate-950"
                        : "text-slate-400 hover:text-white",
                    ].join(" ")}
                  >
                    {mode}
                  </button>
                ))}
              </div>
            </div>

            <div className="divide-y divide-white/8 overflow-hidden rounded-xl border border-white/8 bg-[#141820]">
              {[
                "Published instructions & persona active",
                "Guardrail policy rules published",
                "Active knowledge generation indexed",
                "Handoff fallback & message configured",
                "Golden Suite regression gate passed",
              ].map((gate) => (
                <div
                  key={gate}
                  className="flex items-center justify-between px-3.5 py-2 text-xs"
                >
                  <span className="text-slate-200">{gate}</span>
                  <span className="inline-flex items-center gap-1 font-mono text-[11px] text-emerald-400">
                    <Check className="h-3.5 w-3.5" aria-hidden="true" />
                    PASS
                  </span>
                </div>
              ))}
            </div>

            <div className="flex items-center justify-between rounded-xl border border-white/8 bg-[#141820] px-3.5 py-2 text-xs">
              <span className="text-slate-300">
                {aiMode === "SHADOW"
                  ? "Shadow mode: AI runs internally without replying to live customers."
                  : "Live mode: AI answers eligible channels with instant Off rollback."}
              </span>
              <span className="font-mono text-[11px] text-sky-400">
                Audit logged
              </span>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}

type ModuleId = "inbox" | "knowledge" | "safety" | "testlab";

const MODULES: {
  id: ModuleId;
  title: string;
  summary: string;
  icon: typeof Inbox;
  panelTitle: string;
  panelMeta: string;
  highlights: { label: string; detail: string; tag: string }[];
  footerNote: string;
}[] = [
  {
    id: "inbox",
    title: "Shared Inbox & SLA Routing",
    summary:
      "Route incoming conversations by Round-Robin or Balanced agent load while tracking SLA deadlines and merged customer records.",
    icon: Inbox,
    panelTitle: "Team Inbox Assignment & SLA Engine",
    panelMeta: "conversation-service · contact-service",
    highlights: [
      {
        label: "Balanced workload assignment",
        detail:
          "Counts active open conversations per agent in Redis/PostgreSQL and selects primary members before overflow.",
        tag: "BALANCED",
      },
      {
        label: "Round-robin pointer rotation",
        detail:
          "Distributes unassigned threads across online agents using atomic Redis queue pointers and configurable limits.",
        tag: "ROUND_ROBIN",
      },
      {
        label: "Cross-channel identity linking",
        detail:
          "Unifies email addresses and messaging identities into a single contact timeline without losing message history.",
        tag: "IDENTITY",
      },
    ],
    footerNote:
      "Supports multiple team inboxes, custom office hours, and real-time WebSocket inbox updates.",
  },
  {
    id: "knowledge",
    title: "Knowledge Base & Hybrid Retrieval",
    summary:
      "Ingest PDFs and help articles into versioned Knowledge Generations, queried via Qdrant vectors, OpenSearch BM25, RRF, and MMR.",
    icon: BookOpen,
    panelTitle: "RAG Indexing & Public Help Center",
    panelMeta: "ai-service · knowledge-service",
    highlights: [
      {
        label: "Hybrid Vector + BM25 + RRF",
        detail:
          "Runs semantic vector search on Qdrant alongside keyword scoring on OpenSearch, fused via Reciprocal Rank Fusion.",
        tag: "RRF k=60",
      },
      {
        label: "Reranking & Jaccard MMR",
        detail:
          "Applies neural reranking with authority bonuses, then deduplicates context windows with Maximal Marginal Relevance.",
        tag: "MMR λ=0.70",
      },
      {
        label: "Branded Public Help Center",
        detail:
          "Publish collections and public articles directly to your tenant Help Center portal with one click.",
        tag: "/help/[tenantId]",
      },
    ],
    footerNote:
      "Every indexed batch produces an immutable Knowledge Generation for instant rollback if needed.",
  },
  {
    id: "safety",
    title: "Policies, Guardrails & Handoff",
    summary:
      "Enforce pre- and post-generation rules, block unsupported claims, and hand off edge cases with configurable clarification limits.",
    icon: ShieldCheck,
    panelTitle: "Runtime Guardrails & Handoff Rules",
    panelMeta: "policy · verification · handoff",
    highlights: [
      {
        label: "Deterministic policy check & PII guard",
        detail:
          "Validates sensitive rules and blocked topics before retrieval and after answer generation.",
        tag: "PRE / POST",
      },
      {
        label: "Literal number & citation verification",
        detail:
          "Ensures figures, dates, and cited chunk IDs match retrieved evidence and active document versions.",
        tag: "GROUNDED",
      },
      {
        label: "Configurable handoff safeguards",
        detail:
          "Control max clarification turns, optional internal analysis summaries, and customer transition notices.",
        tag: "HANDOFF",
      },
    ],
    footerNote:
      "Low-confidence answers never fabricate facts; conversations transfer smoothly to human agents.",
  },
  {
    id: "testlab",
    title: "Test Lab, Golden Suite & Release Gate",
    summary:
      "Preview RAG answers internally, curate Golden Cases, run regression metrics (Recall@K, MRR, nDCG), and gate live launches.",
    icon: Sparkles,
    panelTitle: "Evaluation & Deployment Control",
    panelMeta: "test_lab · golden_suite · release",
    highlights: [
      {
        label: "Interactive isolated test runs",
        detail:
          "Test draft prompts, policies, and knowledge snapshots in multi-turn sessions without exposing drafts to customers.",
        tag: "TEST LAB",
      },
      {
        label: "Golden Suite baseline regression",
        detail:
          "Evaluate Recall@5, MRR@5, nDCG@5, policy assertions, and independent LLM judge scores against your approved baseline.",
        tag: "REGRESSION",
      },
      {
        label: "Per-channel rollout & instant Off",
        detail:
          "Toggle Off, Shadow, or Live mode globally or per channel only when all 5 release gates pass.",
        tag: "5 GATES",
      },
    ],
    footerNote:
      "Every release mode change and knowledge rollback records operator identity and reason.",
  },
];

export function CapabilitiesShowcase() {
  const [selectedId, setSelectedId] = useState<ModuleId>("inbox");
  const current = MODULES.find((m) => m.id === selectedId) ?? MODULES[0];

  return (
    <div className="grid gap-6 lg:grid-cols-[0.92fr_1.08fr] lg:items-start">
      <div className="space-y-2.5">
        {MODULES.map((mod) => {
          const Icon = mod.icon;
          const active = mod.id === selectedId;
          return (
            <button
              key={mod.id}
              type="button"
              onClick={() => setSelectedId(mod.id)}
              className={[
                "w-full rounded-xl border p-4 text-left transition focus-visible:outline-2 focus-visible:outline-sky-600",
                active
                  ? "border-slate-900 bg-white shadow-sm"
                  : "border-slate-200 bg-white/70 hover:border-slate-300 hover:bg-white",
              ].join(" ")}
            >
              <div className="flex items-start gap-3">
                <span
                  className={[
                    "mt-0.5 flex h-8 w-8 shrink-0 items-center justify-center rounded-lg border",
                    active
                      ? "border-slate-900 bg-[#0B0D12] text-white"
                      : "border-slate-200 bg-slate-50 text-slate-600",
                  ].join(" ")}
                >
                  <Icon className="h-4 w-4" aria-hidden="true" />
                </span>
                <div>
                  <div className="text-sm font-semibold text-slate-950">
                    {mod.title}
                  </div>
                  <p className="mt-1 text-sm leading-6 text-slate-600">
                    {mod.summary}
                  </p>
                </div>
              </div>
            </button>
          );
        })}
      </div>

      <div className="overflow-hidden rounded-2xl border border-slate-200 bg-[#0B0D12] text-slate-100 shadow-sm">
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-white/10 bg-[#11151E] px-5 py-3.5">
          <div className="flex items-center gap-2">
            <Bot className="h-4 w-4 text-sky-400" aria-hidden="true" />
            <span className="text-sm font-semibold text-white">
              {current.panelTitle}
            </span>
          </div>
          <span className="font-mono text-[11px] text-slate-400">
            {current.panelMeta}
          </span>
        </div>

        <div className="space-y-3 p-5">
          {current.highlights.map((item) => (
            <div
              key={item.label}
              className="rounded-xl border border-white/8 bg-[#141820] p-4"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="text-sm font-semibold text-white">
                  {item.label}
                </div>
                <span className="rounded border border-sky-400/30 bg-sky-400/10 px-2 py-0.5 font-mono text-[11px] text-sky-300">
                  {item.tag}
                </span>
              </div>
              <p className="mt-1.5 text-xs leading-5 text-slate-300">
                {item.detail}
              </p>
            </div>
          ))}

          <div className="flex items-center gap-2 rounded-xl border border-white/8 bg-[#10141C] px-4 py-3 text-xs text-slate-300">
            <UserCheck className="h-4 w-4 shrink-0 text-emerald-400" aria-hidden="true" />
            <span>{current.footerNote}</span>
          </div>
        </div>
      </div>
    </div>
  );
}

