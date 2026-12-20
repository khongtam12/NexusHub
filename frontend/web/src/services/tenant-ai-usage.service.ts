import { apiClient } from "./api";

export interface AiUsageTotals {
  calls: number;
  input_tokens: number;
  output_tokens: number;
  billed_units: number;
  documents: number;
  micro_credits: number;
}

export interface AiUsageSummary {
  as_of: string;
  enforcement_enabled: boolean;
  billing_period_id: string;
  current_period_start: string | null;
  current_period_end: string | null;
  plan_code: string;
  subscription_status: string;
  used_micro_credits: number;
  quota_tracked_micro_credits: number;
  indexing_observed_micro_credits: number;
  base_limit_micro_credits: number | null;
  admin_adjustment_micro_credits: number;
  topup_granted_micro_credits?: number;
  effective_limit_micro_credits: number | null;
  unlimited: boolean;
  quota_status: "ALLOWED" | "WARNING_80" | "AI_QUOTA_EXCEEDED" | "AI_QUOTA_UNAVAILABLE";
  measurement_counts: Record<"ACTUAL" | "ESTIMATED" | "UNKNOWN", number>;
  measurement_ratios: Record<"ACTUAL" | "ESTIMATED" | "UNKNOWN", number>;
  total_input_tokens: number;
  total_output_tokens: number;
  total_rerank_documents: number;
  total_rerank_billed_units: number;
  total_provider_calls: number;
  by_surface: Record<string, AiUsageTotals>;
  by_operation: Record<string, AiUsageTotals>;
}

export interface AiUsageDay extends AiUsageTotals {
  date_utc: string;
}

const path = "/fin-ai/usage";

export const tenantAiUsageService = {
  async summary(signal: AbortSignal) {
    const { data } = await apiClient.get<AiUsageSummary>(`${path}/summary`, { signal });
    return data;
  },
  async daily(days: number, signal: AbortSignal) {
    const { data } = await apiClient.get<{ as_of: string; days: AiUsageDay[] }>(`${path}/daily`, {
      params: { days },
      signal,
    });
    return data.days;
  },
};
