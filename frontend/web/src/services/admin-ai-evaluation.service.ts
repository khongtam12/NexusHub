import { apiClient } from "./api";
import type {
  JudgeCalibration,
  JudgeEnforcementAudit,
  JudgeEnforcementReadiness,
  JudgeGateMode,
} from "./fin-ai-test-lab.service";

export interface TraceLookupItem {
  turn_id: string;
  trace_id: string;
  tenant_id: string;
  conversation_id: string;
  inbound_message_id?: string;
  outbound_message_id?: string;
  status: string;
  coverage_status?: string;
  started_at?: string;
  duration_ms?: number;
}

const basePath = "/admin/fin-ai/evaluation";

export const adminAiEvaluationService = {
  async getCalibration(tenantId: string): Promise<JudgeCalibration> {
    return (await apiClient.get<JudgeCalibration>(`${basePath}/judge-calibration`, {
      params: { tenantId },
    })).data;
  },

  async getEnforcement(tenantId: string): Promise<JudgeEnforcementReadiness> {
    return (await apiClient.get<JudgeEnforcementReadiness>(`${basePath}/judge-enforcement`, {
      params: { tenantId },
    })).data;
  },

  async listAudit(tenantId: string): Promise<JudgeEnforcementAudit[]> {
    return (await apiClient.get<JudgeEnforcementAudit[]>(`${basePath}/judge-enforcement/audit`, {
      params: { tenantId },
    })).data;
  },

  async promote(
    tenantId: string,
    targetMode: Exclude<JudgeGateMode, "ADVISORY">,
    reason: string,
  ): Promise<JudgeEnforcementReadiness> {
    return (await apiClient.post<JudgeEnforcementReadiness>(
      `${basePath}/judge-enforcement/promote`,
      { targetMode, reason },
      { params: { tenantId } },
    )).data;
  },

  async rollback(tenantId: string, reason: string): Promise<JudgeEnforcementReadiness> {
    return (await apiClient.post<JudgeEnforcementReadiness>(
      `${basePath}/judge-enforcement/rollback`,
      { reason },
      { params: { tenantId } },
    )).data;
  },

  async triggerKnowledgeResync(tenantId: string): Promise<{ status: string; result: unknown }> {
    return (await apiClient.post<{ status: string; result: unknown }>(
      `${basePath}/knowledge-resync`,
      {},
      { params: { tenantId } },
    )).data;
  },

  async getTraceDetails(
    tenantId: string | undefined,
    traceId: string,
    includePayload = false,
  ): Promise<unknown[]> {
    const params: Record<string, string | boolean> = {};
    if (tenantId) params.tenantId = tenantId;
    if (includePayload) params.includePayload = true;
    return (await apiClient.get<unknown[]>(`${basePath}/trace/${traceId}`, { params })).data;
  },

  async lookupTraces(params: {
    conversationId?: string;
    messageId?: string;
    tenantId?: string;
  }): Promise<TraceLookupItem[]> {
    return (await apiClient.get<TraceLookupItem[]>(
      `${basePath}/traces/lookup`,
      { params },
    )).data;
  },
};
