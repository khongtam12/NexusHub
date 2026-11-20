import { apiClient } from "@/services/api";
import type { AgentTab } from "@/features/dashboard/ai-agent/types";

export interface FinAiReleaseGate {
  code: string;
  title: string;
  passed: boolean;
  blocking?: boolean;
  detail: string;
  actionTab: AgentTab;
  evidence: Record<string, unknown>;
}

export interface FinAiReleasePreflight {
  ready: boolean;
  gates: FinAiReleaseGate[];
}

export const finAiReleaseService = {
  async preflight(): Promise<FinAiReleasePreflight> {
    return (await apiClient.get<FinAiReleasePreflight>("/fin-ai/release/preflight")).data;
  },
};
