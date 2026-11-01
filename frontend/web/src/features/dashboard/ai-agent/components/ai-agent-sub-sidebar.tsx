"use client";

import { useState } from "react";
import {
  Compass,
  BookOpen,
  MessageSquareText,
  Tags,
  ArrowRightLeft,
  Workflow,
  FlaskConical,
  Rocket,
  Activity,
  Settings2,
  ChevronDown,
  Sparkles,
  ArrowUpRight,
  X,
  Layers,
  Check,
  Shield,
  Zap,
} from "lucide-react";
import { Dropdown, Progress, type MenuProps } from "antd";
import type { AgentServiceMode, AgentTab, ReleaseMode } from "../types";

interface SubSidebarProps {
  activeTab: AgentTab;
  onSelectTab: (tab: AgentTab) => void;
  serviceMode: AgentServiceMode;
  onChangeServiceMode: (mode: AgentServiceMode) => void;
  releaseMode: ReleaseMode;
  isMobileOpen?: boolean;
  onCloseMobile?: () => void;
  onOpenStudio?: () => void;
  onContinueSetup?: () => void;
  onboardingProgress?: { completed: number; total: number };
  canManage?: boolean;
  canRelease?: boolean;
  canViewQuality?: boolean;
}

const SERVICE_MODES: { id: AgentServiceMode; label: string; desc: string }[] = [
  { id: "customer-support", label: "Customer Support", desc: "General inquiries and ticket resolution" },
  { id: "sales-lead", label: "Sales & Leads", desc: "Lead qualification and product discovery" },
  { id: "technical-support", label: "Technical Support", desc: "Diagnostics and troubleshooting" },
  { id: "product-advisor", label: "Product Advisory", desc: "Feature recommendations and comparison" },
];

