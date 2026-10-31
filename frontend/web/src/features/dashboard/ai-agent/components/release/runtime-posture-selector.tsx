"use client";

import React from "react";
import { Tag } from "antd";
import {
  StopOutlined,
  PlayCircleOutlined,
  RocketOutlined,
} from "@ant-design/icons";
import type { ReleaseMode } from "../../types";

interface RuntimePostureSelectorProps {
  releaseMode: ReleaseMode;
  disabled: boolean;
  onSelectMode: (mode: ReleaseMode) => void;
}

export function RuntimePostureSelector({
  releaseMode,
  disabled,
  onSelectMode,
}: RuntimePostureSelectorProps) {
  return (
    <section className="space-y-3">
      <div>
        <h2 className="text-lg font-semibold text-[#F5F6F8]">Runtime posture</h2>
        <p className="text-xs text-[#B5BBC5]">
          Select the baseline operating mode applied across workspace customer interactions.
        </p>
      </div>

      <div className="grid gap-4 lg:grid-cols-3">
        {/* OFF BAY */}
        {(() => {
          const isSelected = releaseMode === "OFF";
          return (
            <div
              role="button"
              tabIndex={0}
              onClick={() => onSelectMode("OFF")}
              onKeyDown={(e) => e.key === "Enter" && onSelectMode("OFF")}
              className={`relative flex flex-col justify-between rounded-lg border p-5 text-left transition-colors duration-150 ease-out select-none focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] focus-visible:ring-offset-2 focus-visible:ring-offset-[#0B0D12] ${
                isSelected
                  ? "border-red-500/50 bg-[#191E28] ring-1 ring-red-500/40 text-[#F5F6F8]"
                  : "border-[#242A35] bg-[#141820] text-[#B5BBC5] hover:border-[#343D4C] hover:bg-[#191E28]"
              } ${disabled ? "opacity-50 cursor-not-allowed pointer-events-none" : "cursor-pointer"}`}
            >
              <div>
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-3">
                    <div
                      className={`flex h-9 w-9 items-center justify-center rounded-lg border text-base ${
                        isSelected
                          ? "border-red-500/30 bg-red-500/10 text-red-300"
                          : "border-[#242A35] bg-[#0B0D12] text-[#8B93A1]"
                      }`}
                    >
                      <StopOutlined />
                    </div>
                    <div>
                      <div className="text-sm font-semibold text-[#F5F6F8]">Disabled (Off)</div>
                      <div className="text-xs text-[#8B93A1]">Safe standby</div>
                    </div>
                  </div>
                  {isSelected && (
                    <Tag color="#EF4444" className="m-0! text-xs font-semibold px-2 py-0.5 rounded">
                      Active
                    </Tag>
                  )}
                </div>
                <p className="mt-3.5 text-xs leading-relaxed text-[#B5BBC5]">
                  Agent is inactive. Inbound messages bypass AI and route directly to human support inboxes.
                </p>
              </div>
              <div className="mt-5 pt-3 border-t border-[#242A35] text-xs font-medium text-[#8B93A1]">
                {isSelected ? "Currently active posture" : "Click to select"}
              </div>
            </div>
          );
        })()}

        {/* SHADOW BAY */}
        {(() => {
          const isSelected = releaseMode === "SHADOW";
          return (
            <div
              role="button"
              tabIndex={0}
              onClick={() => onSelectMode("SHADOW")}
              onKeyDown={(e) => e.key === "Enter" && onSelectMode("SHADOW")}
              className={`relative flex flex-col justify-between rounded-lg border p-5 text-left transition-colors duration-150 ease-out select-none focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] focus-visible:ring-offset-2 focus-visible:ring-offset-[#0B0D12] ${
                isSelected
                  ? "border-[#DCE6F2]/40 bg-[#191E28] ring-1 ring-[#DCE6F2]/30 text-[#F5F6F8]"
                  : "border-[#242A35] bg-[#141820] text-[#B5BBC5] hover:border-[#343D4C] hover:bg-[#191E28]"
              } ${disabled ? "opacity-50 cursor-not-allowed pointer-events-none" : "cursor-pointer"}`}
            >
              <div>
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-3">
                    <div
                      className={`flex h-9 w-9 items-center justify-center rounded-lg border text-base ${
                        isSelected
                          ? "border-[#DCE6F2]/30 bg-[#DCE6F2]/10 text-[#DCE6F2]"
                          : "border-[#242A35] bg-[#0B0D12] text-[#8B93A1]"
                      }`}
                    >
                      <RocketOutlined />
                    </div>
                    <div>
                      <div className="text-sm font-semibold text-[#F5F6F8]">Shadow Mode</div>
                      <div className="text-xs text-[#8B93A1]">Internal evaluation</div>
                    </div>
                  </div>
                  {isSelected && (
                    <span className="m-0 text-xs font-semibold px-2 py-0.5 rounded-md border border-[#343D4C] bg-[#191E28] text-[#DCE6F2]">
                      Active
                    </span>
                  )}
                </div>
                <p className="mt-3.5 text-xs leading-relaxed text-[#B5BBC5]">
                  Agent computes responses and logs citations silently in background. Customers receive zero AI messages.
                </p>
              </div>
              <div className="mt-5 pt-3 border-t border-[#242A35] text-xs font-medium text-[#8B93A1]">
                {isSelected ? "Currently active posture" : "Click to select"}
              </div>
            </div>
          );
        })()}

        {/* LIVE BAY */}
        {(() => {
          const isSelected = releaseMode === "LIVE";
          return (
            <div
              role="button"
              tabIndex={0}
              onClick={() => onSelectMode("LIVE")}
              onKeyDown={(e) => e.key === "Enter" && onSelectMode("LIVE")}
              className={`relative flex flex-col justify-between rounded-lg border p-5 text-left transition-colors duration-150 ease-out select-none focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#DCE6F2] focus-visible:ring-offset-2 focus-visible:ring-offset-[#0B0D12] ${
                isSelected
                  ? "border-emerald-500/50 bg-[#191E28] ring-1 ring-emerald-500/40 text-[#F5F6F8]"
                  : "border-[#242A35] bg-[#141820] text-[#B5BBC5] hover:border-[#343D4C] hover:bg-[#191E28]"
              } ${disabled ? "opacity-50 cursor-not-allowed pointer-events-none" : "cursor-pointer"}`}
            >
              <div>
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-3">
                    <div
                      className={`flex h-9 w-9 items-center justify-center rounded-lg border text-base ${
                        isSelected
                          ? "border-emerald-500/30 bg-emerald-500/10 text-emerald-300"
                          : "border-[#242A35] bg-[#0B0D12] text-[#8B93A1]"
                      }`}
                    >
                      <PlayCircleOutlined />
                    </div>
                    <div>
                      <div className="text-sm font-semibold text-[#F5F6F8]">Live Production</div>
                      <div className="text-xs text-[#8B93A1]">Realtime customer replies</div>
                    </div>
                  </div>
                  {isSelected && (
                    <Tag color="#2CC9A1" className="m-0! text-xs font-semibold px-2 py-0.5 rounded border-none text-[#0B0D12]">
                      Active
                    </Tag>
                  )}
                </div>
                <p className="mt-3.5 text-xs leading-relaxed text-[#B5BBC5]">
                  Agent actively converses in realtime across all enabled entrypoints with model-grounded answers.
                </p>
              </div>
              <div className="mt-5 pt-3 border-t border-[#242A35] text-xs font-medium text-[#8B93A1]">
                {isSelected ? "Currently active posture" : "Click to select"}
              </div>
            </div>
          );
        })()}
      </div>
    </section>
  );
}
