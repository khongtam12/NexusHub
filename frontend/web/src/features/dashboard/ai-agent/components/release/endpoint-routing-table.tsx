"use client";

import React, { useState } from "react";
import { Input, Select, Tag, Tooltip, Alert } from "antd";
import {
  GlobalOutlined,
  MessageOutlined,
  SendOutlined,
  MailOutlined,
  BranchesOutlined,
  SlidersOutlined,
  DownOutlined,
  SearchOutlined,
} from "@ant-design/icons";

import type { ReleaseMode } from "../../types";
import type { FinAiChannel } from "@/services/fin-ai-deployment.service";
import type { ChannelResponse } from "@/services/channel.service";

interface EndpointRoutingTableProps {
  channels: ChannelResponse[];
  releaseMode: ReleaseMode;
  channelTypeModes: Partial<Record<FinAiChannel, ReleaseMode>>;
  channelModes: Record<string, ReleaseMode>;
  channelsLoadFailed: boolean;
  disabled: boolean;
  customOverrideCount: number;
  onChangeChannelTypeMode: (channelType: FinAiChannel, mode: ReleaseMode | null) => void;
  onChangeChannelMode: (channelId: string, mode: ReleaseMode | null) => void;
}

const CHANNEL_ICONS: Record<string, React.ReactNode> = {
  WEB_WIDGET: <GlobalOutlined />,
  FB_MESSENGER: <MessageOutlined />,
  TELEGRAM: <SendOutlined />,
  EMAIL: <MailOutlined />,
};

function formatChannelTypeName(type: string): string {
  switch (type) {
    case "WEB_WIDGET":
      return "Web widget";
    case "FB_MESSENGER":
      return "Messenger";
    case "TELEGRAM":
      return "Telegram";
    case "EMAIL":
      return "Email";
    default:
      return type.replace(/_/g, " ").toLowerCase();
  }
}

