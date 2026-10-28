"use client";

import React, { useEffect, useState } from "react";
import { Button, Alert } from "antd";
import { StopOutlined, AlertOutlined } from "@ant-design/icons";

import type { AgentTab, ReleaseMode } from "../../types";
import type { FinAiChannel } from "@/services/fin-ai-deployment.service";
import type { ChannelResponse } from "@/services/channel.service";
import { finAiReleaseService, type FinAiReleasePreflight } from "@/services/fin-ai-release.service";

import { ConfirmationModal } from "../shared/confirmation-modal";
import {
  DeploymentHeroCockpit,
  RuntimePostureSelector,
  ReleaseGatesChecklist,
  EndpointRoutingTable,
  ProductionSafeguards,
} from "../release";

interface ReleaseViewProps {
  workspaceId?: string | null;
  releaseMode: ReleaseMode;
  channels: ChannelResponse[];
  channelTypeModes: Partial<Record<FinAiChannel, ReleaseMode>>;
  channelModes: Record<string, ReleaseMode>;
  channelsLoadFailed: boolean;
  globalEnabled: boolean;
  loading: boolean;
  saving: boolean;
  onChangeReleaseMode: (mode: ReleaseMode) => void;
  onChangeChannelTypeMode: (channelType: FinAiChannel, mode: ReleaseMode | null) => void;
  onChangeChannelMode: (channelId: string, mode: ReleaseMode | null) => void;
  onOpenGate: (tab: AgentTab) => void;
}

