"use client";

import { Menu, Globe, MessageSquare, ChevronRight } from "lucide-react";
import type { AgentTab, ReleaseMode } from "../types";

interface TopBarProps {
  activeTab: AgentTab;
  onOpenMobileMenu: () => void;
  releaseMode: ReleaseMode;
  liveChannelCount?: number;
  onOpenTestLab: () => void;
  onOpenReleaseModal: () => void;
  canManage: boolean;
  canRelease: boolean;
}

const TAB_BREADCRUMBS: Record<AgentTab, { group: string; label: string }> = {
  overview: { group: "Get Started", label: "Overview" },
  knowledge: { group: "Train Fin", label: "Knowledge" },
  instructions: { group: "Train Fin", label: "Tone & Instructions" },
  policies: { group: "Train Fin", label: "Policies" },
  handoff: { group: "Train Fin", label: "Team Handoff" },
  test: { group: "Preview", label: "Test Replies" },
  release: { group: "Channels", label: "Go Live" },
  quality: { group: "Insights", label: "Reply Quality" },
  settings: { group: "Preferences", label: "Settings" },
};

export function AIAgentTopBar({
  activeTab,
  onOpenMobileMenu,
  releaseMode,
  liveChannelCount = 0,
  onOpenTestLab,
  onOpenReleaseModal,
  canManage,
  canRelease,
}: TopBarProps) {
  const hasLiveChannels = releaseMode === "LIVE" || liveChannelCount > 0;
  const breadcrumb = TAB_BREADCRUMBS[activeTab] || {
    group: "Fin AI Agent",
    label: "Overview",
  };

  return (
    <header className="flex h-13 shrink-0 items-center justify-between border-b border-white/[0.07] bg-[#0B0D12] px-5 sm:px-6 font-sans">
      {/* Left: Mobile Drawer Trigger + Breadcrumb */}
      <div className="flex items-center gap-2.5 min-w-0">
        <button
          onClick={onOpenMobileMenu}
          className="flex h-8 w-8 items-center justify-center rounded-lg border border-white/[0.08] bg-[#12151C] text-[#B5BBC5] hover:text-[#F5F6F8] hover:bg-[#191E28] lg:hidden cursor-pointer transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
          aria-label="Toggle navigation"
        >
          <Menu className="h-4 w-4" />
        </button>

        <div className="flex items-center gap-2 text-xs">
          <span className="font-semibold text-[#F5F6F8]">Fin AI Agent</span>
          <ChevronRight className="h-3 w-3 text-[#8B93A1] shrink-0" />
          <span className="text-[#8B93A1] hidden sm:inline">
            {breadcrumb.group}
          </span>
          <ChevronRight className="h-3 w-3 text-[#8B93A1] shrink-0 hidden sm:inline" />
          <span className="truncate text-[#F5F6F8] font-medium">
            {breadcrumb.label}
          </span>
        </div>
      </div>

      {/* Right: Status Tag + Action Buttons */}
      <div className="flex items-center gap-2.5 shrink-0">
        <div className="hidden sm:flex items-center gap-2 rounded-full border border-white/[0.08] bg-[#12151C] px-2.5 py-1 text-xs text-[#B5BBC5]">
          <span
            className={`h-1.5 w-1.5 rounded-full ${
              hasLiveChannels
                ? "bg-emerald-400"
                : releaseMode === "SHADOW"
                  ? "bg-amber-400"
                  : "bg-[#8B93A1]"
            }`}
          />
          <span className="font-medium text-[11px]">
            {releaseMode === "LIVE"
              ? "Live"
              : liveChannelCount > 0
                ? `Live (${liveChannelCount} ch)`
                : releaseMode === "SHADOW"
                  ? "Internal preview"
                  : "Paused"}
          </span>
        </div>

        {canManage && activeTab !== "test" && (
          <button
            onClick={onOpenTestLab}
            className="flex items-center gap-1.5 rounded-lg border border-white/[0.08] bg-[#12151C] px-3 py-1.5 text-xs font-medium text-[#D1D7E0] transition-colors duration-150 ease-out hover:bg-[#191E28] hover:text-[#F5F6F8] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
            title="Preview how Fin replies"
          >
            <MessageSquare className="h-3.5 w-3.5 text-[#8B93A1]" />
            <span className="hidden sm:inline">Test replies</span>
          </button>
        )}

        {canRelease && activeTab !== "release" && (
          <button
            onClick={onOpenReleaseModal}
            className="flex items-center gap-1.5 rounded-lg bg-[#F5F6F8] px-3.5 py-1.5 text-xs font-medium text-[#0B0D12] transition-colors duration-150 ease-out hover:bg-white cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] focus-visible:ring-offset-2 focus-visible:ring-offset-[#0B0D12]"
            title={
              hasLiveChannels
                ? "View and manage live channels"
                : "Turn on Fin for customers"
            }
          >
            <Globe className="h-3.5 w-3.5" />
            <span>{hasLiveChannels ? "Manage live" : "Go live"}</span>
          </button>
        )}
      </div>
    </header>
  );
}
