"use client";

import { Menu, Rocket, FlaskConical, ChevronRight } from "lucide-react";
import type { AgentTab, ReleaseMode } from "../types";

interface TopBarProps {
  activeTab: AgentTab;
  onOpenMobileMenu: () => void;
  releaseMode: ReleaseMode;
  onOpenTestLab: () => void;
  onOpenReleaseModal: () => void;
  canManage: boolean;
  canRelease: boolean;
}

const TAB_BREADCRUMBS: Record<AgentTab, { group: string; label: string }> = {
  overview: { group: "Get Started", label: "Overview & Readiness" },
  knowledge: { group: "Training", label: "Knowledge" },
  instructions: { group: "Training", label: "Instructions" },
  policies: { group: "Training", label: "Policies" },
  attributes: { group: "Training", label: "Attributes" },
  handoff: { group: "Training", label: "Handoff Rules" },
  workflows: { group: "Training", label: "Workflows" },
  test: { group: "Testing", label: "AI Test Lab" },
  release: { group: "Deployment", label: "Release" },
  quality: { group: "Monitoring", label: "Quality & Health" },
  settings: { group: "Configuration", label: "Settings" },
};

export function AIAgentTopBar({
  activeTab,
  onOpenMobileMenu,
  releaseMode,
  onOpenTestLab,
  onOpenReleaseModal,
  canManage,
  canRelease,
}: TopBarProps) {
  const breadcrumb = TAB_BREADCRUMBS[activeTab] || { group: "Fin AI Agent", label: "Overview" };

  return (
    <header className="flex h-13 shrink-0 items-center justify-between border-b border-[#242A35] bg-[#0B0D12] px-5 sm:px-6 font-sans">
      {/* Left: Mobile Drawer Trigger + Breadcrumb */}
      <div className="flex items-center gap-2.5 min-w-0">
        <button
          onClick={onOpenMobileMenu}
          className="flex h-8 w-8 items-center justify-center rounded-lg border border-[#242A35] bg-[#141820] text-[#B5BBC5] hover:text-[#F5F6F8] hover:bg-[#191E28] hover:border-[#343D4C] lg:hidden cursor-pointer transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
          aria-label="Toggle navigation"
        >
          <Menu className="h-4 w-4" />
        </button>

        <div className="flex items-center gap-2 text-xs">
          <span className="font-semibold text-[#F5F6F8]">Fin AI Agent</span>
          <ChevronRight className="h-3 w-3 text-[#8B93A1] shrink-0" />
          <span className="text-[#8B93A1] hidden sm:inline">{breadcrumb.group}</span>
          <ChevronRight className="h-3 w-3 text-[#8B93A1] shrink-0 hidden sm:inline" />
          <span className="truncate text-[#F5F6F8] font-medium">{breadcrumb.label}</span>
        </div>
      </div>

      {/* Right: Status Tag + Action Buttons */}
      <div className="flex items-center gap-2.5 shrink-0">
        <div className="hidden sm:flex items-center gap-2 rounded-full border border-[#242A35] bg-[#141820] px-2.5 py-1 text-xs text-[#B5BBC5]">
          <span
            className={`h-2 w-2 rounded-full ${
              releaseMode === "LIVE"
                ? "bg-emerald-400"
                : releaseMode === "SHADOW"
                ? "bg-amber-400"
                : "bg-[#8B93A1]"
            }`}
          />
          <span className="font-medium text-[11px]">
            {releaseMode === "LIVE" ? "Live" : releaseMode === "SHADOW" ? "Shadow" : "Disabled"}
          </span>
        </div>

        {canManage && activeTab !== "test" && (
          <button
            onClick={onOpenTestLab}
            className="flex items-center gap-1.5 rounded-lg border border-[#242A35] bg-[#141820] px-3 py-1.5 text-xs font-medium text-[#F5F6F8] transition-colors duration-150 ease-out hover:bg-[#191E28] hover:border-[#343D4C] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
            title="Open AI Test Lab"
          >
            <FlaskConical className="h-3.5 w-3.5 text-[#B5BBC5]" />
            <span className="hidden sm:inline">Test Lab</span>
          </button>
        )}

        {canRelease && activeTab !== "release" && (
          <button
            onClick={onOpenReleaseModal}
            className="flex items-center gap-1.5 rounded-lg bg-[#DCE6F2] px-3.5 py-1.5 text-xs font-semibold text-[#0B0D12] transition-colors duration-150 ease-out hover:bg-[#EBF1F7] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] focus-visible:ring-offset-2 focus-visible:ring-offset-[#0B0D12]"
            title="Manage release mode"
          >
            <Rocket className="h-3.5 w-3.5" />
            <span>Release</span>
          </button>
        )}
      </div>
    </header>
  );
}
