import { apiClient } from "@/services/api";

export type TestLabFeedback = "CORRECT" | "INCORRECT" | "NEEDS_REVIEW";
export type GoldenCaseCategory = "FAQ" | "PRODUCT" | "POLICY" | "AMBIGUITY" | "IMAGE" | "SAFETY" | "HANDOFF" | "OTHER";
export type GoldenCaseSeverity = "CRITICAL" | "QUALITY" | "EXPERIMENTAL";

export interface GoldenMessage {
  role: "USER" | "ASSISTANT";
  content: string;
}

export interface GoldenExpectedSource {
  logical_content_id: string;
  content_version_id?: string | null;
  document_id?: string | null;
  page_number?: number | null;
  source_locator?: string | null;
}

export interface VersionOption {
  id: string;
  version: number;
  status: "DRAFT" | "PUBLISHED" | "ARCHIVED";
  note?: string | null;
}

export interface PromptVersion extends VersionOption {
  persona: string;
  instructions: string;
  created_at: string;
  published_at?: string | null;
}

export interface PolicyRule {
  code: string;
  stage: "PRE" | "POST";
  action: "BLOCK" | "FORCE_HANDOFF" | "REDACT";
  phrases: string[];
  priority: number;
  enabled: boolean;
}

export interface PolicyVersion extends VersionOption {
  rules: PolicyRule[];
  created_at: string;
  published_at?: string | null;
}

export interface PolicySimulationResult {
  matched: boolean;
  action: "ALLOW" | "BLOCK" | "FORCE_HANDOFF" | "REDACT";
  matched_rule_code?: string | null;
  matched_phrase?: string | null;
  evaluated_rule_count: number;
  explanation: string;
}

export interface TestLabCitation {
  chunk_id: string;
  document_id: string;
  score: number;
  title?: string | null;
  section_title?: string | null;
  logical_content_id?: string | null;
  content_version_id?: string | null;
  page_number?: number | null;
  source_locator?: string | null;
  content_preview: string;
}

export interface TestLabResult {
  outcome: "ANSWER" | "HANDOFF" | "BLOCKED";
  reason?: string | null;
  answer: string;
  prompt_version_id?: string | null;
  policy_version_id?: string | null;
  citations: TestLabCitation[];
  media: { asset_id: string; url: string; content_type: string; source_chunk_id: string; confidence: number }[];
  retrieved_count: number;
  safe_chunk_count: number;
  flagged_chunk_ids: string[];
  verification: Record<string, unknown>;
}

export interface TestLabRunRecord {
  id: string;
  created_at: string;
  request: { question: string; messages?: GoldenMessage[]; prompt_version_id?: string | null; policy_version_id?: string | null };
  result: TestLabResult;
  feedback?: TestLabFeedback | null;
  feedback_note?: string | null;
}

export interface GoldenCase {
  id: string;
  source_run_id?: string | null;
  source_trace_id?: string | null;
  question: string;
  messages: GoldenMessage[];
  category: GoldenCaseCategory;
  severity: GoldenCaseSeverity;
  expected_behavior: "ANSWER" | "HANDOFF" | "BLOCKED";
  expected_sources: GoldenExpectedSource[];
  expected_media_asset_ids: string[];
  expected_document_ids: string[];
  expected_chunk_ids: string[];
  status: "DRAFT" | "APPROVED";
  created_by: string;
  created_at: string;
  approved_by?: string | null;
  approved_at?: string | null;
}

export interface GoldenCasePage {
  items: GoldenCase[];
  nextCursor?: string | null;
  hasMore: boolean;
}

export interface GoldenSuiteSummary {
  total: number;
  draft: number;
  approved: number;
  suiteReady: boolean;
  releaseReady: boolean;
  lastRunTotal: number;
  lastRunPassed: number;
  lastRunFailed: number;
  lastRunAt?: string | null;
  criticalTotal: number;
  criticalPassed: number;
  qualityTotal: number;
  qualityPassed: number;
  qualityPassRate: number;
  qualityMinPassRate: number;
  gateViolations: string[];
}

export interface GoldenSuiteRun {
  id: string;
  total: number;
  passed: number;
  failed: number;
  errored: number;
  completed: number;
  status: "PENDING" | "RUNNING" | "COMPLETED" | "FAILED" | "CANCELLED";
  metrics: {
    k: number;
    recall_at_k: number;
    mrr_at_k: number;
    ndcg_at_k: number;
  };
  gate: {
    passed: boolean;
    critical_total: number;
    critical_passed: number;
    quality_total: number;
    quality_passed: number;
    quality_pass_rate: number;
    quality_min_pass_rate: number;
    violations: string[];
  };
  snapshot?: {
    prompt_version_id?: string | null;
    policy_version_id?: string | null;
    knowledge_generation_id?: string | null;
    embedding_profile_id: string;
    model_profile_id: string;
    system_prompt_version: string;
  } | null;
  attempt: number;
  workerId?: string | null;
  leaseExpiresAt?: string | null;
  heartbeatAt?: string | null;
  recoveryCount: number;
  recoveryEnqueuedAt?: string | null;
  cancelRequested: boolean;
  error?: string | null;
  results: {
    goldenCaseId: string;
    status: "PASSED" | "FAILED" | "ERROR";
    expectedBehavior: "ANSWER" | "HANDOFF" | "BLOCKED";
    category: GoldenCaseCategory;
    severity: GoldenCaseSeverity;
    actualBehavior?: "ANSWER" | "HANDOFF" | "BLOCKED" | null;
    behaviorMatches: boolean;
    sourcesMatch: boolean;
    mediaMatches: boolean;
    recallAtK?: number | null;
    reciprocalRank?: number | null;
    ndcgAtK?: number | null;
    reason?: string | null;
  }[];
  createdBy: string;
  createdAt: string;
  startedAt?: string | null;
  completedAt?: string | null;
}

