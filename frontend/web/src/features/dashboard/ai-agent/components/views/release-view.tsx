"use client";

import React, { useEffect, useState } from "react";
import { Alert, Button } from "antd";
import { PauseCircle } from "lucide-react";

import type { AgentTab, ReleaseMode } from "../../types";
import type { FinAiChannel } from "@/services/fin-ai-deployment.service";
import type { FinAiDeploymentChannel } from "@/services/fin-ai-deployment.service";
import { finAiReleaseService, type FinAiReleasePreflight } from "@/services/fin-ai-release.service";

import { ConfirmationModal } from "../shared/confirmation-modal";
import {
  RuntimePostureSelector,
  ReleaseGatesChecklist,
  EndpointRoutingTable,
} from "../release";

interface ReleaseViewProps {
  workspaceId?: string | null;
  releaseMode: ReleaseMode;
  channels: FinAiDeploymentChannel[];
  channelTypeModes: Partial<Record<FinAiChannel, ReleaseMode>>;
  channelModes: Record<string, ReleaseMode>;
  channelsLoadFailed: boolean;
  channelsLoading: boolean;
  deploymentLoadFailed: boolean;
  globalEnabled: boolean;
  loading: boolean;
  saving: boolean;
  onChangeReleaseMode: (mode: ReleaseMode) => void;
  onChangeChannelTypeMode: (channelType: FinAiChannel, mode: ReleaseMode | null) => void;
  onChangeChannelMode: (channelId: string, mode: ReleaseMode | null) => void;
  onOpenGate: (tab: AgentTab) => void;
  canOpenTab: (tab: AgentTab) => boolean;
}

