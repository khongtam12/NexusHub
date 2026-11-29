"use client";

import {
  ArrowRight,
  ArrowRightLeft,
  BookOpen,
  CheckCircle2,
  ChevronRight,
  Circle,
  MessageSquare,
} from "lucide-react";
import type { AgentTab, ReadinessItem, ReleaseMode } from "../../types";

interface OverviewViewProps {
  onSelectTab: (tab: AgentTab) => void;
  releaseMode: ReleaseMode;
  liveChannelCount?: number;
  readiness: number;
  readinessItems: ReadinessItem[];
  channelsLoading?: boolean;
  openGapCount?: number | null;
  canManage?: boolean;
  canRelease?: boolean;
  canOpenTab: (tab: AgentTab) => boolean;
}

export function OverviewView({
  onSelectTab,
  releaseMode,
  liveChannelCount = 0,
  readiness,
  readinessItems,
  channelsLoading = false,
  openGapCount = null,
  canManage = false,
  canRelease = false,
  canOpenTab,
}: OverviewViewProps) {
  const readyCount = readinessItems.filter((i) => i.state === "ready").length;
  const clampedReadiness = Math.min(100, Math.max(0, readiness));
  const hasLiveChannels = releaseMode === "LIVE" || liveChannelCount > 0;

  const headline =
    releaseMode === "LIVE"
      ? "Fin is helping customers across your channels"
      : liveChannelCount > 0
      ? `Fin is live on ${liveChannelCount} customer channel${liveChannelCount === 1 ? "" : "s"}`
      : releaseMode === "SHADOW"
      ? "Fin is ready for internal team preview"
      : "Get Fin ready for your support team";

  return (
    <div className="space-y-6 p-6 sm:p-8 max-w-7xl font-sans text-[#B5BBC5]">
      {/* Page Heading */}
      <div className="flex flex-col gap-4 border-b border-white/[0.07] pb-6 lg:flex-row lg:items-end lg:justify-between">
        <div>
          <div className="text-xs text-[#8B93A1]">Fin AI Assistant</div>
          <h1 className="mt-1 text-xl font-semibold tracking-tight text-[#F5F6F8] sm:text-2xl">
            {headline}
          </h1>
          <p className="mt-1.5 max-w-2xl text-xs sm:text-sm leading-relaxed text-[#8B93A1]">
            Keep your help articles accurate, customize Fin&apos;s tone, try sample conversations, and choose where Fin replies.
          </p>
        </div>

        {canManage && (
          <button
            type="button"
            onClick={() => onSelectTab("test")}
            className="inline-flex h-9 shrink-0 items-center justify-center gap-2 rounded-lg bg-[#F5F6F8] px-4 text-xs font-medium text-[#0B0D12] transition-colors duration-150 ease-out hover:bg-white cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] focus-visible:ring-offset-2 focus-visible:ring-offset-[#0B0D12]"
          >
            <span>Try a test chat</span>
            <ArrowRight className="h-3.5 w-3.5" />
          </button>
        )}
      </div>

      {/* Main Grid: Setup Checklist + Status & Next Steps */}
      <div className="grid gap-5 xl:grid-cols-[1.2fr_0.8fr]">
        {/* Setup Checklist Card */}
        <section className="rounded-xl border border-white/[0.07] bg-[#12151C] p-5 sm:p-6">
          <div className="flex items-start justify-between gap-4">
            <div>
              <h2 className="text-sm font-medium text-[#F5F6F8]">Setup checklist</h2>
              <p className="mt-1 text-xs text-[#8B93A1]">
                {channelsLoading
                  ? "Checking your current setup..."
                  : `${readyCount} of ${readinessItems.length} setup steps completed`}
              </p>
            </div>
            {!channelsLoading && readinessItems.length > 0 && (
              <span className="rounded-full border border-white/[0.08] bg-[#161922] px-2.5 py-1 text-[11px] font-medium text-[#D1D7E0] shrink-0">
                {clampedReadiness}% complete
              </span>
            )}
          </div>

          <div className="mt-4 h-1.5 w-full overflow-hidden rounded-full bg-white/[0.06]">
            <div
              className="h-full rounded-full bg-[#DCE6F2] transition-all duration-300"
              style={{ width: `${channelsLoading ? 0 : clampedReadiness}%` }}
            />
          </div>

          {channelsLoading ? (
            <div className="mt-5 space-y-2" aria-busy="true">
              {[1, 2, 3, 4].map((slot) => (
                <div
                  key={slot}
                  className="h-14 w-full animate-pulse rounded-lg bg-[#161922]/70"
                />
              ))}
            </div>
          ) : (
            <div className="mt-5 space-y-2">
              {readinessItems.map((item) => (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => item.targetTab && onSelectTab(item.targetTab)}
                  className="group flex w-full items-center gap-3.5 rounded-lg border border-white/[0.06] bg-[#161922]/70 px-3.5 py-3 text-left transition-colors duration-150 ease-out hover:border-white/[0.12] hover:bg-[#161922] cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2]"
                >
                  {item.state === "ready" ? (
                    <CheckCircle2 className="h-4 w-4 shrink-0 text-emerald-400" />
                  ) : (
                    <Circle className="h-4 w-4 shrink-0 text-[#8B93A1]" />
                  )}

                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-2">
                      <span className="text-xs sm:text-[13px] font-medium text-[#F5F6F8]">
                        {item.label}
                      </span>
                      {item.optional && item.state !== "ready" && (
                        <span className="rounded bg-white/[0.06] px-1.5 py-0.5 text-[10px] font-medium text-[#8B93A1]">
                          Optional
                        </span>
                      )}
                    </div>
                    <div className="mt-0.5 truncate text-xs text-[#8B93A1]">
                      {item.detail}
                    </div>
                  </div>

                  {item.state === "ready" ? (
                    <span className="inline-flex items-center gap-1 text-[11px] font-medium text-[#8B93A1] transition-colors group-hover:text-[#F5F6F8] shrink-0">
                      Manage
                      <ChevronRight className="h-3.5 w-3.5" />
                    </span>
                  ) : (
                    <span className="inline-flex items-center rounded-md border border-white/[0.08] bg-[#12151C] px-2.5 py-1 text-[11px] font-medium text-[#E2E8F0] transition-colors group-hover:border-white/[0.16] shrink-0">
                      Review
                    </span>
                  )}
                </button>
              ))}
            </div>
          )}
        </section>

        {/* Right Column: Customer Reply Status + Helpful Next Steps */}
        <div className="flex flex-col gap-5">
          {/* Customer Reply Status Card */}
          <section className="rounded-xl border border-white/[0.07] bg-[#12151C] p-5">
            <div className="flex items-start justify-between gap-3">
              <div>
                <h2 className="text-sm font-medium text-[#F5F6F8]">Customer reply status</h2>
                <p className="mt-1.5 text-xs leading-relaxed text-[#8B93A1]">
                  {releaseMode === "LIVE"
                    ? "Fin is automatically answering customer inquiries on your enabled support channels."
                    : liveChannelCount > 0
                    ? `Fin is answering customers live on ${liveChannelCount} channel${liveChannelCount === 1 ? "" : "s"}, while other channels stay in internal preview.`
                    : releaseMode === "SHADOW"
                    ? "Fin drafts replies internally for your team to review before turning on customer channels."
                    : "Fin is paused. Customer conversations go directly to your support team."}
                </p>
              </div>
              <span
                className={`inline-flex items-center gap-1.5 rounded-full border px-2.5 py-1 text-[11px] font-medium shrink-0 ${
                  hasLiveChannels
                    ? "border-emerald-500/20 bg-emerald-500/10 text-emerald-300"
                    : releaseMode === "SHADOW"
                    ? "border-amber-500/20 bg-amber-500/10 text-amber-200"
                    : "border-white/[0.08] bg-[#161922] text-[#9BA3B2]"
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
                {releaseMode === "LIVE"
                  ? "Live for customers"
                  : liveChannelCount > 0
                  ? `Live (${liveChannelCount} ch)`
                  : releaseMode === "SHADOW"
                  ? "Internal preview"
                  : "Paused"}
              </span>
            </div>

            {canRelease && (
              <button
                type="button"
                onClick={() => onSelectTab("release")}
                className="mt-4 inline-flex items-center gap-1.5 text-xs font-medium text-[#E2E8F0] hover:text-white transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
              >
                <span>Manage channels &amp; status</span>
                <ArrowRight className="h-3.5 w-3.5" />
              </button>
            )}
          </section>

          {/* Helpful Next Steps Card */}
          <section className="rounded-xl border border-white/[0.07] bg-[#12151C] p-5">
            <h2 className="text-sm font-medium text-[#F5F6F8]">Helpful next steps</h2>
            <p className="mt-1 text-xs text-[#8B93A1]">
              Quick ways to keep Fin&apos;s replies accurate and on-brand
            </p>

            <div className="mt-3.5 space-y-2">
              <button
                type="button"
                onClick={() => onSelectTab("knowledge")}
                disabled={!canOpenTab("knowledge")}
                className="flex w-full items-center gap-2.5 rounded-lg border border-white/[0.06] bg-[#161922]/70 px-3 py-2.5 text-left text-xs text-[#D1D7E0] transition-colors duration-150 ease-out hover:border-white/[0.12] hover:bg-[#161922] hover:text-[#F5F6F8] cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
              >
                <BookOpen className="h-3.5 w-3.5 shrink-0 text-[#8B93A1]" />
                <span className="flex-1">
                  {openGapCount !== null && openGapCount > 0
                    ? `Review ${openGapCount} unanswered customer topic${openGapCount === 1 ? "" : "s"} in Knowledge`
                    : "Keep your Help Center articles and FAQs up to date"}
                </span>
                <ChevronRight className="h-3.5 w-3.5 shrink-0 text-[#6F7785]" />
              </button>

              <button
                type="button"
                onClick={() => onSelectTab("test")}
                disabled={!canOpenTab("test")}
                className="flex w-full items-center gap-2.5 rounded-lg border border-white/[0.06] bg-[#161922]/70 px-3 py-2.5 text-left text-xs text-[#D1D7E0] transition-colors duration-150 ease-out hover:border-white/[0.12] hover:bg-[#161922] hover:text-[#F5F6F8] cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
              >
                <MessageSquare className="h-3.5 w-3.5 shrink-0 text-[#8B93A1]" />
                <span className="flex-1">Preview replies to common customer questions</span>
                <ChevronRight className="h-3.5 w-3.5 shrink-0 text-[#6F7785]" />
              </button>

              <button
                type="button"
                onClick={() => onSelectTab("handoff")}
                disabled={!canOpenTab("handoff")}
                className="flex w-full items-center gap-2.5 rounded-lg border border-white/[0.06] bg-[#161922]/70 px-3 py-2.5 text-left text-xs text-[#D1D7E0] transition-colors duration-150 ease-out hover:border-white/[0.12] hover:bg-[#161922] hover:text-[#F5F6F8] cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
              >
                <ArrowRightLeft className="h-3.5 w-3.5 shrink-0 text-[#8B93A1]" />
                <span className="flex-1">Set rules for handing conversations over to teammates</span>
                <ChevronRight className="h-3.5 w-3.5 shrink-0 text-[#6F7785]" />
              </button>
            </div>
          </section>
        </div>
      </div>

      {/* 3-step Support Team Workflow */}
      <section className="overflow-hidden rounded-xl border border-white/[0.07] bg-[#12151C]">
        <div className="border-b border-white/[0.06] px-5 py-4">
          <h2 className="text-sm font-medium text-[#F5F6F8]">How your team gets the best out of Fin</h2>
          <p className="mt-0.5 text-xs text-[#8B93A1]">
            A simple three-step rhythm to keep support quality high
          </p>
        </div>

        <div className="grid divide-y divide-white/[0.06] md:grid-cols-3 md:divide-x md:divide-y-0">
          <button
            type="button"
            onClick={() => onSelectTab("knowledge")}
            disabled={!canOpenTab("knowledge")}
            className="p-5 text-left hover:bg-[#161922] transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
          >
            <div className="text-[11px] font-medium text-[#8B93A1]">Step 1</div>
            <div className="mt-1.5 text-sm font-medium text-[#F5F6F8]">Add your help content</div>
            <div className="mt-1 text-xs leading-relaxed text-[#8B93A1]">
              Connect Help Center articles, policies, and FAQs so Fin gives accurate customer answers.
            </div>
          </button>

          <button
            type="button"
            onClick={() => onSelectTab("test")}
            disabled={!canOpenTab("test")}
            className="p-5 text-left hover:bg-[#161922] transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
          >
            <div className="text-[11px] font-medium text-[#8B93A1]">Step 2</div>
            <div className="mt-1.5 text-sm font-medium text-[#F5F6F8]">Preview sample chats</div>
            <div className="mt-1 text-xs leading-relaxed text-[#8B93A1]">
              Ask everyday customer questions, check Fin&apos;s tone, and verify handoff rules.
            </div>
          </button>

          <button
            type="button"
            onClick={() => onSelectTab("release")}
            disabled={!canOpenTab("release")}
            className="p-5 text-left hover:bg-[#161922] transition-colors duration-150 ease-out cursor-pointer focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-[#DCE6F2]"
          >
            <div className="text-[11px] font-medium text-[#8B93A1]">Step 3</div>
            <div className="mt-1.5 text-sm font-medium text-[#F5F6F8]">Turn on for channels</div>
            <div className="mt-1 text-xs leading-relaxed text-[#8B93A1]">
              Start with internal preview or let Fin reply across Web Chat, Email, and social channels.
            </div>
          </button>
        </div>
      </section>
    </div>
  );
}
