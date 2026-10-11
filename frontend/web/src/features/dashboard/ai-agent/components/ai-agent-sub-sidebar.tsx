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
  Bot,
  Zap,
  ArrowUpRight,
  X,
  Layers,
  Check,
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
        <div className="flex items-center justify-between text-xs font-medium text-slate-200">
          <span>{mode.label}</span>
          {mode.id === serviceMode && <Check className="h-3.5 w-3.5 text-indigo-400" />}
        </div>
        <div className="text-[11px] text-slate-400">{mode.desc}</div>
      </div>
    ),
    onClick: () => onChangeServiceMode(mode.id),
  }));

  const renderContent = () => (
    <div className="flex h-full flex-col overflow-hidden bg-[#0c0d11] text-slate-300 font-sans border-r border-white/5">
      {/* 1. Header: Brand + Service Selector */}
      <div className="shrink-0 border-b border-white/5 p-3">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2.5">

            <div>
              <div className="text-xs font-bold text-white tracking-tight">Fin AI Agent</div>
              <div className="text-[11px] text-slate-400">Workspace Assistant</div>
            </div>
          </div>

          {onCloseMobile && (
            <button
              onClick={onCloseMobile}
              className="flex h-6 w-6 items-center justify-center rounded-md text-slate-400 hover:bg-white/8 hover:text-white lg:hidden cursor-pointer"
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
              className="flex w-full items-center justify-between rounded-xl border border-white/8 bg-white/5 px-2.5 py-1.5 text-left text-xs text-slate-200 transition hover:bg-white/8 hover:text-white cursor-pointer"
            >
              <div className="min-w-0 flex-1 truncate pr-1">
                <div className="text-[10px] font-medium uppercase tracking-wider text-slate-400">Service Mode</div>
                <div className="truncate text-xs font-medium text-white">{selectedMode.label}</div>
              </div>
              <ChevronDown className="h-3.5 w-3.5 shrink-0 text-slate-400" />
            </button>
          </Dropdown>
        </div>
      </div>

      {/* 2. Navigation items */}
      <nav className="no-scrollbar flex-1 space-y-4 overflow-y-auto p-3 text-xs" aria-label="Fin AI Agent Navigation">
        {/* GET STARTED */}
        <div className="space-y-0.5">
          <div className="px-2 py-1 text-[10px] font-bold uppercase tracking-wider text-slate-400">
            Get Started
          </div>
          <button
            onClick={() => handleItemClick("overview")}
            className={`flex w-full items-center justify-between rounded-xl px-2.5 py-1.5 text-left text-xs font-medium transition-all duration-200 ease-out cursor-pointer min-w-0 active:scale-[0.98] ${activeTab === "overview"
              ? "bg-white/5 text-slate-300 font-semibold  shadow-sm shadow-indigo-500/10"
              : "text-slate-300 hover:bg-white/5 hover:text-white hover:translate-x-0.5"
              }`}
          >
            <div className="flex items-center gap-2 truncate min-w-0">
              <Compass className="h-3.5 w-3.5 shrink-0" />
              <span className="truncate">Overview & Readiness</span>
            </div>
          </button>
        </div>

        {/* TRAINING */}
        <div className="space-y-0.5">
          <div className="flex items-center justify-between px-2 py-1 text-slate-400 hover:text-slate-200 transition cursor-pointer select-none">
            <button
              type="button"
              onClick={() => setTrainingOpen((v) => !v)}
              className="flex items-center gap-1.5 text-[10px] font-bold uppercase tracking-wider focus:outline-none cursor-pointer truncate min-w-0"
            >
              <ChevronDown className={`h-3 w-3 shrink-0 transition-transform duration-200 ${trainingOpen ? "rotate-0 text-slate-400" : "-rotate-90 text-slate-500"}`} />
              <span className="truncate">Training</span>
            </button>
          </div>

          {trainingOpen && (
            <div className="space-y-0.5 pt-0.5">
              <button
                onClick={() => handleItemClick("knowledge")}
                className={`flex w-full items-center justify-between rounded-xl px-2.5 py-1.5 text-left text-xs font-medium transition-all duration-200 ease-out cursor-pointer min-w-0 active:scale-[0.98] ${activeTab === "knowledge"
                  ? "bg-white/5 text-slate-300 font-semibold  shadow-sm shadow-indigo-500/10"
                  : "text-slate-300 hover:bg-white/5 hover:text-white hover:translate-x-0.5"
                  }`}
              >
                <div className="flex items-center gap-2 truncate min-w-0">
                  <BookOpen className="h-3.5 w-3.5 shrink-0" />
                  <span className="truncate">Knowledge</span>
                </div>
              </button>

              <button
                onClick={() => handleItemClick("instructions")}
                className={`flex w-full items-center justify-between rounded-xl px-2.5 py-1.5 text-left text-xs font-medium transition-all duration-200 ease-out cursor-pointer min-w-0 active:scale-[0.98] ${activeTab === "instructions"
                  ? "bg-white/5 text-slate-300 font-semibold  shadow-sm shadow-indigo-500/10"
                  : "text-slate-300 hover:bg-white/5 hover:text-white hover:translate-x-0.5"
                  }`}
              >
                <div className="flex items-center gap-2 truncate min-w-0">
                  <MessageSquareText className="h-3.5 w-3.5 shrink-0" />
                  <span className="truncate">Instructions</span>
                </div>
              </button>

              <button
                onClick={() => handleItemClick("attributes")}
                className={`flex w-full items-center justify-between rounded-xl px-2.5 py-1.5 text-left text-xs font-medium transition-all duration-200 ease-out cursor-pointer min-w-0 active:scale-[0.98] ${activeTab === "attributes"
                  ? "bg-white/5 text-slate-300 font-semibold  shadow-sm shadow-indigo-500/10"
                  : "text-slate-300 hover:bg-white/5 hover:text-white hover:translate-x-0.5"
                  }`}
              >
                <div className="flex items-center gap-2 truncate min-w-0">
                  <Tags className="h-3.5 w-3.5 shrink-0" />
                  <span className="truncate">Attributes</span>
                </div>
              </button>

              <button
                onClick={() => handleItemClick("handoff")}
                className={`flex w-full items-center justify-between rounded-xl px-2.5 py-1.5 text-left text-xs font-medium transition-all duration-200 ease-out cursor-pointer min-w-0 active:scale-[0.98] ${activeTab === "handoff"
                  ? "bg-white/5 text-slate-300 font-semibold  shadow-sm shadow-indigo-500/10"
                  : "text-slate-300 hover:bg-white/5 hover:text-white hover:translate-x-0.5"
                  }`}
              >
                <div className="flex items-center gap-2 truncate min-w-0">
                  <ArrowRightLeft className="h-3.5 w-3.5 shrink-0" />
                  <span className="truncate">Handoff Rules</span>
                </div>
              </button>

              <button
                onClick={() => handleItemClick("workflows")}
                className={`flex w-full items-center justify-between rounded-xl px-2.5 py-1.5 text-left text-xs font-medium transition-all duration-200 ease-out cursor-pointer min-w-0 active:scale-[0.98] ${activeTab === "workflows"
                  ? "bg-white/5 text-slate-300 font-semibold  shadow-sm shadow-indigo-500/10"
                  : "text-slate-300 hover:bg-white/5 hover:text-white hover:translate-x-0.5"
                  }`}
              >
                <div className="flex items-center gap-2 truncate min-w-0">
                  <Workflow className="h-3.5 w-3.5 shrink-0" />
                  <span className="truncate">Workflows</span>
                </div>
                <span className="rounded-full px-1.5 py-0.5 text-[9px] font-bold bg-white/5 text-slate-400 border border-white/5">Beta</span>
              </button>
            </div>
          )}
        </div>

        {/* TESTING */}
        <div className="space-y-0.5">
          <div className="px-2 py-1 text-[10px] font-bold uppercase tracking-wider text-slate-400">
            Testing
          </div>
          <button
            onClick={() => handleItemClick("test")}
            className={`flex w-full items-center justify-between rounded-xl px-2.5 py-1.5 text-left text-xs font-medium transition-all duration-200 ease-out cursor-pointer min-w-0 active:scale-[0.98] ${activeTab === "test"
              ? "bg-white/5 text-slate-300 font-semibold  shadow-sm shadow-indigo-500/10"
              : "text-slate-300 hover:bg-white/5 hover:text-white hover:translate-x-0.5"
              }`}
          >
            <div className="flex items-center gap-2 truncate min-w-0">
              <FlaskConical className="h-3.5 w-3.5 shrink-0" />
              <span className="truncate">AI Test Lab</span>
            </div>
            <span className="rounded-full px-1.5 py-0.5 text-[9px] font-bold bg-white/5 text-slate-400 border border-white/5">Sandbox</span>
          </button>
        </div>

        {/* RELEASE */}
        <div className="space-y-0.5">
          <div className="px-2 py-1 text-[10px] font-bold uppercase tracking-wider text-slate-400">
            Deployment
          </div>
          <button
            onClick={() => handleItemClick("release")}
            className={`flex w-full items-center justify-between rounded-xl px-2.5 py-1.5 text-left text-xs font-medium transition-all duration-200 ease-out cursor-pointer min-w-0 active:scale-[0.98] ${activeTab === "release"
              ? "bg-white/5 text-slate-300 font-semibold  shadow-sm shadow-indigo-500/10"
              : "text-slate-300 hover:bg-white/5 hover:text-white hover:translate-x-0.5"
              }`}
          >
            <div className="flex items-center gap-2 truncate min-w-0">
              <Rocket className="h-3.5 w-3.5 shrink-0" />
              <span className="truncate">Release</span>
            </div>
            <span
              className={`h-2 w-2 rounded-full shrink-0 ${releaseMode === "LIVE" ? "bg-emerald-400" : releaseMode === "SHADOW" ? "bg-amber-400" : "bg-slate-500"
                }`}
            />
          </button>
        </div>

        {/* MONITORING */}
        <div className="space-y-0.5">
          <div className="px-2 py-1 text-[10px] font-bold uppercase tracking-wider text-slate-400">
            Monitoring
          </div>
          <button
            onClick={() => handleItemClick("quality")}
            className={`flex w-full items-center justify-between rounded-xl px-2.5 py-1.5 text-left text-xs font-medium transition-all duration-200 ease-out cursor-pointer min-w-0 active:scale-[0.98] ${activeTab === "quality"
              ? "bg-white/5 text-slate-300 font-semibold  shadow-sm shadow-indigo-500/10"
              : "text-slate-300 hover:bg-white/5 hover:text-white hover:translate-x-0.5"
              }`}
          >
            <div className="flex items-center gap-2 truncate min-w-0">
              <Activity className="h-3.5 w-3.5 shrink-0" />
              <span className="truncate">Quality & Health</span>
            </div>
          </button>
        </div>

        {/* SETTINGS */}
        <div className="space-y-0.5">
          <div className="px-2 py-1 text-[10px] font-bold uppercase tracking-wider text-slate-400">
            Configuration
          </div>
          <button
            onClick={() => handleItemClick("settings")}
            className={`flex w-full items-center justify-between rounded-xl px-2.5 py-1.5 text-left text-xs font-medium transition-all duration-200 ease-out cursor-pointer min-w-0 active:scale-[0.98] ${activeTab === "settings"
              ? "bg-white/5 text-slate-300 font-semibold  shadow-sm shadow-indigo-500/10"
              : "text-slate-300 hover:bg-white/5 hover:text-white hover:translate-x-0.5"
              }`}
          >
            <div className="flex items-center gap-2 truncate min-w-0">
              <Settings2 className="h-3.5 w-3.5 shrink-0" />
              <span className="truncate">Settings</span>
            </div>
          </button>
        </div>
      </nav>

      {/* 3. Bottom Area: Placeholders, Studio button, Setup Card */}
      <div className="shrink-0 space-y-2.5 border-t border-white/5 p-3 bg-[#090a0d]">
        <div className="space-y-1">
          <button
            onClick={() => handleItemClick("workflows")}
            className="flex w-full items-center justify-between rounded-lg px-2 py-1 text-[11px] text-slate-400 hover:bg-white/5 hover:text-white transition cursor-pointer"
          >
            <span className="flex items-center gap-1.5">
              <Layers className="h-3 w-3 text-slate-500" />
              <span>Workflows</span>
            </span>
            <span className="text-[10px] text-slate-500">Coming soon</span>
          </button>

          <div
            title="Simple automation triggers"
            className="flex w-full items-center justify-between rounded-lg px-2 py-1 text-[11px] text-slate-500 cursor-not-allowed opacity-80"
          >
            <span className="flex items-center gap-1.5">
              <Zap className="h-3 w-3 text-slate-500" />
              <span>Automations</span>
            </span>
            <span className="text-[10px] text-slate-500">Placeholder</span>
          </div>
        </div>

        {/* Studio Button */}
        <button
          onClick={() => {
            if (onOpenStudio) onOpenStudio();
            else handleItemClick("test");
          }}
          className="flex w-full items-center justify-center gap-1.5 rounded-xl border border-indigo-400/20 bg-indigo-600/15 px-3 py-2 text-xs font-semibold text-indigo-200 transition hover:bg-indigo-600/25 hover:border-indigo-400/30 cursor-pointer active:scale-[0.99]"
        >
          <Sparkles className="h-3.5 w-3.5 text-indigo-300" />
          <span>AI Agent Studio</span>
          <ArrowUpRight className="h-3 w-3 text-indigo-300 opacity-80" />
        </button>

        {/* Setup Card */}
        <div className="rounded-2xl border border-white/8 bg-[#11141a] p-3">
          <div className="flex items-center justify-between text-[11px]">
            <span className="font-semibold text-slate-200">Agent Setup</span>
            <span className="font-mono text-slate-400 text-[10px]">
              {onboardingProgress.completed}/{onboardingProgress.total}
            </span>
          </div>
          <p className="mt-1 text-[10px] leading-3.5 text-slate-400">
            Complete {onboardingProgress.completed} of {onboardingProgress.total} items to reach release readiness
          </p>

          <div className="mt-2">
            <Progress
              percent={Math.round((onboardingProgress.completed / onboardingProgress.total) * 100)}
              showInfo={false}
              size="small"
              strokeColor="#818cf8"
              trailColor="rgba(255, 255, 255, 0.08)"
            />
          </div>

          <button
            onClick={() => {
              if (onContinueSetup) onContinueSetup();
              else handleItemClick("instructions");
            }}
            className="mt-2.5 flex w-full items-center justify-center rounded-lg bg-white/5 py-1.5 text-[11px] font-medium text-slate-200 transition hover:bg-white/10 hover:text-white cursor-pointer"
          >
            Continue setup
          </button>
        </div>
      </div>
    </div>
  );

  return (
    <>
      <aside className="hidden h-full w-[240px] shrink-0 xl:w-[250px] lg:block">
        {renderContent()}
      </aside>

      {isMobileOpen && (
        <div className="fixed inset-0 z-50 flex lg:hidden">
          <div
            className="fixed inset-0 bg-black/60 backdrop-blur-xs transition-opacity"
            onClick={onCloseMobile}
            aria-hidden="true"
          />
          <div className="relative z-50 flex h-full w-[250px] max-w-[85vw] flex-col shadow-2xl animate-in slide-in-from-left duration-200">
            {renderContent()}
          </div>
        </div>
      )}
    </>
  );
}
