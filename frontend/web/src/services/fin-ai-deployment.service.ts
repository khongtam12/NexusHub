import { apiClient } from "@/services/api";
import type { ReleaseMode } from "@/features/dashboard/ai-agent/types";

export type FinAiChannel = "WEB_WIDGET" | "FB_MESSENGER" | "INSTAGRAM" | "TELEGRAM" | "ZALO_BOT" | "EMAIL";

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
  async get(): Promise<FinAiDeploymentSettings> {
    return (await apiClient.get<FinAiDeploymentSettings>("/fin-ai/deployment")).data;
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
