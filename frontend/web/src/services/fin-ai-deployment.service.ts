import { apiClient } from "@/services/api";
import type { ReleaseMode } from "@/features/dashboard/ai-agent/types";

export type FinAiChannel = "WEB_WIDGET" | "FB_MESSENGER" | "INSTAGRAM" | "TELEGRAM" | "ZALO_BOT" | "EMAIL";

export interface FinAiDeploymentChannel {
  id: string;
  channelType: FinAiChannel;
  displayName: string;
  isActive: boolean;
  targetInboxId: string | null;
}

interface DeploymentChannelDto {
  id: string;
  channel_type: FinAiChannel;
  display_name: string;
  active: boolean;
  target_inbox_id: string | null;
}

export interface FinAiDeploymentSettings {
  tenant_id: string;
  mode: ReleaseMode;
  channel_type_modes: Partial<Record<FinAiChannel, ReleaseMode>>;
  channel_modes: Record<string, ReleaseMode>;
  global_enabled: boolean;
  updated_by?: string | null;
  updated_at?: string | null;
  reason?: string | null;
}

export const finAiDeploymentService = {
  async get(options?: { suppressPlanUpgrade?: boolean }): Promise<FinAiDeploymentSettings> {
    return (
      await apiClient.get<FinAiDeploymentSettings>("/fin-ai/deployment", {
        suppressPlanUpgrade: options?.suppressPlanUpgrade,
      } as Record<string, unknown>)
    ).data;
  },

  async listChannels(): Promise<FinAiDeploymentChannel[]> {
    const { data } = await apiClient.get<DeploymentChannelDto[]>("/fin-ai/deployment/channels");
    return data.map(({ id, channel_type, display_name, active, target_inbox_id }) => ({
      id,
      channelType: channel_type,
      displayName: display_name,
      isActive: active,
      targetInboxId: target_inbox_id,
    }));
  },

  async update(
    mode: ReleaseMode,
    channelTypeModes: Partial<Record<FinAiChannel, ReleaseMode>>,
    channelModes: Record<string, ReleaseMode>,
    reason: string,
  ): Promise<FinAiDeploymentSettings> {
    return (
      await apiClient.put<FinAiDeploymentSettings>("/fin-ai/deployment", {
        mode,
        channel_type_modes: channelTypeModes,
        channel_modes: channelModes,
        reason,
      })
    ).data;
  },
};
