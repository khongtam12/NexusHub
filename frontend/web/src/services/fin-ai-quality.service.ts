import { apiClient } from "@/services/api";

export type QualityTurnStatus =
  | "PROCESSING" | "AWAITING_INFO" | "AWAITING_CONFIRM" | "EXECUTING"
  | "DONE" | "HANDOFF_PENDING" | "FAILED" | "CANCELLED";

export interface QualityMetric {
  value: number;
  numerator: number;
  denominator: number;
}

export interface QualityOverview {
  windowDays: number;
  totalTurns: number;
  groundedRate: QualityMetric;
  handoffRate: QualityMetric;
  clarificationRate: QualityMetric;
  failedRate: QualityMetric;
  flaggedReviews: number;
  generatedAt: string;
}

export interface QualityResponseItem {
  traceId: string;
  turnId: string;
  conversationId: string;
  queryPreview: string;
  status: QualityTurnStatus;
  coverageStatus: "COMPLETE" | "PARTIAL";
  deploymentMode: "OFF" | "SHADOW" | "LIVE";
  channelType: string;
  grounded: boolean;
  citationCount: number;
  latencyMs: number;
  startedAt: string;
}

export interface QualityTraceSpan {
  id: string;
  spanType: string;
  latencyMs: number;
  providerUsed?: string | null;
  modelUsed?: string | null;
  inputTokens?: number | null;
  outputTokens?: number | null;
  inputSummary?: Record<string, unknown> | null;
  outputSummary?: Record<string, unknown> | null;
  startedAt: string;
}

export interface QualityResponseDetail extends QualityResponseItem {
  spans: QualityTraceSpan[];
  totalInputTokens: number;
  totalOutputTokens: number;
  review?: QualityReview | null;
}

export type QualityReviewVerdict = "CORRECT" | "INCORRECT" | "NEEDS_REVIEW";

export interface QualityReview {
  verdict: QualityReviewVerdict;
  note?: string | null;
  reviewedBy: string;
  reviewedAt: string;
  goldenCaseId?: string | null;
}

export interface QualityResponsePage {
  items: QualityResponseItem[];
  nextCursor?: string | null;
  hasMore: boolean;
}

export interface ReconstructedContext {
  traceId: string;
  turnId: string;
  status: "EXACT" | "PARTIAL" | "UNAVAILABLE";
  prompt?: string | null;
  storedPromptHash?: string | null;
  reconstructedPromptHash?: string | null;
  hashMatches?: boolean | null;
  resolvedChunkIds: string[];
  missingChunkIds: string[];
  warnings: string[];
}

export const finAiQualityService = {
  async overview(windowDays = 7, signal?: AbortSignal): Promise<QualityOverview> {
    return (await apiClient.get<QualityOverview>("/fin-ai/quality/overview", {
      params: { windowDays }, signal,
    })).data;
  },

  async responses(params: {
    limit?: number;
    cursor?: string | null;
    status?: string;
    conversationId?: string;
    deploymentMode?: "SHADOW" | "LIVE";
    channelType?: string;
    dateFrom?: string;
    dateTo?: string;
    signal?: AbortSignal;
  } = {}): Promise<QualityResponsePage> {
    const { signal, ...query } = params;
    return (await apiClient.get<QualityResponsePage>("/fin-ai/quality/responses", {
      params: query, signal,
    })).data;
  },

  async detail(traceId: string, signal?: AbortSignal): Promise<QualityResponseDetail> {
    return (await apiClient.get<QualityResponseDetail>(`/fin-ai/quality/responses/${traceId}`, { signal })).data;
  },

  async reconstruct(traceId: string, signal?: AbortSignal): Promise<ReconstructedContext> {
    return (await apiClient.get<ReconstructedContext>(`/fin-ai/traces/${traceId}/context`, { signal })).data;
  },

  async review(traceId: string, verdict: QualityReviewVerdict, note?: string): Promise<QualityReview> {
    return (await apiClient.put<QualityReview>(`/fin-ai/quality/responses/${traceId}/review`, {
      verdict, note: note?.trim() || null,
    })).data;
  },

  async createGoldenDraft(traceId: string): Promise<{ id: string; status: "DRAFT" | "APPROVED" }> {
    return (await apiClient.post<{ id: string; status: "DRAFT" | "APPROVED" }>(
      `/fin-ai/quality/responses/${traceId}/golden-case`,
    )).data;
  },
};
