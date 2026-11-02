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
  X,
  Shield,
} from "lucide-react";
import type { AgentTab, ReleaseMode } from "../types";

interface SubSidebarProps {
  activeTab: AgentTab;
  onSelectTab: (tab: AgentTab) => void;
  releaseMode: ReleaseMode;
  isMobileOpen?: boolean;
  onCloseMobile?: () => void;
  canManage?: boolean;
  canRelease?: boolean;
  canViewQuality?: boolean;
}

export function AIAgentSubSidebar({
  activeTab,
  onSelectTab,
  releaseMode,
  isMobileOpen = false,
  onCloseMobile,
  canManage = false,
  canRelease = false,
  canViewQuality = false,
}: SubSidebarProps) {
  const [trainingOpen, setTrainingOpen] = useState(true);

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

  const renderContent = () => (
    <div className="flex h-full flex-col overflow-hidden bg-[#0B0D12] text-[#B5BBC5] font-sans border-r border-[#242A35]">
      {/* 1. Header: Brand */}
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
