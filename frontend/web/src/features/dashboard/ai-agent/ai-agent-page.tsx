"use client";

import { useEffect, useMemo, useState } from "react";
import {
  AlertCircle,
  Rocket,
  X,
} from "lucide-react";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { knowledgeAnalyticsService, type ContentCitationRow } from "@/services/knowledge-analytics.service";
import { knowledgeGapSuggestionService, type GapSuggestionResponse } from "@/services/knowledge-gap-suggestion.service";
import { knowledgeSourceService, type SourceResponse } from "@/services/knowledge-source.service";

import type { AgentServiceMode, AgentTab, ReadinessItem, ReleaseMode } from "./types";
import { AIAgentSubSidebar } from "./components/ai-agent-sub-sidebar";
import { AIAgentTopBar } from "./components/ai-agent-top-bar";
import { OverviewView } from "./components/views/overview-view";
import { KnowledgeView } from "./components/views/knowledge-view";
import { InstructionsView } from "./components/views/instructions-view";
import { AttributesView } from "./components/views/attributes-view";
import { HandoffView } from "./components/views/handoff-view";
import { WorkflowsView } from "./components/views/workflows-view";
import { TestLabView } from "./components/views/test-lab-view";
import { ReleaseView } from "./components/views/release-view";
import { QualityView } from "./components/views/quality-view";
import { SettingsView } from "./components/views/settings-view";

const readinessItems: ReadinessItem[] = [
  { id: "knowledge", label: "Knowledge Grounding", detail: "Primary verified sources available for model", state: "ready", targetTab: "knowledge" },
  { id: "instructions", label: "System Instructions", detail: "Draft v3 prompt pending deployment", state: "review", targetTab: "instructions" },
  { id: "test", label: "Evaluation Suite", detail: "18 of 24 test cases passing benchmark", state: "review", targetTab: "test" },
  { id: "release", label: "Connected Channels", detail: "Website Widget enabled", state: "ready", targetTab: "release" },
];

const fallbackSources = [
  { name: "Return & Exchange Policy", type: "Article", updated: "12 mins ago", chunks: 14, status: "Ready", cited: "Enabled" },
  { name: "Payment & Checkout Guide", type: "PDF", updated: "Today", chunks: 21, status: "Ready", cited: "Enabled" },
  { name: "Customer FAQ 2026", type: "Website", updated: "2 days ago", chunks: 32, status: "Syncing", cited: "Disabled" },
  { name: "Service Pricing Matrix", type: "Article", updated: "5 days ago", chunks: 8, status: "Warning", cited: "Disabled" },
];

