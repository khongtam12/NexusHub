"use client";

import { useEffect, useMemo, useState } from "react";
import { Button } from "antd";
import { WarningOutlined } from "@ant-design/icons";
import { ConfirmationModal } from "./components/shared/confirmation-modal";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { knowledgeAnalyticsService, type ContentCitationRow } from "@/services/knowledge-analytics.service";
import { knowledgeGapSuggestionService, type GapSuggestionResponse } from "@/services/knowledge-gap-suggestion.service";
import { knowledgeSourceService, type SourceResponse } from "@/services/knowledge-source.service";
import {
  finAiDeploymentService,
  type FinAiChannel,
} from "@/services/fin-ai-deployment.service";
import { channelService, type ChannelResponse } from "@/services/channel.service";
import { toast } from "@/components/ui/toast";

import type { AgentServiceMode, AgentTab, ReadinessItem, ReleaseMode } from "./types";
import { AIAgentSubSidebar } from "./components/ai-agent-sub-sidebar";
import { AIAgentTopBar } from "./components/ai-agent-top-bar";
import { OverviewView } from "./components/views/overview-view";
import { KnowledgeView } from "./components/views/knowledge-view";
import { InstructionsView } from "./tabs/instructions";
import { PolicyView } from "./tabs/policy";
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
  const [releaseMode, setReleaseMode] = useState<ReleaseMode>("OFF");
  const [channelTypeModes, setChannelTypeModes] = useState<Partial<Record<FinAiChannel, ReleaseMode>>>({});
  const [channelModes, setChannelModes] = useState<Record<string, ReleaseMode>>({});
  const [releaseChannels, setReleaseChannels] = useState<ChannelResponse[]>([]);
  const [channelsLoadFailed, setChannelsLoadFailed] = useState(false);
  const [deploymentLoading, setDeploymentLoading] = useState(true);
  const [deploymentSaving, setDeploymentSaving] = useState(false);
  const [globalEnabled, setGlobalEnabled] = useState(true);
  const [isMobileOpen, setIsMobileOpen] = useState(false);
  const [releaseModalOpen, setReleaseModalOpen] = useState(false);

  // Business Data States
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

  useEffect(() => {
    if (!activeWorkspaceId) return;
    let cancelled = false;
    Promise.all([
      channelService.getChannelsByTenant(activeWorkspaceId),
      finAiDeploymentService.get(),
    ])
      .then(([channels, deployment]) => {
        if (cancelled) return;
        const channelIds = new Set(channels.map((channel) => channel.id));
        const activeChannelModes = Object.fromEntries(
          Object.entries(deployment.channel_modes).filter(([channelId]) => channelIds.has(channelId)),
        );
        setReleaseChannels(channels);
        setReleaseMode(deployment.mode);
        setChannelTypeModes(deployment.channel_type_modes);
        setChannelModes(activeChannelModes);
        setGlobalEnabled(deployment.global_enabled);
        setChannelsLoadFailed(false);
      })
      .catch(() => {
        if (!cancelled) {
          setChannelsLoadFailed(true);
          toast.error("Could not load connected channels and AI runtime settings.");
        }
      })
      .finally(() => {
        if (!cancelled) setDeploymentLoading(false);
      });
    return () => { cancelled = true; };
  }, [activeWorkspaceId]);

  const saveDeployment = async (
    nextMode: ReleaseMode,
    nextChannels = channelModes,
    nextChannelTypes = channelTypeModes,
    reason = `Changed tenant runtime mode to ${nextMode}`,
  ) => {
    setDeploymentSaving(true);
    try {
      const deployment = await finAiDeploymentService.update(
        nextMode,
        nextChannelTypes,
        nextChannels,
        reason,
      );
      setReleaseMode(deployment.mode);
      setChannelTypeModes(deployment.channel_type_modes);
      setChannelModes(deployment.channel_modes);
      setGlobalEnabled(deployment.global_enabled);
      toast.success(`Fin AI is now ${deployment.mode.toLowerCase()}.`);
    } catch {
      toast.error("The deployment change was not saved.");
    } finally {
      setDeploymentSaving(false);
    }
  };

  const changeChannelMode = async (channelId: string, mode: ReleaseMode | null) => {
    const nextChannels = { ...channelModes };
    if (mode) nextChannels[channelId] = mode;
    else delete nextChannels[channelId];
    await saveDeployment(
      releaseMode,
      nextChannels,
      channelTypeModes,
      mode
        ? `Changed channel ${channelId} runtime mode to ${mode}`
        : `Reset channel ${channelId} to inherited runtime mode`,
    );
  };

  const changeChannelTypeMode = async (channelType: FinAiChannel, mode: ReleaseMode | null) => {
    const nextChannelTypes = { ...channelTypeModes };
    if (mode) nextChannelTypes[channelType] = mode;
    else delete nextChannelTypes[channelType];
    await saveDeployment(
      releaseMode,
      channelModes,
      nextChannelTypes,
      mode
        ? `Changed ${channelType} default runtime mode to ${mode}`
        : `Reset ${channelType} to tenant runtime mode`,
    );
  };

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
    <div className="flex h-full min-h-0 w-full overflow-hidden bg-[#0B0D12] text-[#B5BBC5] font-sans">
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
      <div className="flex min-w-0 flex-1 flex-col overflow-hidden bg-[#0B0D12]">
        {/* Top Header Bar */}
        <AIAgentTopBar
          activeTab={activeTab}
          onOpenMobileMenu={() => setIsMobileOpen(true)}
          releaseMode={releaseMode}
          onOpenTestLab={() => setActiveTab("test")}
          onOpenReleaseModal={() => setReleaseModalOpen(true)}
        />

        {/* Dynamic View Content Area */}
        <main className="no-scrollbar min-h-0 flex-1 overflow-y-auto bg-[#0B0D12]">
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
            <InstructionsView onOpenTestLab={() => setActiveTab("test")} />
          )}

          {activeTab === "policies" && (
            <PolicyView onOpenTestLab={() => setActiveTab("test")} />
          )}

          {activeTab === "attributes" && <AttributesView />}

          {activeTab === "handoff" && <HandoffView />}

          {activeTab === "workflows" && <WorkflowsView />}

          {activeTab === "test" && <TestLabView />}

          {activeTab === "release" && (
            <ReleaseView
              releaseMode={releaseMode}
              channels={releaseChannels}
              channelTypeModes={channelTypeModes}
              channelModes={channelModes}
              channelsLoadFailed={channelsLoadFailed}
              globalEnabled={globalEnabled}
              loading={deploymentLoading}
              saving={deploymentSaving}
              onChangeReleaseMode={(mode) => void saveDeployment(mode)}
              onChangeChannelTypeMode={(channelType, mode) => void changeChannelTypeMode(channelType, mode)}
              onChangeChannelMode={(channelId, mode) => void changeChannelMode(channelId, mode)}
              onOpenTestLab={() => setActiveTab("test")}
            />
          )}

          {activeTab === "quality" && <QualityView />}

          {activeTab === "settings" && <SettingsView />}
        </main>
      </div>

      {/* Release Confirmation Dialog - Using shared ConfirmationModal */}
      <ConfirmationModal
        open={releaseModalOpen}
        type="info"
        title="Confirm Deployment Mode Change"
        description={
          <p>
            You are switching the runtime agent to{" "}
            <strong className="text-[#F5F6F8]">
              {releaseMode === "LIVE" ? "Live Production" : releaseMode === "SHADOW" ? "Shadow Mode" : "Disabled (Off)"}
            </strong>
            . Only published instructions and policies are used by customer-facing responses.
          </p>
        }
        extraContent={
          <div className="rounded-lg border border-amber-500/30 bg-amber-500/10 p-3 text-xs text-amber-200 flex items-start gap-2.5">
            <WarningOutlined className="text-amber-400 shrink-0 mt-0.5 text-sm" />
            <span>
              6 test cases are currently below benchmark confidence. We recommend retaining Shadow mode until evaluation criteria are fully verified.
            </span>
          </div>
        }
        confirmText="Confirm Live"
        cancelText="Cancel"
        onConfirm={() => {
          setReleaseModalOpen(false);
          void saveDeployment("LIVE");
        }}
        onCancel={() => setReleaseModalOpen(false)}
        extraFooterActions={
          <Button
            onClick={() => {
              setReleaseModalOpen(false);
              void saveDeployment("SHADOW");
            }}
            className="!h-9 !px-3.5 !rounded-lg text-xs !bg-transparent !border-[#242A35] hover:!border-[#343D4C] !text-[#B5BBC5] hover:!text-[#F5F6F8] transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#8582EA]"
          >
            Retain Shadow
          </Button>
        }
      />
    </div>
  );
}
