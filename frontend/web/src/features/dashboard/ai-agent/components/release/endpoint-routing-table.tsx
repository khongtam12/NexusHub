"use client";

import React, { useState } from "react";
import { Select, Tooltip, Alert } from "antd";
import {
  Bot,
  ChevronDown,
  Globe,
  Mail,
  MessageCircle,
  Search,
  Send,
  SlidersHorizontal,
  X,
} from "lucide-react";

import type { ReleaseMode } from "../../types";
import type { FinAiChannel } from "@/services/fin-ai-deployment.service";
import type { FinAiDeploymentChannel } from "@/services/fin-ai-deployment.service";

interface EndpointRoutingTableProps {
  channels: FinAiDeploymentChannel[];
  releaseMode: ReleaseMode;
  channelTypeModes: Partial<Record<FinAiChannel, ReleaseMode>>;
  channelModes: Record<string, ReleaseMode>;
  channelsLoadFailed: boolean;
  channelsLoading: boolean;
  disabled: boolean;
  customOverrideCount: number;
  onChangeChannelTypeMode: (channelType: FinAiChannel, mode: ReleaseMode | null) => void;
  onChangeChannelMode: (channelId: string, mode: ReleaseMode | null) => void;
}

const CHANNEL_ICONS: Record<string, React.ReactNode> = {
  WEB_WIDGET: <Globe className="h-4 w-4" />,
  FB_MESSENGER: <MessageCircle className="h-4 w-4" />,
  TELEGRAM: <Send className="h-4 w-4" />,
  ZALO_BOT: <Bot className="h-4 w-4" />,
  EMAIL: <Mail className="h-4 w-4" />,
};

function formatChannelTypeName(type: string): string {
  switch (type) {
    case "WEB_WIDGET":
      return "Web chat";
    case "FB_MESSENGER":
      return "Messenger";
    case "TELEGRAM":
      return "Telegram";
    case "ZALO_BOT":
      return "Zalo Bot";
    case "EMAIL":
      return "Email";
    default:
      return type.replace(/_/g, " ").toLowerCase();
  }
}

function formatModeLabel(mode: ReleaseMode): string {
  if (mode === "LIVE") return "Live";
  if (mode === "SHADOW") return "Internal preview";
  return "Paused";
}

