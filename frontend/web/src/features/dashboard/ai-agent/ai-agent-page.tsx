"use client";

import { useEffect, useMemo, useState } from "react";
import { Button } from "antd";
import { ConfirmationModal } from "./components/shared/confirmation-modal";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import {
  knowledgeAnalyticsService,
  type ContentCitationRow,
} from "@/services/knowledge-analytics.service";
import {
  knowledgeGapSuggestionService,
  type GapSuggestionResponse,
} from "@/services/knowledge-gap-suggestion.service";
import {
  knowledgeSourceService,
  type SourcePageResponse,
} from "@/services/knowledge-source.service";
import {
  finAiDeploymentService,
  type FinAiChannel,
} from "@/services/fin-ai-deployment.service";
import {
  finAiReleaseService,
  type FinAiReleasePreflight,
} from "@/services/fin-ai-release.service";
import {
  channelService,
  type ChannelResponse,
} from "@/services/channel.service";
import { toast } from "@/components/ui/toast";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";

import type { AgentTab, ReadinessItem, ReleaseMode } from "./types";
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
  {
    id: "knowledge",
    label: "Help content & guides",
    detail: "Articles and FAQs Fin references when replying",
    state: "ready",
    targetTab: "knowledge",
  },
  {
    id: "instructions",
    label: "Tone & reply instructions",
    detail: "Set how Fin greets and speaks to customers",
    state: "review",
    targetTab: "instructions",
  },
  {
    id: "test",
    label: "Preview customer replies",
    detail: "Try common questions before customers see answers",
    state: "review",
    targetTab: "test",
  },
  {
    id: "release",
    label: "Customer channels",
    detail: "Choose which channels Fin handles",
    state: "ready",
    targetTab: "release",
  },
];

interface AIAgentPageFeatureProps {
  initialTab?: AgentTab;
  initialTestRunId?: string;
}

