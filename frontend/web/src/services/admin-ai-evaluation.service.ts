import { apiClient } from "./api";
import type {
  JudgeCalibration,
  JudgeEnforcementAudit,
  JudgeEnforcementReadiness,
  JudgeGateMode,
} from "./fin-ai-test-lab.service";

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
};