export function EndpointRoutingTable({
  channels,
  releaseMode,
  channelTypeModes,
  channelModes,
  channelsLoadFailed,
  channelsLoading,
  disabled,
  customOverrideCount,
  onChangeChannelTypeMode,
  onChangeChannelMode,
}: EndpointRoutingTableProps) {
  const [endpointSearch, setEndpointSearch] = useState("");

  const availableChannelTypes = Array.from(
    new Set(channels.map((channel) => channel.channelType)),
  );

  const filteredChannels = channels.filter((ch) => {
    if (!endpointSearch.trim()) return true;
    const q = endpointSearch.toLowerCase();
    return (
      ch.displayName.toLowerCase().includes(q) ||
      ch.channelType.toLowerCase().includes(q) ||
      formatChannelTypeName(ch.channelType).toLowerCase().includes(q)
    );
  });

  return (
    <section className="rounded-xl border border-white/[0.07] bg-[#12151C] p-5 sm:p-6 space-y-5">
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
        <div>
          <h2 className="text-sm sm:text-base font-medium text-[#F5F6F8]">Channel settings</h2>
          <p className="mt-1 text-xs text-[#8B93A1]">
            Choose whether each support channel follows your workspace default or uses its own mode.
          </p>
        </div>
        <div className="flex items-center gap-3 self-start sm:self-auto">
          <div className="relative w-48 sm:w-56">
            <Search className="pointer-events-none absolute left-3 top-2.5 h-3.5 w-3.5 text-[#8B93A1]" />
            <input
              type="text"
              placeholder="Search channels..."
              value={endpointSearch}
              onChange={(e) => setEndpointSearch(e.target.value)}
              className="h-9 w-full rounded-lg border border-white/[0.08] bg-[#0B0D12] pl-9 pr-8 text-xs text-[#F5F6F8] outline-none placeholder:text-[#687181] focus:border-[#DCE6F2]"
            />
            {endpointSearch && (
              <button
                type="button"
                onClick={() => setEndpointSearch("")}
                className="absolute right-2.5 top-2.5 text-[#8B93A1] hover:text-[#F5F6F8] cursor-pointer"
                aria-label="Clear channel search"
              >
                <X className="h-3.5 w-3.5" />
              </button>
            )}
          </div>
          <div className="text-xs text-[#8B93A1] shrink-0 tabular-nums">
            <span>{channels.length} connected</span>
            {customOverrideCount > 0 && (
              <span className="ml-2 font-medium text-[#D1D7E0]">
                ({customOverrideCount} custom)
              </span>
            )}
          </div>
        </div>
      </div>

      {/* Defaults by Channel Type */}
      {availableChannelTypes.length > 0 && (
        <div className="rounded-xl border border-white/[0.06] bg-[#161922]/60 p-3.5 space-y-2.5">
          <div className="flex items-center gap-2 text-xs font-medium text-[#8B93A1]">
            <SlidersHorizontal className="h-3.5 w-3.5" />
            <span>Defaults by channel type</span>
          </div>
          <div className="grid gap-2.5 sm:grid-cols-2 lg:grid-cols-4">
            {availableChannelTypes.map((channelType) => {
              const configuredTypeMode = channelTypeModes[channelType];
              const Icon = CHANNEL_ICONS[channelType] || <Globe className="h-4 w-4" />;
              return (
                <div
                  key={channelType}
                  className="flex items-center justify-between gap-2 rounded-lg border border-white/[0.07] bg-[#12151C] px-3 py-2 text-xs"
                >
                  <div className="flex items-center gap-2 truncate">
                    <span className="text-[#8B93A1]">{Icon}</span>
                    <span className="text-xs font-medium text-[#F5F6F8]">
                      {formatChannelTypeName(channelType)}
                    </span>
                  </div>

                  <Select
                    disabled={disabled}
                    value={configuredTypeMode ?? "INHERIT"}
                    onChange={(val: string) =>
                      onChangeChannelTypeMode(channelType, val === "INHERIT" ? null : (val as ReleaseMode))
                    }
                    suffixIcon={<ChevronDown className="h-3 w-3 text-[#8B93A1]" />}
                    className="w-38 text-xs h-8.5! [&_.ant-select-selector]:h-8.5! [&_.ant-select-selector]:min-h-8.5! [&_.ant-select-selector]:rounded-lg! [&_.ant-select-selector]:border-white/[0.08]! [&_.ant-select-selector]:bg-[#0B0D12]! hover:[&_.ant-select-selector]:border-white/[0.18]! focus-within:[&_.ant-select-selector]:border-[#DCE6F2]! [&_.ant-select-selection-item]:leading-8! [&_.ant-select-arrow]:text-[#8B93A1]!"
                    options={[
                      {
                        value: "INHERIT",
                        label: `Default (${formatModeLabel(releaseMode)})`,
                      },
                      { value: "OFF", label: "Paused" },
                      { value: "SHADOW", label: "Internal preview" },
                      { value: "LIVE", label: "Live" },
                    ]}
                  />
                </div>
              );
            })}
          </div>
        </div>
      )}

      {/* Channel List Table */}
      {channelsLoading ? (
        <p className="text-sm text-[#8B93A1]">Loading channels...</p>
      ) : channelsLoadFailed ? (
        <Alert
          type="warning"
          showIcon
          title="Could not load connected channels"
          description="Per-channel controls are temporarily unavailable. Try refreshing the page."
          className="rounded-xl! border-amber-500/25! bg-amber-500/10! text-amber-200!"
        />
      ) : channels.length === 0 ? (
        <div className="rounded-xl border border-white/[0.07] bg-[#0B0D12]/60 p-8 text-center text-xs text-[#8B93A1]">
          No support channels have been connected to this workspace yet.
        </div>
      ) : filteredChannels.length === 0 ? (
        <div className="rounded-xl border border-white/[0.07] bg-[#0B0D12]/60 p-8 text-center text-xs text-[#8B93A1]">
          No channels matching &quot;{endpointSearch}&quot;.
        </div>
      ) : (
        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs border-collapse">
            <thead>
              <tr className="border-b border-white/[0.06] text-xs font-medium text-[#8B93A1]">
                <th className="pb-3 pl-2 font-medium">Channel</th>
                <th className="pb-3 px-3 font-medium">Type</th>
                <th className="pb-3 px-3 font-medium">Fin AI mode</th>
                <th className="pb-3 pr-2 text-right font-medium">Current status</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-white/[0.06]">
              {filteredChannels.map((channel) => {
                const Icon = CHANNEL_ICONS[channel.channelType] || <Globe className="h-4 w-4" />;
                const configuredMode = channelModes[channel.id];
                const inheritedMode =
                  channelTypeModes[channel.channelType as FinAiChannel] ?? releaseMode;
                const effectiveMode: ReleaseMode =
                  releaseMode === "OFF" ? "OFF" : (configuredMode ?? inheritedMode);

                return (
                  <tr
                    key={channel.id}
                    className="hover:bg-[#161922] transition-colors duration-150 ease-out group"
                  >
                    {/* Channel Name & Connection Status */}
                    <td className="py-3.5 pl-2">
                      <div className="flex items-center gap-3">
                        <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg border border-white/[0.08] bg-[#161922] text-[#8B93A1]">
                          {Icon}
                        </div>
                        <div>
                          <div className="font-medium text-[#F5F6F8] text-xs">
                            {channel.displayName}
                          </div>
                          <div className="flex items-center gap-1.5 mt-0.5 text-[11px] text-[#8B93A1]">
                            <span
                              className={`inline-block h-1.5 w-1.5 rounded-full ${
                                channel.isActive ? "bg-emerald-400" : "bg-zinc-600"
                              }`}
                            />
                            <span>{channel.isActive ? "Connected" : "Inactive"}</span>
                          </div>
                        </div>
                      </div>
                    </td>

                    {/* Channel Type */}
                    <td className="py-3.5 px-3 text-[#B5BBC5]">
                      {formatChannelTypeName(channel.channelType)}
                    </td>

                    {/* Mode Select */}
                    <td className="py-3.5 px-3">
                      <div className="flex items-center gap-2">
                        <Select
                          disabled={disabled}
                          value={configuredMode ?? "INHERIT"}
                          onChange={(val: string) =>
                            onChangeChannelMode(channel.id, val === "INHERIT" ? null : (val as ReleaseMode))
                          }
                          suffixIcon={<ChevronDown className="h-3 w-3 text-[#8B93A1]" />}
                          className="w-48 text-xs h-9! [&_.ant-select-selector]:h-9! [&_.ant-select-selector]:min-h-9! [&_.ant-select-selector]:rounded-lg! [&_.ant-select-selector]:border-white/[0.08]! [&_.ant-select-selector]:bg-[#0B0D12]! hover:[&_.ant-select-selector]:border-white/[0.18]! focus-within:[&_.ant-select-selector]:border-[#DCE6F2]! [&_.ant-select-selection-item]:leading-8.5! [&_.ant-select-arrow]:text-[#8B93A1]!"
                          options={[
                            {
                              value: "INHERIT",
                              label: `Follow default (${formatModeLabel(inheritedMode)})`,
                            },
                            { value: "OFF", label: "Paused" },
                            { value: "SHADOW", label: "Internal preview" },
                            { value: "LIVE", label: "Live" },
                          ]}
                        />
                        {configuredMode && (
                          <Tooltip title="Custom setting applied only to this channel">
                            <span className="text-[10px] text-[#D1D7E0] font-medium bg-[#161922] border border-white/[0.1] px-2 py-0.5 rounded-full">
                              Custom
                            </span>
                          </Tooltip>
                        )}
                      </div>
                    </td>

                    {/* Effective Status */}
                    <td className="py-3.5 pr-2 text-right">
                      <div className="inline-flex flex-col items-end">
                        <span
                          className={`inline-flex items-center gap-1.5 rounded-full border px-2.5 py-0.5 text-[11px] font-medium ${
                            effectiveMode === "LIVE"
                              ? "border-emerald-500/20 bg-emerald-500/10 text-emerald-300"
                              : effectiveMode === "SHADOW"
                              ? "border-amber-500/20 bg-amber-500/10 text-amber-200"
                              : "border-white/[0.08] bg-[#161922] text-[#9BA3B2]"
                          }`}
                        >
                          <span
                            className={`h-1.5 w-1.5 rounded-full ${
                              effectiveMode === "LIVE"
                                ? "bg-emerald-400"
                                : effectiveMode === "SHADOW"
                                ? "bg-amber-400"
                                : "bg-[#8B93A1]"
                            }`}
                          />
                          {formatModeLabel(effectiveMode)}
                        </span>
                        <span className="text-[10px] text-[#8B93A1] mt-1">
                          {configuredMode
                            ? "Custom setting"
                            : channelTypeModes[channel.channelType]
                            ? "From channel type"
                            : "Workspace default"}
                        </span>
                      </div>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}