export function ReleaseView({
  workspaceId,
  releaseMode,
  channels,
  channelTypeModes,
  channelModes,
  channelsLoadFailed,
  channelsLoading,
  deploymentLoadFailed,
  globalEnabled,
  loading,
  saving,
  onChangeReleaseMode,
  onChangeChannelTypeMode,
  onChangeChannelMode,
  onOpenGate,
  canOpenTab,
}: ReleaseViewProps) {
  const disabled = loading || saving || !globalEnabled || deploymentLoadFailed;

  const [isHaltModalOpen, setIsHaltModalOpen] = useState(false);
  const [isLiveGateModalOpen, setIsLiveGateModalOpen] = useState(false);
  const [preflight, setPreflight] = useState<FinAiReleasePreflight | null>(null);
  const [preflightLoading, setPreflightLoading] = useState(true);

  const loadPreflight = () => {
    if (!workspaceId) return;
    setPreflightLoading(true);
    finAiReleaseService
      .preflight()
      .then(setPreflight)
      .catch(() => setPreflight(null))
      .finally(() => setPreflightLoading(false));
  };

  useEffect(() => {
    if (!workspaceId) return;
    let cancelled = false;
    finAiReleaseService
      .preflight()
      .then((result) => {
        if (!cancelled) setPreflight(result);
      })
      .catch(() => {
        if (!cancelled) setPreflight(null);
      })
      .finally(() => {
        if (!cancelled) setPreflightLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [workspaceId]);

  const customOverrideCount = Object.keys(channelModes).length;
  const releaseReady = preflight?.ready ?? false;
  const isBlockingGate = (gate: FinAiReleasePreflight["gates"][number]) =>
    gate.blocking !== false && gate.code !== "EVALUATION_PASSED";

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
    const firstFailedGate =
      preflight?.gates.find((gate) => !gate.passed && isBlockingGate(gate)) ??
      preflight?.gates.find((gate) => !gate.passed);
    onOpenGate(firstFailedGate?.actionTab ?? "knowledge");
  };

  const confirmEmergencyHalt = () => {
    setIsHaltModalOpen(false);
    onChangeReleaseMode("OFF");
  };

  return (
    <div className="space-y-6 p-6 sm:p-8 max-w-7xl font-sans text-[#B5BBC5]">
      {/* Page Header */}
      <div className="flex flex-col gap-4 border-b border-white/[0.07] pb-6 sm:flex-row sm:items-end sm:justify-between">
        <div>
          <div className="text-xs text-[#8B93A1]">Channels</div>
          <div className="mt-1 flex flex-wrap items-center gap-2.5">
            <h1 className="text-xl font-semibold tracking-tight text-[#F5F6F8] sm:text-2xl">
              Go live &amp; channel status
            </h1>
            <span
              className={`inline-flex items-center gap-1.5 rounded-full border px-2.5 py-0.5 text-[11px] font-medium ${
                !globalEnabled
                  ? "border-rose-500/25 bg-rose-500/10 text-rose-300"
                  : releaseMode === "LIVE"
                  ? "border-emerald-500/20 bg-emerald-500/10 text-emerald-300"
                  : releaseMode === "SHADOW"
                  ? "border-amber-500/20 bg-amber-500/10 text-amber-200"
                  : "border-white/[0.08] bg-[#161922] text-[#9BA3B2]"
              }`}
            >
              <span
                className={`h-1.5 w-1.5 rounded-full ${
                  !globalEnabled
                    ? "bg-rose-400"
                    : releaseMode === "LIVE"
                    ? "bg-emerald-400"
                    : releaseMode === "SHADOW"
                    ? "bg-amber-400"
                    : "bg-[#8B93A1]"
                }`}
              />
              {!globalEnabled
                ? "Platform paused"
                : releaseMode === "LIVE"
                ? "Live for customers"
                : releaseMode === "SHADOW"
                ? "Internal preview"
                : "Paused"}
            </span>
          </div>
          <p className="mt-1.5 max-w-2xl text-xs sm:text-sm leading-relaxed text-[#8B93A1]">
            Choose how Fin handles customer messages across your workspace and customize settings per channel.
          </p>
        </div>

        <div className="flex items-center gap-3 shrink-0">
          <Button
            danger
            loading={saving}
            disabled={disabled || releaseMode === "OFF"}
            onClick={() => setIsHaltModalOpen(true)}
            className="inline-flex! items-center! gap-1.5! h-9! px-3.5! rounded-lg! text-xs! font-medium! border-rose-500/25! bg-rose-500/10! text-rose-200! hover:bg-rose-500/20! hover:border-rose-500/40! disabled:opacity-45! disabled:bg-[#12151C]! disabled:border-white/[0.08]! disabled:text-[#8B93A1]! cursor-pointer"
          >
            <PauseCircle className="h-3.5 w-3.5" />
            <span>{releaseMode === "OFF" ? "Fin is paused" : "Pause Fin"}</span>
          </Button>
        </div>
      </div>

      {/* Global Pause Notice */}
      {!globalEnabled && (
        <Alert
          type="error"
          showIcon
          title="Fin is temporarily paused across the platform."
          description="AI replies are currently disabled workspace-wide. Your saved content and settings remain intact."
          className="rounded-xl! border-rose-500/25! bg-rose-500/10! text-rose-200!"
        />
      )}

      {/* 1. Workspace Default Mode */}
      <RuntimePostureSelector
        releaseMode={releaseMode}
        disabled={disabled}
        onSelectMode={handleSelectMode}
      />

      {/* 2. Go-live Checklist */}
      <ReleaseGatesChecklist
        preflight={preflight}
        loading={preflightLoading}
        onRetry={loadPreflight}
        onOpenGate={onOpenGate}
        canOpenTab={canOpenTab}
      />

      {/* 3. Per-channel Settings */}
      <EndpointRoutingTable
        channels={channels}
        releaseMode={releaseMode}
        channelTypeModes={channelTypeModes}
        channelModes={channelModes}
        channelsLoadFailed={channelsLoadFailed}
        channelsLoading={channelsLoading}
        disabled={disabled}
        customOverrideCount={customOverrideCount}
        onChangeChannelTypeMode={onChangeChannelTypeMode}
        onChangeChannelMode={onChangeChannelMode}
      />

      {/* Pause Confirmation Modal */}
      <ConfirmationModal
        open={isHaltModalOpen}
        type="danger"
        title="Pause Fin across all channels?"
        description="Fin will stop sending automatic replies immediately. Incoming customer conversations will go directly to your support team inboxes."
        confirmText="Pause Fin"
        cancelText="Cancel"
        loading={saving}
        onConfirm={confirmEmergencyHalt}
        onCancel={() => setIsHaltModalOpen(false)}
      />

      {/* Checklist Reminder Modal when switching to Live */}
      <ConfirmationModal
        open={isLiveGateModalOpen}
        type="warning"
        title="Some required checks need attention before Live"
        description={
          preflight?.gates
            .filter((gate) => !gate.passed && isBlockingGate(gate))
            .map((gate) => gate.detail)
            .join(" ") ||
          preflight?.gates
            .filter((gate) => !gate.passed)
            .map((gate) => gate.detail)
            .join(" ") ||
          "Go-live checks could not be completed right now."
        }
        extraContent={
          <div className="text-xs text-amber-200 bg-amber-500/10 border border-amber-500/20 p-3 rounded-lg leading-relaxed">
            In Live mode, Fin replies directly to real customers. Complete the remaining checklist item first to ensure consistent answers.
          </div>
        }
        confirmText="Review checklist item"
        cancelText="Cancel"
        onConfirm={confirmLiveRelease}
        onCancel={() => setIsLiveGateModalOpen(false)}
      />
    </div>
  );
}