export function AIAgentSubSidebar({
  activeTab,
  onSelectTab,
  serviceMode,
  onChangeServiceMode,
  releaseMode,
  isMobileOpen = false,
  onCloseMobile,
  onOpenStudio,
  onContinueSetup,
  onboardingProgress = { completed: 3, total: 5 },
  canManage = false,
  canRelease = false,
  canViewQuality = false,
}: SubSidebarProps) {
  const [trainingOpen, setTrainingOpen] = useState(true);

  const selectedMode = SERVICE_MODES.find((m) => m.id === serviceMode) ?? SERVICE_MODES[0];

  const handleItemClick = (tab: AgentTab) => {
    onSelectTab(tab);
    if (onCloseMobile) {
      onCloseMobile();
    }
  };

  const modeMenuItems: MenuProps["items"] = SERVICE_MODES.map((mode) => ({
    key: mode.id,
    label: (
      <div className="py-1">
        <div className="flex items-center justify-between text-xs font-medium text-[#F5F6F8]">
          <span>{mode.label}</span>
          {mode.id === serviceMode && <Check className="h-3.5 w-3.5 text-[#DCE6F2]" />}
        </div>
        <div className="text-[11px] text-[#8B93A1]">{mode.desc}</div>
      </div>
    ),
    onClick: () => onChangeServiceMode(mode.id),
  }));

  const getNavItemClass = (tab: AgentTab) =>
    `flex w-full items-center justify-between rounded-lg px-2.5 py-1.5 text-left text-xs font-medium transition-colors duration-150 ease-out cursor-pointer min-w-0 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] ${
      activeTab === tab
        ? "bg-[#191E28] text-[#F5F6F8] font-semibold border-l-2 border-[#DCE6F2]"
        : "text-[#B5BBC5] hover:bg-[#191E28]/60 hover:text-[#F5F6F8]"
    }`;

  const renderContent = () => (
    <div className="flex h-full flex-col overflow-hidden bg-[#0B0D12] text-[#B5BBC5] font-sans border-r border-[#242A35]">
      {/* 1. Header: Brand + Service Selector */}
      <div className="shrink-0 border-b border-[#242A35] p-3.5">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2.5">
            <div>
              <div className="text-xs font-bold text-[#F5F6F8] tracking-tight">Fin AI Agent</div>
              <div className="text-[11px] text-[#8B93A1]">Workspace Assistant</div>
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

        {/* Dropdown: Service Mode */}
        <div className="mt-3">
          <Dropdown menu={{ items: modeMenuItems }} trigger={["click"]} placement="bottomLeft">
            <button
              type="button"
              className="flex w-full items-center justify-between rounded-lg border border-[#242A35] bg-[#141820] px-2.5 py-1.5 text-left text-xs text-[#F5F6F8] transition-colors duration-150 ease-out hover:bg-[#191E28] hover:border-[#343D4C] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
            >
              <div className="min-w-0 flex-1 truncate pr-1">
                <div className="text-[11px] font-medium text-[#8B93A1]">Service Mode</div>
                <div className="truncate text-xs font-semibold text-[#F5F6F8]">{selectedMode.label}</div>
              </div>
              <ChevronDown className="h-3.5 w-3.5 shrink-0 text-[#8B93A1]" />
            </button>
          </Dropdown>
        </div>
      </div>

      {/* 2. Navigation items */}
      <nav className="no-scrollbar flex-1 space-y-4 overflow-y-auto p-3 text-xs" aria-label="Fin AI Agent Navigation">
        {/* GET STARTED */}
        <div className="space-y-0.5">
          <div className="px-2 py-1 text-xs font-medium text-[#8B93A1]">
            Get Started
          </div>
          <button
            onClick={() => handleItemClick("overview")}
            className={getNavItemClass("overview")}
          >
            <div className="flex items-center gap-2 truncate min-w-0">
              <Compass className="h-3.5 w-3.5 shrink-0 text-[#8B93A1]" />
              <span className="truncate">Overview & Readiness</span>
            </div>
          </button>
        </div>

        {/* TRAINING */}
        <div className="space-y-0.5">
          <div className="flex items-center justify-between px-2 py-1 text-[#8B93A1] hover:text-[#F5F6F8] transition-colors duration-150 cursor-pointer select-none">
            <button
              type="button"
              onClick={() => setTrainingOpen((v) => !v)}
              className="flex items-center gap-1.5 text-xs font-medium text-[#8B93A1] focus:outline-none cursor-pointer truncate min-w-0"
            >
              <ChevronDown className={`h-3 w-3 shrink-0 transition-transform duration-200 ${trainingOpen ? "rotate-0 text-[#8B93A1]" : "-rotate-90 text-[#8B93A1]"}`} />
              <span className="truncate">Training</span>
            </button>
          </div>

          {trainingOpen && (
            <div className="space-y-0.5 pt-0.5">
              <button
                onClick={() => handleItemClick("knowledge")}
                className={getNavItemClass("knowledge")}
              >
                <div className="flex items-center gap-2 truncate min-w-0">
                  <BookOpen className="h-3.5 w-3.5 shrink-0 text-[#8B93A1]" />
                  <span className="truncate">Knowledge</span>
                </div>
              </button>

              {canManage && <button
                onClick={() => handleItemClick("instructions")}
                className={getNavItemClass("instructions")}
              >
                <div className="flex items-center gap-2 truncate min-w-0">
                  <MessageSquareText className="h-3.5 w-3.5 shrink-0 text-[#8B93A1]" />
                  <span className="truncate">Instructions</span>
                </div>
              </button>}

              {canManage && <button
                onClick={() => handleItemClick("attributes")}
                className={getNavItemClass("attributes")}
              >
                <div className="flex items-center gap-2 truncate min-w-0">
                  <Tags className="h-3.5 w-3.5 shrink-0 text-[#8B93A1]" />
                  <span className="truncate">Attributes</span>
                </div>
              </button>}

              {canManage && <button
                onClick={() => handleItemClick("policies")}
                className={getNavItemClass("policies")}
              >
                <div className="flex items-center gap-2 truncate min-w-0">
                  <Shield className="h-3.5 w-3.5 shrink-0 text-[#8B93A1]" />
                  <span className="truncate">Policies</span>
                </div>
              </button>}

              {canManage && <button
                onClick={() => handleItemClick("handoff")}
                className={getNavItemClass("handoff")}
              >
                <div className="flex items-center gap-2 truncate min-w-0">
                  <ArrowRightLeft className="h-3.5 w-3.5 shrink-0 text-[#8B93A1]" />
                  <span className="truncate">Handoff Rules</span>
                </div>
              </button>}

              {canManage && <button
                onClick={() => handleItemClick("workflows")}
                className={getNavItemClass("workflows")}
              >
                <div className="flex items-center gap-2 truncate min-w-0">
                  <Workflow className="h-3.5 w-3.5 shrink-0 text-[#8B93A1]" />
                  <span className="truncate">Workflows</span>
                </div>
                <span className="rounded-md px-1.5 py-0.5 text-[9px] font-medium bg-[#191E28] text-[#B5BBC5] border border-[#242A35]">Beta</span>
              </button>}
            </div>
          )}
        </div>

        {/* TESTING */}
        {canManage && <div className="space-y-0.5">
          <div className="px-2 py-1 text-xs font-medium text-[#8B93A1]">
            Testing
          </div>
          <button
            onClick={() => handleItemClick("test")}
            className={getNavItemClass("test")}
          >
            <div className="flex items-center gap-2 truncate min-w-0">
              <FlaskConical className="h-3.5 w-3.5 shrink-0 text-[#8B93A1]" />
              <span className="truncate">AI Test Lab</span>
            </div>
            <span className="rounded-md px-1.5 py-0.5 text-[9px] font-medium bg-[#191E28] text-[#B5BBC5] border border-[#242A35]">Sandbox</span>
          </button>
        </div>}

        {/* RELEASE */}
        {canRelease && <div className="space-y-0.5">
          <div className="px-2 py-1 text-xs font-medium text-[#8B93A1]">
            Deployment
          </div>
          <button
            onClick={() => handleItemClick("release")}
            className={getNavItemClass("release")}
          >
            <div className="flex items-center gap-2 truncate min-w-0">
              <Rocket className="h-3.5 w-3.5 shrink-0 text-[#8B93A1]" />
              <span className="truncate">Release</span>
            </div>
            <span
              className={`h-2 w-2 rounded-full shrink-0 ${
                releaseMode === "LIVE" ? "bg-emerald-400" : releaseMode === "SHADOW" ? "bg-amber-400" : "bg-[#8B93A1]"
              }`}
            />
          </button>
        </div>}

        {/* MONITORING */}
        {canViewQuality && <div className="space-y-0.5">
          <div className="px-2 py-1 text-xs font-medium text-[#8B93A1]">
            Monitoring
          </div>
          <button
            onClick={() => handleItemClick("quality")}
            className={getNavItemClass("quality")}
          >
            <div className="flex items-center gap-2 truncate min-w-0">
              <Activity className="h-3.5 w-3.5 shrink-0 text-[#8B93A1]" />
              <span className="truncate">Quality & Health</span>
            </div>
          </button>
        </div>}

        {/* SETTINGS */}
        {canManage && <div className="space-y-0.5">
          <div className="px-2 py-1 text-xs font-medium text-[#8B93A1]">
            Configuration
          </div>
          <button
            onClick={() => handleItemClick("settings")}
            className={getNavItemClass("settings")}
          >
            <div className="flex items-center gap-2 truncate min-w-0">
              <Settings2 className="h-3.5 w-3.5 shrink-0 text-[#8B93A1]" />
              <span className="truncate">Settings</span>
            </div>
          </button>
        </div>}
      </nav>

      {/* 3. Bottom Area: Placeholders, Studio button, Setup Card */}
      <div className="shrink-0 space-y-2.5 border-t border-[#242A35] p-3 bg-[#0B0D12]">
        {canManage && <div className="space-y-1">
          <button
            onClick={() => handleItemClick("workflows")}
            className="flex w-full items-center justify-between rounded-lg px-2 py-1.5 text-[11px] text-[#8B93A1] hover:bg-[#141820] hover:text-[#F5F6F8] transition-colors duration-150 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
          >
            <span className="flex items-center gap-1.5">
              <Layers className="h-3 w-3 text-[#8B93A1]" />
              <span>Workflows</span>
            </span>
            <span className="text-[10px] text-[#8B93A1]">Coming soon</span>
          </button>

          <div
            title="Simple automation triggers"
            className="flex w-full items-center justify-between rounded-lg px-2 py-1.5 text-[11px] text-[#8B93A1] cursor-not-allowed opacity-50"
          >
            <span className="flex items-center gap-1.5">
              <Zap className="h-3 w-3 text-[#8B93A1]" />
              <span>Automations</span>
            </span>
            <span className="text-[10px] text-[#8B93A1]">Placeholder</span>
          </div>
        </div>}

        {/* Studio Button */}
        {canManage && <button
          onClick={() => {
            if (onOpenStudio) onOpenStudio();
            else handleItemClick("test");
          }}
          className="flex w-full items-center justify-center gap-1.5 rounded-lg border border-[#242A35] bg-[#141820] px-3 py-2 text-xs font-semibold text-[#F5F6F8] transition-colors duration-150 ease-out hover:bg-[#191E28] hover:border-[#343D4C] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
        >
          <Sparkles className="h-3.5 w-3.5 text-[#DCE6F2]" />
          <span>AI Agent Studio</span>
          <ArrowUpRight className="h-3 w-3 text-[#8B93A1]" />
        </button>}

        {/* Setup Card */}
        <div className="rounded-lg border border-[#242A35] bg-[#141820] p-3">
          <div className="flex items-center justify-between text-[11px]">
            <span className="font-semibold text-[#F5F6F8]">Agent Setup</span>
            <span className="font-mono text-[#8B93A1] text-[10px]">
              {onboardingProgress.completed}/{onboardingProgress.total}
            </span>
          </div>
          <p className="mt-1 text-[11px] leading-4 text-[#8B93A1]">
            Complete {onboardingProgress.completed} of {onboardingProgress.total} items to reach release readiness
          </p>

          <div className="mt-2.5">
            <Progress
              percent={Math.round((onboardingProgress.completed / onboardingProgress.total) * 100)}
              showInfo={false}
              size="small"
              strokeColor="#DCE6F2"
              railColor="#242A35"
            />
          </div>

          {canManage && <button
            onClick={() => {
              if (onContinueSetup) onContinueSetup();
              else handleItemClick("instructions");
            }}
            className="mt-2.5 flex w-full items-center justify-center rounded-lg border border-[#242A35] bg-[#191E28] py-1.5 text-[11px] font-medium text-[#F5F6F8] transition-colors duration-150 ease-out hover:bg-[#191E28]/80 hover:border-[#343D4C] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
          >
            Continue setup
          </button>}
        </div>
      </div>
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
