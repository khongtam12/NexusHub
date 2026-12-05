"use client";

import { useState, type ComponentType } from "react";
import {
  LayoutGrid,
  BookOpen,
  MessageSquareText,
  ArrowRightLeft,
  MessageSquare,
  Globe,
  BarChart2,
  SlidersHorizontal,
  ChevronDown,
  X,
  Shield,
  Check,
} from "lucide-react";
import type { FinAiReleasePreflight } from "@/services/fin-ai-release.service";
import type { AgentTab, ReleaseMode } from "../types";

interface SubSidebarProps {
  activeTab: AgentTab;
  onSelectTab: (tab: AgentTab) => void;
  releaseMode: ReleaseMode;
  liveChannelCount?: number;
  deploymentLoading?: boolean;
  preflight?: FinAiReleasePreflight | null;
  readySourceCount?: number;
  isMobileOpen?: boolean;
  onCloseMobile?: () => void;
  canOpenTab: (tab: AgentTab) => boolean;
}

interface SetupStepConfig {
  tab: AgentTab;
  label: string;
  icon: ComponentType<{ className?: string }>;
  gateCodes: string[];
  badge?: "Required" | "Optional";
}

export function AIAgentSubSidebar({
  activeTab,
  onSelectTab,
  releaseMode,
  liveChannelCount = 0,
  deploymentLoading = false,
  preflight = null,
  readySourceCount = 0,
  isMobileOpen = false,
  onCloseMobile,
  canOpenTab,
}: SubSidebarProps) {
  const [setupOpen, setSetupOpen] = useState(true);
  const hasLiveChannels = releaseMode === "LIVE" || liveChannelCount > 0;

  const handleItemClick = (tab: AgentTab) => {
    onSelectTab(tab);
    if (onCloseMobile) {
      onCloseMobile();
    }
  };

  const getNavItemClass = (tab: AgentTab) =>
    `flex w-full items-center justify-between rounded-lg px-2.5 py-1.5 text-left text-xs font-medium transition-colors duration-150 ease-out cursor-pointer min-w-0 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] ${
      activeTab === tab
        ? "bg-[#191E28] text-[#F5F6F8] font-semibold border-l-2 border-[#DCE6F2]"
        : "text-[#B5BBC5] hover:bg-[#191E28]/60 hover:text-[#F5F6F8]"
    }`;

  const isGatePassed = (codes: string[], fallback = false): boolean => {
    if (!preflight?.gates?.length) return fallback;
    const match = preflight.gates.find((g) => codes.includes(g.code));
    return match ? match.passed : fallback;
  };

  const allSetupSteps: SetupStepConfig[] = [
    {
      tab: "knowledge",
      label: "Knowledge",
      icon: BookOpen,
      gateCodes: ["KNOWLEDGE_SYNCED", "KNOWLEDGE_READY"],
      badge: "Required",
    },
    {
      tab: "instructions",
      label: "Tone & Instructions",
      icon: MessageSquareText,
      gateCodes: ["PROMPT_PUBLISHED", "INSTRUCTIONS_PUBLISHED"],
      badge: "Required",
    },
    {
      tab: "policies",
      label: "Policies",
      icon: Shield,
      gateCodes: ["POLICY_PUBLISHED", "POLICIES_PUBLISHED"],
      badge: "Required",
    },
    {
      tab: "handoff",
      label: "Team Handoff",
      icon: ArrowRightLeft,
      gateCodes: ["HANDOFF_AVAILABLE", "HANDOFF_READY"],
      badge: "Required",
    },
    {
      tab: "test",
      label: "Test Replies",
      icon: MessageSquare,
      gateCodes: ["EVALUATION_PASSED"],
      badge: "Optional",
    },
    {
      tab: "release",
      label: "Go Live",
      icon: Globe,
      gateCodes: [],
    },
  ];
  const setupSteps = allSetupSteps.filter((step) => canOpenTab(step.tab));

  const isStepDone = (step: SetupStepConfig): boolean => {
    if (step.tab === "release") return hasLiveChannels;
    if (step.tab === "knowledge") return isGatePassed(step.gateCodes, readySourceCount > 0);
    return isGatePassed(step.gateCodes, false);
  };

  const completedCount = setupSteps.filter(isStepDone).length;
  const isLive = hasLiveChannels;
  const showTimeline = releaseMode !== "LIVE";

  const renderContent = () => (
    <div className="flex h-full flex-col overflow-hidden bg-[#0B0D12] text-[#B5BBC5] font-sans border-r border-white/[0.07]">
      {/* 1. Header: Brand */}
      <div className="shrink-0 border-b border-white/[0.07] p-3.5">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2.5">
            <div>
              <div className="text-xs font-semibold text-[#F5F6F8] tracking-tight">Fin AI Agent</div>
              <div className="text-[11px] text-[#8B93A1]">Customer support assistant</div>
            </div>
          </div>

          {onCloseMobile && (
            <button
              onClick={onCloseMobile}
              className="flex h-6 w-6 items-center justify-center rounded-md text-[#8B93A1] hover:bg-[#141820] hover:text-[#F5F6F8] lg:hidden cursor-pointer transition-colors duration-150"
              aria-label="Close menu"
            >
              <X className="h-3.5 w-3.5" />
            </button>
          )}
        </div>
      </div>

      {/* 2. Navigation items */}
      <nav className="no-scrollbar flex-1 space-y-4 overflow-y-auto p-3 text-xs" aria-label="Fin AI Agent Navigation">
        {/* GET STARTED */}
        <div className="space-y-0.5">
          <div className="px-2 py-1 text-[11px] font-medium text-[#7D8594]">
            Get Started
          </div>
          <button
            onClick={() => handleItemClick("overview")}
            className={getNavItemClass("overview")}
          >
            <div className="flex items-center gap-2 truncate min-w-0">
              <LayoutGrid className="h-3.5 w-3.5 shrink-0 text-[#8B93A1]" />
              <span className="truncate">Overview</span>
            </div>
            {!deploymentLoading && isLive && (
              <span className="rounded-full bg-emerald-500/15 px-1.5 py-0.5 text-[10px] font-medium text-emerald-300 shrink-0">
                Live
              </span>
            )}
          </button>
        </div>

        {/* SETUP FLOW (Timeline when configuring, compact list when Live) */}
        <div className="space-y-1">
          <div className="flex items-center justify-between px-2 py-1 text-[#7D8594]">
            <button
              type="button"
              onClick={() => setSetupOpen((v) => !v)}
              className="flex items-center gap-1.5 text-[11px] font-medium text-[#7D8594] hover:text-[#F5F6F8] transition-colors duration-150 focus:outline-none cursor-pointer truncate min-w-0"
            >
              <ChevronDown
                className={`h-3 w-3 shrink-0 transition-transform duration-200 ${
                  setupOpen ? "rotate-0" : "-rotate-90"
                }`}
              />
              <span className="truncate">
                {deploymentLoading ? "Agent Setup" : showTimeline ? "Setup Flow" : "Agent Setup"}
              </span>
            </button>
            {!deploymentLoading && showTimeline && setupSteps.length > 0 && (
              <span className="text-[10px] font-medium tabular-nums text-[#7D8594]">
                {completedCount}/{setupSteps.length}
              </span>
            )}
          </div>

          {setupOpen && deploymentLoading && (
            <div className="space-y-1.5 px-2 pt-1" aria-busy="true" aria-label="Loading agent setup">
              {setupSteps.map((step) => (
                <div
                  key={step.tab}
                  className="h-7 w-full animate-pulse rounded-lg bg-white/[0.04]"
                />
              ))}
            </div>
          )}

          {setupOpen && !deploymentLoading && showTimeline && (
            <div className="relative pl-1 pt-0.5">
              {setupSteps.map((step, index) => {
                const done = isStepDone(step);
                const active = activeTab === step.tab;
                const isLast = index === setupSteps.length - 1;
                const stepNumber = index + 1;

                return (
                  <div key={step.tab} className="relative flex items-stretch">
                    {/* Vertical connector + Step indicator */}
                    <div className="relative flex w-6 shrink-0 flex-col items-center">
                      {!isLast && (
                        <span
                          aria-hidden="true"
                          className={`absolute top-5 bottom-0 w-px ${
                            done ? "bg-emerald-500/40" : "bg-white/[0.09]"
                          }`}
                        />
                      )}
                      <span
                        className={`relative z-10 mt-1.5 flex h-4.5 w-4.5 items-center justify-center rounded-full border text-[10px] font-semibold transition-colors ${
                          done
                            ? "border-emerald-500/60 bg-emerald-500/20 text-emerald-300"
                            : active
                              ? "border-[#DCE6F2] bg-[#191E28] text-[#F5F6F8] ring-2 ring-[#DCE6F2]/25"
                              : "border-white/[0.15] bg-[#12151C] text-[#8B93A1]"
                        }`}
                      >
                        {done ? <Check className="h-2.5 w-2.5 stroke-[2.5]" /> : stepNumber}
                      </span>
                    </div>

                    {/* Clickable step row */}
                    <button
                      type="button"
                      onClick={() => handleItemClick(step.tab)}
                      className={`mb-1 flex flex-1 items-center justify-between gap-1.5 rounded-lg px-2 py-1.5 text-left text-xs font-medium transition-colors duration-150 ease-out cursor-pointer min-w-0 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] ${
                        active
                          ? "bg-[#191E28] text-[#F5F6F8] font-semibold"
                          : "text-[#B5BBC5] hover:bg-[#191E28]/60 hover:text-[#F5F6F8]"
                      }`}
                    >
                      <span className="truncate">{step.label}</span>
                      {step.tab === "release" ? (
                        <span
                          className={`inline-flex items-center gap-1 rounded-full px-1.5 py-0.5 text-[10px] font-medium shrink-0 ${
                            hasLiveChannels
                              ? "bg-emerald-500/15 text-emerald-300"
                              : releaseMode === "SHADOW"
                                ? "bg-amber-500/15 text-amber-300"
                                : "bg-white/[0.06] text-[#8B93A1]"
                          }`}
                        >
                          <span
                            className={`h-1.5 w-1.5 rounded-full ${
                              hasLiveChannels
                                ? "bg-emerald-400"
                                : releaseMode === "SHADOW"
                                  ? "bg-amber-400"
                                  : "bg-[#8B93A1]"
                            }`}
                          />
                          {hasLiveChannels
                            ? `Live (${liveChannelCount})`
                            : releaseMode === "SHADOW"
                              ? "Preview"
                              : "Draft"}
                        </span>
                      ) : (
                        !done &&
                        step.badge && (
                          <span
                            className={`text-[10px] font-medium shrink-0 ${
                              step.badge === "Required" ? "text-amber-300/90" : "text-[#7D8594]"
                            }`}
                          >
                            {step.badge}
                          </span>
                        )
                      )}
                    </button>
                  </div>
                );
              })}
            </div>
          )}

          {setupOpen && !deploymentLoading && !showTimeline && (
            <div className="space-y-0.5 pt-0.5">
              {setupSteps.map((step) => {
                const Icon = step.icon;
                return (
                  <button
                    key={step.tab}
                    type="button"
                    onClick={() => handleItemClick(step.tab)}
                    className={getNavItemClass(step.tab)}
                  >
                    <div className="flex items-center gap-2 truncate min-w-0">
                      <Icon className="h-3.5 w-3.5 shrink-0 text-[#8B93A1]" />
                      <span className="truncate">{step.label}</span>
                    </div>
                    {step.tab === "release" && (
                      <span className="h-2 w-2 rounded-full shrink-0 bg-emerald-400" />
                    )}
                  </button>
                );
              })}
            </div>
          )}
        </div>

        {/* MONITOR & SETTINGS */}
        {(canOpenTab("quality") || canOpenTab("settings")) && (
          <div className="space-y-0.5">
            <div className="px-2 py-1 text-[11px] font-medium text-[#7D8594]">
              Monitor &amp; Settings
            </div>
            {canOpenTab("quality") && (
              <button
                onClick={() => handleItemClick("quality")}
                className={getNavItemClass("quality")}
              >
                <div className="flex items-center gap-2 truncate min-w-0">
                  <BarChart2 className="h-3.5 w-3.5 shrink-0 text-[#8B93A1]" />
                  <span className="truncate">Reply Quality</span>
                </div>
              </button>
            )}
            {canOpenTab("settings") && (
              <button
                onClick={() => handleItemClick("settings")}
                className={getNavItemClass("settings")}
              >
                <div className="flex items-center gap-2 truncate min-w-0">
                  <SlidersHorizontal className="h-3.5 w-3.5 shrink-0 text-[#8B93A1]" />
                  <span className="truncate">Settings</span>
                </div>
              </button>
            )}
          </div>
        )}
      </nav>
    </div>
  );

  return (
    <>
      <aside className="hidden h-full w-60 shrink-0 xl:w-62.5 lg:block">
        {renderContent()}
      </aside>

      {isMobileOpen && (
        <div className="fixed inset-0 z-50 flex lg:hidden">
          <div
            className="fixed inset-0 bg-black/60 backdrop-blur-xs transition-opacity"
            onClick={onCloseMobile}
            aria-hidden="true"
          />
          <div className="relative z-50 flex h-full w-62.5 max-w-[85vw] flex-col shadow-2xl animate-in slide-in-from-left duration-200">
            {renderContent()}
          </div>
        </div>
      )}
    </>
  );
}