export function EndpointRoutingTable({
  channels,
  releaseMode,
  channelTypeModes,
  channelModes,
  channelsLoadFailed,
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
      ch.channelType.toLowerCase().includes(q)
    );
  });

  return (
    <section className="rounded-lg border border-[#242A35] bg-[#141820] p-6 space-y-5">
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
        <div>
          <div className="flex items-center gap-2">
            <BranchesOutlined className="text-[#8582EA]" />
            <h2 className="text-base font-semibold text-[#F5F6F8]">
              Entrypoint routing & configuration
            </h2>
          </div>
          <p className="mt-1 text-xs text-[#B5BBC5]">
            Manage how each communication entrypoint routes incoming customer conversations.
          </p>
        </div>
        <div className="flex items-center gap-3 self-start sm:self-auto">
          <Input
            prefix={<SearchOutlined className="text-xs text-[#8B93A1] mr-1.5" />}
            placeholder="Search endpoints..."
            value={endpointSearch}
            onChange={(e) => setEndpointSearch(e.target.value)}
            allowClear
            className="w-48 sm:w-56 !h-9 !bg-[#0B0D12] !border-[#242A35] !text-xs !rounded-lg text-[#F5F6F8] placeholder:text-[#8B93A1] hover:!border-[#343D4C] focus:!border-[#8582EA] [&_.ant-input]:!bg-transparent [&_.ant-input]:!text-xs"
          />
          <div className="text-xs text-[#8B93A1] shrink-0">
            <span>{channels.length} connected</span>
            {customOverrideCount > 0 && (
              <span className="ml-2 font-medium text-[#8582EA]">
                ({customOverrideCount} {customOverrideCount === 1 ? "override" : "overrides"})
              </span>
            )}
          </div>
        </div>
      </div>

      {/* Channel Type Defaults Toolbar */}
      {availableChannelTypes.length > 0 && (
        <div className="rounded-lg border border-[#242A35]/60 bg-[#0B0D12]/50 p-3.5 space-y-2">
          <div className="flex items-center gap-2 text-xs font-medium text-[#8B93A1]">
            <SlidersOutlined />
            <span>Channel type defaults (fallback for unconfigured endpoints)</span>
          </div>
          <div className="grid gap-2 sm:grid-cols-2 lg:grid-cols-4">
            {availableChannelTypes.map((channelType) => {
              const configuredTypeMode = channelTypeModes[channelType];
              const Icon = CHANNEL_ICONS[channelType] || <GlobalOutlined />;
              return (
                <div
                  key={channelType}
                  className="flex items-center justify-between gap-2 rounded-lg border border-[#242A35] bg-[#141820] px-3 py-1.5 text-xs"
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
                    suffixIcon={<DownOutlined className="text-[10px] text-[#8B93A1]" />}
                    className="w-36 text-xs !h-8.5 [&_.ant-select-selector]:!h-8.5 [&_.ant-select-selector]:!min-h-[34px] [&_.ant-select-selector]:!rounded-lg [&_.ant-select-selector]:!border-[#242A35] [&_.ant-select-selector]:!bg-[#0B0D12] hover:[&_.ant-select-selector]:!border-[#343D4C] focus-within:[&_.ant-select-selector]:!border-[#8582EA] [&_.ant-select-selection-item]:!leading-[32px] [&_.ant-select-arrow]:!text-[#8B93A1]"
                    options={[
                      {
                        value: "INHERIT",
                        label: `Inherit (${releaseMode.toLowerCase()})`,
                      },
                      { value: "OFF", label: "Off" },
                      { value: "SHADOW", label: "Shadow" },
                      { value: "LIVE", label: "Live" },
                    ]}
                  />
                </div>
              );
            })}
          </div>
        </div>
      )}

      {/* Endpoints Data Table */}
      {channelsLoadFailed ? (
        <Alert
          type="warning"
          showIcon
          message="Channel Synchronization Alert"
          description="Connected channels could not be loaded. Per-channel controls are temporarily unavailable."
          className="!rounded-lg !border-amber-500/30 !bg-amber-500/10 !text-amber-200"
        />
      ) : channels.length === 0 ? (
        <div className="rounded-lg border border-[#242A35] bg-[#0B0D12]/50 p-8 text-center text-xs text-[#8B93A1]">
          No communication channels have been connected to this workspace yet.
        </div>
      ) : filteredChannels.length === 0 ? (
        <div className="rounded-lg border border-[#242A35] bg-[#0B0D12]/50 p-8 text-center text-xs text-[#8B93A1]">
          No endpoints matching &quot;{endpointSearch}&quot;.
        </div>
      ) : (
        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs border-collapse">
            <thead>
              <tr className="border-b border-[#242A35] text-xs font-semibold text-[#8B93A1]">
                <th className="pb-3 pl-2">Endpoint</th>
                <th className="pb-3 px-3">Channel Type</th>
                <th className="pb-3 px-3">Configuration</th>
                <th className="pb-3 pr-2 text-right">Effective Runtime</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#242A35]">
              {filteredChannels.map((channel) => {
                const Icon = CHANNEL_ICONS[channel.channelType] || <GlobalOutlined />;
                const configuredMode = channelModes[channel.id];
                const inheritedMode = channelTypeModes[channel.channelType] ?? releaseMode;
                const effectiveMode = configuredMode ?? inheritedMode;

                return (
                  <tr
                    key={channel.id}
                    className="hover:bg-[#191E28] transition-colors duration-150 ease-out group"
                  >
                    {/* Endpoint Name & Connection Status */}
                    <td className="py-3 pl-2">
                      <div className="flex items-center gap-3">
                        <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg border border-[#242A35] bg-[#0B0D12] text-[#8B93A1]">
                          {Icon}
                        </div>
                        <div>
                          <div className="font-medium text-[#F5F6F8] text-xs">
                            {channel.displayName}
                          </div>
                          <div className="flex items-center gap-1.5 mt-0.5 text-[11px] text-[#8B93A1]">
                            <span
                              className={`inline-block h-1.5 w-1.5 rounded-full ${
                                channel.isActive ? "bg-[#2CC9A1]" : "bg-zinc-600"
                              }`}
                            />
                            <span>{channel.isActive ? "Connected" : "Offline"}</span>
                          </div>
                        </div>
                      </div>
                    </td>

                    {/* Channel Type */}
                    <td className="py-3 px-3 text-[#B5BBC5]">
                      {formatChannelTypeName(channel.channelType)}
                    </td>

                    {/* Configuration Select */}
                    <td className="py-3 px-3">
                      <div className="flex items-center gap-2">
                        <Select
                          disabled={disabled}
                          value={configuredMode ?? "INHERIT"}
                          onChange={(val: string) =>
                            onChangeChannelMode(channel.id, val === "INHERIT" ? null : (val as ReleaseMode))
                          }
                          suffixIcon={<DownOutlined className="text-[10px] text-[#8B93A1]" />}
                          className="w-44 text-xs !h-9 [&_.ant-select-selector]:!h-9 [&_.ant-select-selector]:!min-h-[36px] [&_.ant-select-selector]:!rounded-lg [&_.ant-select-selector]:!border-[#242A35] [&_.ant-select-selector]:!bg-[#0B0D12] hover:[&_.ant-select-selector]:!border-[#343D4C] focus-within:[&_.ant-select-selector]:!border-[#8582EA] [&_.ant-select-selection-item]:!leading-[34px] [&_.ant-select-arrow]:!text-[#8B93A1]"
                          options={[
                            {
                              value: "INHERIT",
                              label: `Inherit (${inheritedMode.toLowerCase()})`,
                            },
                            { value: "OFF", label: "Off" },
                            { value: "SHADOW", label: "Shadow" },
                            { value: "LIVE", label: "Live" },
                          ]}
                        />
                        {configuredMode && (
                          <Tooltip title="Custom override applied for this specific endpoint">
                            <span className="text-[10px] text-[#8582EA] font-medium bg-[#8582EA]/10 border border-[#8582EA]/20 px-1.5 py-0.5 rounded">
                              Custom
                            </span>
                          </Tooltip>
                        )}
                      </div>
                    </td>

                    {/* Effective Mode */}
                    <td className="py-3 pr-2 text-right">
                      <div className="inline-flex flex-col items-end">
                        {effectiveMode === "LIVE" ? (
                          <Tag color="#2CC9A1" className="!m-0 font-semibold text-xs border-none text-[#0B0D12]">
                            Live
                          </Tag>
                        ) : effectiveMode === "SHADOW" ? (
                          <Tag color="#8582EA" className="!m-0 font-semibold text-xs border-none text-white">
                            Shadow
                          </Tag>
                        ) : (
                          <Tag color="#4B5563" className="!m-0 font-semibold text-xs border-none text-white">
                            Off
                          </Tag>
                        )}
                        <span className="text-[10px] text-[#8B93A1] mt-0.5">
                          {configuredMode
                            ? "override"
                            : channelTypeModes[channel.channelType]
                            ? "via channel type"
                            : "via tenant"}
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