function formatRelativeTime(value?: string | null) {
  if (!value) return "Pending sync";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return "Unknown";
  const minutes = Math.max(0, Math.floor((Date.now() - date.getTime()) / 60_000));
  if (minutes < 2) return "Just now";
  if (minutes < 60) return `${minutes}m ago`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours}h ago`;
  return `${Math.floor(hours / 24)}d ago`;
}

function sourceStatus(source: SourceResponse): "Ready" | "Syncing" | "Warning" {
  if (source.syncStatus === "ACTIVE") return "Ready";
  return source.syncStatus === "BROKEN" ? "Warning" : "Syncing";
}

export function AIAgentPageFeature() {
  const activeWorkspaceId = useActiveWorkspace();

  // Navigation & Mode States
  const [activeTab, setActiveTab] = useState<AgentTab>("overview");
  const [serviceMode, setServiceMode] = useState<AgentServiceMode>("customer-support");
  const [releaseMode, setReleaseMode] = useState<ReleaseMode>("SHADOW");
  const [isMobileOpen, setIsMobileOpen] = useState(false);
  const [releaseModalOpen, setReleaseModalOpen] = useState(false);

  // Business Data States
  const [prompt, setPrompt] = useState(
    "Respond helpfully, clearly, and concisely in English. Only reference verified knowledge sources. If information is incomplete, request clarification or offer seamless handoff to human support."
  );
  const [liveSources, setLiveSources] = useState<SourceResponse[] | null>(null);
  const [gaps, setGaps] = useState<GapSuggestionResponse[] | null>(null);
  const [citations, setCitations] = useState<ContentCitationRow[] | null>(null);
  const [dataLoadFailed, setDataLoadFailed] = useState(false);

  useEffect(() => {
    if (!activeWorkspaceId) return;
    let cancelled = false;

    Promise.all([
      knowledgeSourceService.listSources(),
      knowledgeGapSuggestionService.listSuggestions("NEW"),
      knowledgeAnalyticsService.getContentCitations(),
    ])
      .then(([nextSources, nextGaps, nextCitations]) => {
        if (cancelled) return;
        setLiveSources(nextSources);
        setGaps(nextGaps);
        setCitations(nextCitations);
        setDataLoadFailed(false);
      })
      .catch(() => {
        if (!cancelled) setDataLoadFailed(true);
      });

    return () => {
      cancelled = true;
    };
  }, [activeWorkspaceId]);

  const readiness = useMemo(
    () => Math.round((readinessItems.filter((item) => item.state === "ready").length / readinessItems.length) * 100),
    []
  );

  const sourceRows = useMemo(() => {
    if (!liveSources) return fallbackSources;
    return liveSources.map((source) => ({
      name: source.name,
      type: source.connectorKind === "PDF_UPLOAD" ? "Document" : source.connectorKind === "WEBSITE_CRAWL" ? "Website" : "GitHub",
      updated: formatRelativeTime(source.lastSyncedAt),
      chunks: source.pendingChangeCount,
      status: sourceStatus(source),
      cited: source.defaultFinEnabled ? "Enabled" : "Disabled",
    }));
  }, [liveSources]);

  const readySourceCount = sourceRows.filter((source) => source.status === "Ready").length;

  const citationCoverage = useMemo(() => {
    if (!citations?.length) return 91;
    const total = citations.reduce((sum, item) => sum + item.totalCitations, 0);
    if (!total) return 0;
    return Math.round(
      (citations.reduce((sum, item) => sum + item.supportedRatio * item.totalCitations, 0) / total) * 100
    );
  }, [citations]);

  const gapCount = gaps?.length ?? 8;
  const gapRows = useMemo(() => {
    if (!gaps?.length) {
      return [
        { topic: "Rural & Remote Area Delivery Surcharges", impact: "High Impact", queries: 12 },
        { topic: "Accessory Limited Warranty Claim Steps", impact: "Needs Coverage", queries: 9 },
        { topic: "Corporate Tax Invoice Correction", impact: "Needs Coverage", queries: 6 },
      ];
    }
    return gaps.slice(0, 3).map((gap) => ({
      topic: gap.suggestedTopic,
      impact: gap.impactScore >= 70 ? "High Impact" : "Needs Coverage",
      queries: gap.sampleQueries.length,
    }));
  }, [gaps]);

  return (
    <div className="flex h-full min-h-0 w-full overflow-hidden bg-[#090a0d] text-slate-300 font-sans">
      {/* 1. Sub-Sidebar */}
      <AIAgentSubSidebar
        activeTab={activeTab}
        onSelectTab={(tab) => setActiveTab(tab)}
        serviceMode={serviceMode}
        onChangeServiceMode={setServiceMode}
        releaseMode={releaseMode}
        isMobileOpen={isMobileOpen}
        onCloseMobile={() => setIsMobileOpen(false)}
        onOpenStudio={() => setActiveTab("test")}
        onContinueSetup={() => setActiveTab("instructions")}
        onboardingProgress={{ completed: 3, total: 5 }}
      />

      {/* 2. Main Content Area */}
      <div className="flex min-w-0 flex-1 flex-col overflow-hidden bg-[#090a0d]">
        {/* Top Header Bar */}
        <AIAgentTopBar
          activeTab={activeTab}
          onOpenMobileMenu={() => setIsMobileOpen(true)}
          releaseMode={releaseMode}
          onOpenTestLab={() => setActiveTab("test")}
          onOpenReleaseModal={() => setReleaseModalOpen(true)}
        />

        {/* Dynamic View Content Area */}
        <main className="no-scrollbar min-h-0 flex-1 overflow-y-auto bg-[#090a0d]">
          {activeTab === "overview" && (
            <OverviewView
              onSelectTab={(tab) => setActiveTab(tab)}
              releaseMode={releaseMode}
              readiness={readiness}
              readinessItems={readinessItems}
              readySourceCount={readySourceCount}
            />
          )}

          {activeTab === "knowledge" && (
            <KnowledgeView
              sources={sourceRows}
              readySourceCount={readySourceCount}
              citationCoverage={citationCoverage}
              gapCount={gapCount}
              gapRows={gapRows}
              dataLoadFailed={dataLoadFailed}
            />
          )}

          {activeTab === "instructions" && (
            <InstructionsView
              prompt={prompt}
              onChangePrompt={setPrompt}
            />
          )}

          {activeTab === "attributes" && <AttributesView />}

          {activeTab === "handoff" && <HandoffView />}

          {activeTab === "workflows" && <WorkflowsView />}

          {activeTab === "test" && <TestLabView />}

          {activeTab === "release" && (
            <ReleaseView
              releaseMode={releaseMode}
              onChangeReleaseMode={setReleaseMode}
              onOpenTestLab={() => setActiveTab("test")}
            />
          )}

          {activeTab === "quality" && <QualityView />}

          {activeTab === "settings" && <SettingsView />}
        </main>
      </div>

      {/* Release Confirmation Dialog */}
      {releaseModalOpen && (
        <div className="fixed inset-0 z-[100] flex items-center justify-center bg-black/75 p-4 backdrop-blur-xs animate-in fade-in duration-100 font-sans">
          <div
            role="dialog"
            aria-modal="true"
            aria-labelledby="release-dialog-title"
            className="w-full max-w-md rounded-2xl border border-white/10 bg-[#151820] p-5 shadow-2xl text-slate-300"
          >
            <div className="flex items-start justify-between gap-3">
              <div>
                <h2 id="release-dialog-title" className="text-sm font-semibold text-white">
                  Confirm Deployment Mode Change
                </h2>
                <p className="mt-1 text-xs text-slate-400 leading-relaxed">
                  You are switching the runtime agent to{" "}
                  <strong className="text-white">
                    {releaseMode === "LIVE" ? "Live Production" : releaseMode === "SHADOW" ? "Shadow Mode" : "Disabled (Off)"}
                  </strong>
                  . The current draft instructions and safety rules will take immediate effect.
                </p>
              </div>
              <button
                onClick={() => setReleaseModalOpen(false)}
                className="rounded-lg p-1 text-slate-400 hover:bg-white/5 hover:text-white cursor-pointer"
                aria-label="Close dialog"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <div className="mt-4 rounded-xl border border-white/8 bg-white/5 p-3 text-xs text-slate-300 leading-relaxed flex items-start gap-2.5">
              <AlertCircle className="h-4 w-4 text-amber-400 shrink-0 mt-0.5" />
              <span>
                6 test cases are currently below benchmark confidence. We recommend retaining Shadow mode until evaluation criteria are fully verified.
              </span>
            </div>

            <div className="mt-5 flex justify-end gap-2">
              <button
                onClick={() => setReleaseModalOpen(false)}
                className="rounded-lg border border-white/10 bg-white/5 px-3 py-1.5 text-xs text-slate-300 hover:bg-white/10 hover:text-white cursor-pointer"
              >
                Cancel
              </button>
              <button
                onClick={() => {
                  setReleaseModalOpen(false);
                  setReleaseMode("SHADOW");
                }}
                className="rounded-lg border border-white/10 bg-white/10 px-3 py-1.5 text-xs font-medium text-white hover:bg-white/15 cursor-pointer"
              >
                Retain Shadow
              </button>
              <button
                onClick={() => {
                  setReleaseModalOpen(false);
                  setReleaseMode("LIVE");
                }}
                className="rounded-lg bg-indigo-500 px-3 py-1.5 text-xs font-semibold text-white hover:bg-indigo-400 cursor-pointer shadow-sm"
              >
                Confirm Live
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