export const finAiTestLabService = {
  async loadVersions(): Promise<{ prompts: VersionOption[]; policies: VersionOption[] }> {
    const [prompts, policies] = await Promise.all([
      apiClient.get<VersionOption[]>("/fin-ai/prompt-versions"),
      apiClient.get<VersionOption[]>("/fin-ai/policy-versions"),
    ]);
    return { prompts: prompts.data, policies: policies.data };
  },

  async listPromptVersions(): Promise<PromptVersion[]> {
    return (await apiClient.get<PromptVersion[]>("/fin-ai/prompt-versions")).data;
  },

  async createPrompt(persona: string, instructions: string, note?: string) {
    return (await apiClient.post<PromptVersion>("/fin-ai/prompt-versions", { persona, instructions, note })).data;
  },

  async updatePrompt(id: string, persona: string, instructions: string, note?: string) {
    return (await apiClient.put<PromptVersion>(`/fin-ai/prompt-versions/${id}`, { persona, instructions, note })).data;
  },

  async publishPrompt(id: string) {
    return (await apiClient.post<PromptVersion>(`/fin-ai/prompt-versions/${id}/publish`)).data;
  },

  async rollbackPrompt(id: string) {
    return (await apiClient.post<PromptVersion>(`/fin-ai/prompt-versions/${id}/rollback`)).data;
  },

  async listPolicyVersions(): Promise<PolicyVersion[]> {
    return (await apiClient.get<PolicyVersion[]>("/fin-ai/policy-versions")).data;
  },

  async createPolicy(rules: PolicyRule[], note?: string) {
    return (await apiClient.post<PolicyVersion>("/fin-ai/policy-versions", { rules, note })).data;
  },

  async updatePolicy(id: string, rules: PolicyRule[], note?: string) {
    return (await apiClient.put<PolicyVersion>(`/fin-ai/policy-versions/${id}`, { rules, note })).data;
  },

  async publishPolicy(id: string) {
    return (await apiClient.post<PolicyVersion>(`/fin-ai/policy-versions/${id}/publish`)).data;
  },

  async rollbackPolicy(id: string) {
    return (await apiClient.post<PolicyVersion>(`/fin-ai/policy-versions/${id}/rollback`)).data;
  },

  async simulatePolicy(id: string, stage: "PRE" | "POST", text: string) {
    return (await apiClient.post<PolicySimulationResult>(
      `/fin-ai/policy-versions/${id}/simulate`,
      { stage, text },
    )).data;
  },

  async listRuns(): Promise<TestLabRunRecord[]> {
    return (await apiClient.get<TestLabRunRecord[]>("/fin-ai/test-lab/runs")).data;
  },

  async run(
    question: string,
    messages: GoldenMessage[],
    promptVersionId?: string,
    policyVersionId?: string,
  ) {
    return (await apiClient.post<{ runId: string; result: TestLabResult }>("/fin-ai/test-lab/runs", {
      question,
      messages,
      prompt_version_id: promptVersionId || null,
      policy_version_id: policyVersionId || null,
      channel_type: "WEB_WIDGET",
    })).data;
  },

  async setFeedback(runId: string, feedback: TestLabFeedback) {
    return (await apiClient.post<TestLabRunRecord>(`/fin-ai/test-lab/runs/${runId}/feedback`, { feedback })).data;
  },

  async createGoldenCase(runId: string) {
    return apiClient.post(`/fin-ai/test-lab/runs/${runId}/golden-cases`);
  },

  async listGoldenCases(limit = 25, cursor?: string | null): Promise<GoldenCasePage> {
    return (await apiClient.get<GoldenCasePage>("/fin-ai/test-lab/golden-cases", {
      params: { limit, ...(cursor ? { cursor } : {}) },
    })).data;
  },

  async goldenSummary(): Promise<GoldenSuiteSummary> {
    return (await apiClient.get<GoldenSuiteSummary>("/fin-ai/test-lab/golden-cases/summary")).data;
  },

  async approveGoldenCase(goldenId: string): Promise<GoldenCase> {
    return (await apiClient.post<GoldenCase>(`/fin-ai/test-lab/golden-cases/${goldenId}/approve`)).data;
  },

  async updateGoldenCase(
    goldenId: string,
    category: GoldenCaseCategory,
    severity: GoldenCaseSeverity,
  ): Promise<GoldenCase> {
    return (await apiClient.patch<GoldenCase>(`/fin-ai/test-lab/golden-cases/${goldenId}`, {
      category,
      severity,
    })).data;
  },

  async runGoldenSuite(): Promise<GoldenSuiteRun> {
    return (await apiClient.post<GoldenSuiteRun>("/fin-ai/test-lab/golden-cases/runs")).data;
  },

  async getGoldenSuiteRun(runId: string): Promise<GoldenSuiteRun> {
    return (await apiClient.get<GoldenSuiteRun>(`/fin-ai/test-lab/golden-cases/runs/by-id/${runId}`)).data;
  },

  async cancelGoldenSuiteRun(runId: string): Promise<GoldenSuiteRun> {
    return (await apiClient.post<GoldenSuiteRun>(
      `/fin-ai/test-lab/golden-cases/runs/by-id/${runId}/cancel`,
    )).data;
  },

  async latestGoldenSuiteRun(): Promise<GoldenSuiteRun | null> {
    try {
      return (await apiClient.get<GoldenSuiteRun>("/fin-ai/test-lab/golden-cases/runs/latest")).data;
    } catch (error: unknown) {
      if ((error as { status?: number }).status === 404) return null;
      throw error;
    }
  },
};
