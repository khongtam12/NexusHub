"use client";

import React from "react";
import { Tag } from "antd";
import type { ReleaseMode } from "../../types";

interface DeploymentHeroCockpitProps {
  releaseMode: ReleaseMode;
  globalEnabled: boolean;
  channelCount: number;
  customOverrideCount: number;
  benchmarkPassed: number;
  benchmarkTotal: number;
  benchmarkPending: number;
}

export function DeploymentHeroCockpit({
  releaseMode,
  globalEnabled,
  channelCount,
  customOverrideCount,
  benchmarkPassed,
  benchmarkTotal,
  benchmarkPending,
}: DeploymentHeroCockpitProps) {
  return (
    <section className="rounded-lg border border-[#242A35] bg-[#141820] p-6">
      <div className="flex flex-col gap-6 lg:flex-row lg:items-center lg:justify-between">
        <div className="space-y-2.5 max-w-2xl">
          <div className="flex items-center gap-2">
            <span className="text-xs font-semibold text-[#8B93A1]">Current deployment</span>
            <span className="h-1 w-1 rounded-full bg-[#8B93A1]" />
            <span className="text-xs text-[#2CC9A1] font-medium flex items-center gap-1.5">
              <span className="h-2 w-2 rounded-full bg-[#2CC9A1] animate-pulse" />
              {globalEnabled ? "Operational" : "Service Halted"}
            </span>
          </div>

          <div className="flex items-center gap-3">
            {releaseMode === "LIVE" ? (
              <Tag color="#2CC9A1" className="text-base px-3.5 py-1 font-semibold m-0! rounded-lg! border-none text-[#0B0D12]">
                Live Production
              </Tag>
            ) : releaseMode === "SHADOW" ? (
              <span className="text-base px-3.5 py-1 font-semibold m-0! rounded-lg! border border-[#343D4C] bg-[#191E28] text-[#DCE6F2]">
                Shadow Mode
              </span>
            ) : (
              <Tag color="#EF4444" className="text-base px-3.5 py-1 font-semibold m-0! rounded-lg! border-none text-white">
                Disabled (Standby)
              </Tag>
            )}
          </div>

          <p className="text-sm text-[#B5BBC5] leading-relaxed">
            {releaseMode === "LIVE" &&
              "Agent actively converses in realtime across enabled channels with model-grounded responses."}
            {releaseMode === "SHADOW" &&
              "AI evaluates incoming conversations silently in the background. No AI responses are sent to customers."}
            {releaseMode === "OFF" &&
              "AI processing is inactive. All incoming messages bypass AI and queue directly to team inboxes."}
          </p>
        </div>

        {/* Quick Metrics Bar */}
        <div className="grid grid-cols-3 gap-6 pt-5 border-t border-[#242A35] lg:border-t-0 lg:pt-0 lg:border-l lg:pl-8 shrink-0">
          <div>
            <div className="text-xs text-[#8B93A1]">Endpoints</div>
            <div className="mt-1 text-2xl font-bold text-[#F5F6F8]">{channelCount}</div>
            <div className="text-xs text-[#8B93A1]">connected</div>
          </div>
          <div>
            <div className="text-xs text-[#8B93A1]">Overrides</div>
            <div className="mt-1 text-2xl font-bold text-[#DCE6F2]">{customOverrideCount}</div>
            <div className="text-xs text-[#8B93A1]">custom routing</div>
          </div>
          <div>
            <div className="text-xs text-[#8B93A1]">Golden Suite</div>
            <div className="mt-1 text-2xl font-bold text-[#F59E0B]">
              {benchmarkPassed}/{benchmarkTotal}
            </div>
            <div className="text-xs text-[#F59E0B] font-medium">
              {benchmarkPending} not passing
            </div>
          </div>
        </div>
      </div>
    </section>
  );
}