export function AIAgentPageFeature({
  initialTab = "overview",
  initialTestRunId,
}: AIAgentPageFeatureProps) {
  const activeWorkspaceId = useActiveWorkspace();
  const { can } = usePermissions();
  const canManageAgent = can(PERMISSIONS.automation.manageAgent);
  const canReleaseAgent = can(PERMISSIONS.automation.releaseAgent);
  const canViewQuality = can(PERMISSIONS.automation.viewQuality);
  const canViewKnowledgeAnalytics = can(PERMISSIONS.knowledge.viewAnalytics);

  // Navigation & Mode States
  const [activeTab, setActiveTab] = useState<AgentTab>(initialTab);
  const [releaseMode, setReleaseMode] = useState<ReleaseMode>("OFF");
  const [channelTypeModes, setChannelTypeModes] = useState<
    Partial<Record<FinAiChannel, ReleaseMode>>
  >({});
  const [channelModes, setChannelModes] = useState<Record<string, ReleaseMode>>(
    {},
  );
  const [releaseChannels, setReleaseChannels] = useState<ChannelResponse[]>([]);
  const [channelsLoadFailed, setChannelsLoadFailed] = useState(false);
  const [deploymentLoading, setDeploymentLoading] = useState(true);
  const [deploymentSaving, setDeploymentSaving] = useState(false);
  const [globalEnabled, setGlobalEnabled] = useState(true);
  const [isMobileOpen, setIsMobileOpen] = useState(false);
  const [releaseModalOpen, setReleaseModalOpen] = useState(false);
  const [instructionsDirty, setInstructionsDirty] = useState(false);
  const [pendingTab, setPendingTab] = useState<AgentTab | null>(null);
  const [testPromptVersionId, setTestPromptVersionId] = useState<
    string | undefined
  >();

  // Business Data States
  const [sourceSummary, setSourceSummary] = useState<SourcePageResponse | null>(
    null,
  );
  const [gaps, setGaps] = useState<GapSuggestionResponse[] | null>(null);
  const [citations, setCitations] = useState<ContentCitationRow[] | null>(null);
  const [dataLoadFailed, setDataLoadFailed] = useState(false);
  const [preflight, setPreflight] = useState<FinAiReleasePreflight | null>(null);

  useEffect(() => {
    if (!activeWorkspaceId) return;
    let cancelled = false;

    Promise.all([
      knowledgeSourceService.searchSources({ page: 0, size: 1 }),
      knowledgeGapSuggestionService.listSuggestions("NEW"),
      // Gateway yêu cầu knowledge:view_analytics; không có quyền thì bỏ qua thay vì làm hỏng cả khối dữ liệu.
      canViewKnowledgeAnalytics
        ? knowledgeAnalyticsService.getContentCitations()
        : Promise.resolve<ContentCitationRow[]>([]),
    ])
      .then(([nextSourceSummary, nextGaps, nextCitations]) => {
        if (cancelled) return;
        setSourceSummary(nextSourceSummary);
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
  }, [activeWorkspaceId, canViewKnowledgeAnalytics]);

  useEffect(() => {
    if (!activeWorkspaceId) return;
    let cancelled = false;
    finAiReleaseService
      .preflight()
      .then((nextPreflight) => {
        if (!cancelled) setPreflight(nextPreflight);
      })
      .catch(() => {
        // Silent: sidebar timeline falls back gracefully when preflight is unavailable
      });
    return () => {
      cancelled = true;
    };
  }, [activeWorkspaceId, activeTab, releaseMode]);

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
          Object.entries(deployment.channel_modes).filter(([channelId]) =>
            channelIds.has(channelId),
          ),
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
          toast.error(
            "Could not load connected channels and AI runtime settings.",
          );
        }
      })
      .finally(() => {
        if (!cancelled) setDeploymentLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [activeWorkspaceId]);

  useEffect(() => {
    if (!activeWorkspaceId) return;
    let cancelled = false;
    finAiReleaseService
      .preflight()
      .then((nextPreflight) => {
        if (!cancelled) setPreflight(nextPreflight);
      })
      .catch(() => {
        // Silent: sidebar timeline falls back gracefully when preflight is unavailable
      });
    return () => {
      cancelled = true;
    };
  }, [activeWorkspaceId, activeTab, releaseMode]);

  const saveDeployment = async (
    nextMode: ReleaseMode,
    nextChannels = channelModes,
    nextChannelTypes = channelTypeModes,
    reason = `Changed tenant runtime mode to ${nextMode}`,
  ) => {
    if (!canReleaseAgent) {
      toast.error("You do not have permission to release Fin AI.");
      return;
    }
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
    } catch (err: unknown) {
      const anyErr = err as {
        response?: {
          data?: { detail?: string | { code?: string; detail?: string } };
        };
        message?: string;
      };
      const detail = anyErr?.response?.data?.detail;
      if (typeof detail === "object" && detail?.code === "PREFLIGHT_FAILED") {
        toast.error(
          "Cannot turn on Live replies yet. Please review your Go Live checklist first.",
        );
      } else if (typeof detail === "string") {
        toast.error(detail);
      } else {
        toast.error("The deployment change was not saved.");
      }
    } finally {
      setDeploymentSaving(false);
    }
  };

  const changeChannelMode = async (
    channelId: string,
    mode: ReleaseMode | null,
  ) => {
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

  const changeChannelTypeMode = async (
    channelType: FinAiChannel,
    mode: ReleaseMode | null,
  ) => {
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
    () =>
      Math.round(
        (readinessItems.filter((item) => item.state === "ready").length /
          readinessItems.length) *
          100,
      ),
    [],
  );

  const readySourceCount = sourceSummary?.readySourceCount ?? 0;

  const activeChannelCount = useMemo(
    () => releaseChannels.filter((channel) => channel.isActive).length,
    [releaseChannels],
  );

  const citationCoverage = useMemo(() => {
    if (!citations?.length) return 91;
    const total = citations.reduce((sum, item) => sum + item.totalCitations, 0);
    if (!total) return 0;
    return Math.round(
      (citations.reduce(
        (sum, item) => sum + item.supportedRatio * item.totalCitations,
        0,
      ) /
        total) *
        100,
    );
  }, [citations]);

  const gapCount = gaps?.length ?? 8;
  const gapRows = useMemo(() => {
    if (!gaps?.length) {
      return [
        {
          topic: "Rural & Remote Area Delivery Surcharges",
          impact: "High Impact",
          queries: 12,
        },
        {
          topic: "Accessory Limited Warranty Claim Steps",
          impact: "Needs Coverage",
          queries: 9,
        },
        {
          topic: "Corporate Tax Invoice Correction",
          impact: "Needs Coverage",
          queries: 6,
        },
      ];
    }
    return gaps.slice(0, 3).map((gap) => ({
      topic: gap.suggestedTopic,
      impact: gap.impactScore >= 70 ? "High Impact" : "Needs Coverage",
      queries: gap.sampleQueries.length,
    }));
  }, [gaps]);

  const selectTab = (tab: AgentTab) => {
    if (tab === "release" && !canReleaseAgent) return;
    if (tab === "quality" && !canViewQuality) return;
    if (
      [
        "instructions",
        "attributes",
        "policies",
        "handoff",
        "workflows",
        "test",
        "settings",
      ].includes(tab) &&
      !canManageAgent
    )
      return;
    if (
      activeTab === "instructions" &&
      tab !== "instructions" &&
      instructionsDirty
    ) {
      setPendingTab(tab);
      return;
    }
    setActiveTab(tab);
  };

  const openInstructionTest = (promptVersionId?: string) => {
    setTestPromptVersionId(promptVersionId);
    selectTab("test");
  };

  return (
    <div className="flex h-full min-h-0 w-full overflow-hidden bg-[#0B0D12] text-[#B5BBC5] font-sans">
      {/* 1. Sub-Sidebar */}
      <AIAgentSubSidebar
        activeTab={activeTab}
        onSelectTab={selectTab}
        releaseMode={releaseMode}
        preflight={preflight}
        readySourceCount={readySourceCount}
        isMobileOpen={isMobileOpen}
        onCloseMobile={() => setIsMobileOpen(false)}
        canManage={canManageAgent}
        canRelease={canReleaseAgent}
        canViewQuality={canViewQuality}
      />

      {/* 2. Main Content Area */}
      <div className="flex min-w-0 flex-1 flex-col overflow-hidden bg-[#0B0D12]">
        {/* Top Header Bar */}
        <AIAgentTopBar
          activeTab={activeTab}
          onOpenMobileMenu={() => setIsMobileOpen(true)}
          releaseMode={releaseMode}
          onOpenTestLab={() => selectTab("test")}
          onOpenReleaseModal={() => {
            if (!canReleaseAgent) return;
            if (releaseMode === "LIVE") {
              selectTab("release");
            } else {
              setReleaseModalOpen(true);
            }
          }}
          canManage={canManageAgent}
          canRelease={canReleaseAgent}
        />

        {/* Dynamic View Content Area */}
        <main className="no-scrollbar min-h-0 flex-1 overflow-y-auto bg-[#0B0D12]">
          {activeTab === "overview" && (
            <OverviewView
              onSelectTab={selectTab}
              releaseMode={releaseMode}
              readiness={readiness}
              readinessItems={readinessItems}
              readySourceCount={readySourceCount}
              activeChannelCount={activeChannelCount}
              totalChannelCount={releaseChannels.length}
              channelsLoading={deploymentLoading}
              openGapCount={gaps ? gaps.length : null}
            />
          )}

          {activeTab === "knowledge" && (
            <KnowledgeView
              workspaceId={activeWorkspaceId}
              citationCoverage={citationCoverage}
              gapCount={gapCount}
              gapRows={gapRows}
              dataLoadFailed={dataLoadFailed}
            />
          )}

          {activeTab === "instructions" && (
            <InstructionsView
              onOpenTestLab={openInstructionTest}
              onDirtyChange={setInstructionsDirty}
            />
          )}

          {activeTab === "policies" && (
            <PolicyView onOpenTestLab={() => selectTab("test")} />
          )}

          {activeTab === "attributes" && <AttributesView />}

          {activeTab === "handoff" && (
            <HandoffView
              workspaceId={activeWorkspaceId}
              channels={releaseChannels}
            />
          )}

          {activeTab === "workflows" && <WorkflowsView />}

          {activeTab === "test" && (
            <TestLabView
              initialRunId={initialTestRunId}
              initialPromptVersionId={testPromptVersionId}
              onOpenKnowledge={() => selectTab("knowledge")}
              onOpenPolicies={() => selectTab("policies")}
              onOpenInstructions={() => selectTab("instructions")}
            />
          )}

          {activeTab === "release" && (
            <ReleaseView
              workspaceId={activeWorkspaceId}
              releaseMode={releaseMode}
              channels={releaseChannels}
              channelTypeModes={channelTypeModes}
              channelModes={channelModes}
              channelsLoadFailed={channelsLoadFailed}
              globalEnabled={globalEnabled}
              loading={deploymentLoading}
              saving={deploymentSaving}
              onChangeReleaseMode={(mode) => void saveDeployment(mode)}
              onChangeChannelTypeMode={(channelType, mode) =>
                void changeChannelTypeMode(channelType, mode)
              }
              onChangeChannelMode={(channelId, mode) =>
                void changeChannelMode(channelId, mode)
              }
              onOpenGate={selectTab}
            />
          )}

          {activeTab === "quality" && canViewQuality && (
            <QualityView workspaceId={activeWorkspaceId} />
          )}

          {activeTab === "settings" && <SettingsView />}
        </main>
      </div>

      {/* Release Confirmation Dialog - Using shared ConfirmationModal */}
      <ConfirmationModal
        open={releaseModalOpen && canReleaseAgent}
        type="info"
        title="Turn on Live customer replies?"
        description={
          <p>
            Fin AI is currently{" "}
            <strong className="text-[#F5F6F8]">
              {releaseMode === "SHADOW" ? "in Internal preview" : "Paused"}
            </strong>
            . Turning on{" "}
            <strong className="text-[#F5F6F8]">Live for customers</strong> lets
            Fin automatically answer inquiries across your active channels using
            your published help content and instructions.
          </p>
        }
        extraContent={
          <div className="rounded-lg border border-white/[0.08] bg-[#161922] p-3 text-xs text-[#B5BBC5] leading-relaxed">
            {releaseMode === "SHADOW"
              ? "Need to adjust individual channels like Email or Messenger instead? Open Go Live settings below."
              : "Want your team to review replies internally first? Choose Internal preview below before letting Fin reply directly to customers."}
          </div>
        }
        confirmText="Turn on Live replies"
        cancelText="Cancel"
        onConfirm={() => {
          setReleaseModalOpen(false);
          void saveDeployment("LIVE");
        }}
        onCancel={() => setReleaseModalOpen(false)}
        extraFooterActions={
          releaseMode === "SHADOW" ? (
            <Button
              onClick={() => {
                setReleaseModalOpen(false);
                selectTab("release");
              }}
              className="h-9! px-3.5! rounded-lg! text-xs bg-transparent! border-[#242A35]! hover:border-[#343D4C]! text-[#B5BBC5]! hover:text-[#F5F6F8]! transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
            >
              Manage channels
            </Button>
          ) : (
            <Button
              onClick={() => {
                setReleaseModalOpen(false);
                void saveDeployment("SHADOW");
              }}
              className="h-9! px-3.5! rounded-lg! text-xs bg-transparent! border-[#242A35]! hover:border-[#343D4C]! text-[#B5BBC5]! hover:text-[#F5F6F8]! transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
            >
              Use Internal preview
            </Button>
          )
        }
      />

      <ConfirmationModal
        open={pendingTab !== null}
        type="warning"
        title="Discard unsaved changes?"
        description="You have unsaved changes in Tone & Instructions. If you leave this tab now, your edits will not be saved."
        confirmText="Leave without saving"
        cancelText="Keep editing"
        onCancel={() => setPendingTab(null)}
        onConfirm={() => {
          const nextTab = pendingTab;
          setPendingTab(null);
          if (nextTab) {
            setInstructionsDirty(false);
            setActiveTab(nextTab);
          }
        }}
      />
    </div>
  );
}