export function ReleaseView({
  workspaceId,
  releaseMode,
  channels,
  channelTypeModes,
  channelModes,
  channelsLoadFailed,
  globalEnabled,
  loading,
  saving,
  onChangeReleaseMode,
  onChangeChannelTypeMode,
  onChangeChannelMode,
  onOpenGate,
}: ReleaseViewProps) {
  const disabled = loading || saving || !globalEnabled;

  // Modals state for safety gates
  const [isHaltModalOpen, setIsHaltModalOpen] = useState(false);
  const [isLiveGateModalOpen, setIsLiveGateModalOpen] = useState(false);
  const [preflight, setPreflight] = useState<FinAiReleasePreflight | null>(null);
  const [preflightLoading, setPreflightLoading] = useState(true);

  const loadPreflight = () => {
    if (!workspaceId) return;
    setPreflightLoading(true);
    finAiReleaseService.preflight()
      .then(setPreflight)
      .catch(() => setPreflight(null))
      .finally(() => setPreflightLoading(false));
  };

  useEffect(() => {
    if (!workspaceId) return;
    let cancelled = false;
    finAiReleaseService.preflight()
      .then((result) => { if (!cancelled) setPreflight(result); })
      .catch(() => { if (!cancelled) setPreflight(null); })
      .finally(() => { if (!cancelled) setPreflightLoading(false); });
    return () => { cancelled = true; };
  }, [workspaceId]);

  const customOverrideCount = Object.keys(channelModes).length;
  const evaluationGate = preflight?.gates.find((gate) => gate.code === "EVALUATION_PASSED");
  const benchmarkTotal = Number(evaluationGate?.evidence.last_run_total ?? 0);
  const benchmarkPassed = Number(evaluationGate?.evidence.last_run_passed ?? 0);
  const benchmarkPending = Math.max(0, benchmarkTotal - benchmarkPassed);
  const releaseReady = preflight?.ready ?? false;

  // Handle mode selection with pre-flight check
  const handleSelectMode = (targetMode: ReleaseMode) => {
    if (disabled || targetMode === releaseMode) return;

    if (targetMode === "LIVE" && !releaseReady) {
      setIsLiveGateModalOpen(true);
      return;
    }

    if (targetMode === "OFF") {
      setIsHaltModalOpen(true);
      return;
    }

    onChangeReleaseMode(targetMode);
  };

  const confirmLiveRelease = () => {
    setIsLiveGateModalOpen(false);
    const firstFailedGate = preflight?.gates.find((gate) => !gate.passed);
    onOpenGate(firstFailedGate?.actionTab ?? "test");
  };

  const confirmEmergencyHalt = () => {
    setIsHaltModalOpen(false);
    onChangeReleaseMode("OFF");
  };

  return (
    <div className="space-y-6 p-6 sm:p-8 max-w-7xl font-sans text-[#B5BBC5]">
      {/* 1. Header & Emergency Action */}
      <div className="flex flex-col gap-4 border-b border-[#242A35] pb-5 sm:flex-row sm:items-start sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-[#F5F6F8]">
            Release Management
          </h1>
          <p className="mt-1 max-w-2xl text-sm leading-relaxed text-[#B5BBC5]">
            Manage how your Fin AI agent handles customer conversations across all entrypoints.
          </p>
        </div>

        <div className="flex items-center gap-3 shrink-0">
          <Button
            danger
            type="primary"
            icon={<StopOutlined />}
            loading={saving}
            disabled={disabled || releaseMode === "OFF"}
            onClick={() => setIsHaltModalOpen(true)}
            className="font-medium h-9! px-4! rounded-lg! transition-colors duration-150 ease-out focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-red-500 focus-visible:ring-offset-2 focus-visible:ring-offset-[#0B0D12]"
          >
            {releaseMode === "OFF" ? "Agent Halted" : "Emergency Halt"}
          </Button>
        </div>
      </div>

      {/* Global Kill Switch Alert */}
      {!globalEnabled && (
        <Alert
          type="error"
          showIcon
          icon={<AlertOutlined className="text-red-400" />}
          title="Service-level kill switch is active."
          description="All AI conversation processing is currently blocked across all workspaces. Settings remain intact and will resume immediately once released."
          className="rounded-lg! border-red-500/30! bg-red-500/10! text-red-200!"
        />
      )}

      {/* 2. Hero Deployment Cockpit */}
      <DeploymentHeroCockpit
        releaseMode={releaseMode}
        globalEnabled={globalEnabled}
        channelCount={channels.length}
        customOverrideCount={customOverrideCount}
        benchmarkPassed={benchmarkPassed}
        benchmarkTotal={benchmarkTotal}
        benchmarkPending={benchmarkPending}
      />

      {/* 3. Runtime Posture Selection */}
      <RuntimePostureSelector
        releaseMode={releaseMode}
        disabled={disabled}
        onSelectMode={handleSelectMode}
      />

      {/* 4. Pre-flight Release Readiness Gates */}
      <ReleaseGatesChecklist
        preflight={preflight}
        loading={preflightLoading}
        onRetry={loadPreflight}
        onOpenGate={onOpenGate}
      />

      {/* 5. Full Width Endpoint Routing & Configuration */}
      <EndpointRoutingTable
        channels={channels}
        releaseMode={releaseMode}
        channelTypeModes={channelTypeModes}
        channelModes={channelModes}
        channelsLoadFailed={channelsLoadFailed}
        disabled={disabled}
        customOverrideCount={customOverrideCount}
        onChangeChannelTypeMode={onChangeChannelTypeMode}
        onChangeChannelMode={onChangeChannelMode}
      />

      {/* 6. Production Safeguards */}
      <ProductionSafeguards />

      {/* 7. Modal Xác Nhận Emergency Halt (Dùng ConfirmationModal dùng chung) */}
      <ConfirmationModal
        open={isHaltModalOpen}
        type="danger"
        title="Confirm Emergency Halt"
        description="This will immediately set the runtime posture to Disabled (Off). All AI responses across all connected channels will cease immediately, and customer conversations will queue directly to human inboxes."
        confirmText="Halt Agent Immediately"
        cancelText="Cancel"
        loading={saving}
        onConfirm={confirmEmergencyHalt}
        onCancel={() => setIsHaltModalOpen(false)}
      />

      {/* 8. Modal Cảnh Báo Khi Chuyển Sang Live Mà Còn Test Pending (Dùng ConfirmationModal dùng chung) */}
      <ConfirmationModal
        open={isLiveGateModalOpen}
        type="warning"
        title="Release Checks Are Not Ready"
        description={preflight?.gates.filter((gate) => !gate.passed).map((gate) => gate.detail).join(" ") || "Release readiness could not be verified."}
        extraContent={
          <div className="text-xs text-amber-300/90 bg-amber-500/10 border border-amber-500/20 p-2.5 rounded-lg">
            Live mode can send messages to real customers. Resolve every failed gate before enabling it.
          </div>
        }
        confirmText="Fix first failed check"
        cancelText="Cancel"
        onConfirm={confirmLiveRelease}
        onCancel={() => setIsLiveGateModalOpen(false)}
      />
    </div>
  );
}
