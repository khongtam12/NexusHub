import { apiClient } from "@/services/api";

export type TestLabFeedback = "CORRECT" | "INCORRECT" | "NEEDS_REVIEW";
export type GoldenCaseCategory = "FAQ" | "PRODUCT" | "POLICY" | "AMBIGUITY" | "IMAGE" | "SAFETY" | "HANDOFF" | "OTHER";
export type GoldenCaseSeverity = "CRITICAL" | "QUALITY" | "EXPERIMENTAL";
export type PolicyAssertionAction = "ALLOW" | "BLOCK" | "FORCE_HANDOFF" | "REDACT";
export type PolicyAssertionStage = "PRE" | "POST";
export type GoldenSourceRequirement = "MUST_CITE" | "MUST_RETRIEVE" | "OPTIONAL";
export type GoldenSourceVersionMode = "EXACT" | "LATEST_PUBLISHED";
export type GoldenSourceFailureCode =
  | "SOURCE_NOT_ACTIVE"
  | "SOURCE_NOT_RETRIEVED"
  | "SOURCE_NOT_CITED"
  | "VERSION_MISMATCH";

export interface TestLabPolicyDecision {
  stage: PolicyAssertionStage;
  action: PolicyAssertionAction;
  matched_rule_code?: string | null;
  matched_rule_name?: string | null;
  matched_phrase?: string | null;
}

export interface GoldenPolicyExpectation {
  stage: PolicyAssertionStage;
  action: PolicyAssertionAction;
  required_rule_codes: string[];
  forbidden_rule_codes: string[];
  answer_allowed?: boolean | null;
  handoff_required?: boolean | null;
}

export interface GoldenJudgeEvaluation {
  status: "NOT_RUN" | "PASSED" | "FAILED" | "ERROR";
  correctness?: number | null;
  groundedness?: number | null;
  relevance?: number | null;
  policy_compliance?: number | null;
  reason?: string | null;
  provider?: string | null;
  model?: string | null;
  prompt_version?: string | null;
  profile?: {
    provider: string;
    model: string;
    base_url_fingerprint: string;
    prompt_version: string;
    prompt_hash: string;
    pass_threshold: number;
    route_fingerprint: string;
  } | null;
  latency_ms?: number | null;
  input_tokens?: number | null;
  output_tokens?: number | null;
  independent_from_generator: boolean;
  gate_mode: JudgeGateMode;
  error_code?: "PROVIDER_UNAVAILABLE" | "INVALID_RESPONSE" | "TIMEOUT" | "CONFIGURATION_ERROR" | "UNKNOWN" | null;
  error?: string | null;
}

export interface GoldenJudgeReview {
  verdict?: "AGREE" | "DISAGREE" | null;
  human_decision?: "PASS" | "FAIL" | "UNSURE" | null;
  judge_decision?: "PASSED" | "FAILED" | null;
  agreed?: boolean | null;
  disagreement_reason?: "FALSE_PASS" | "FALSE_FAIL" | "WRONG_GROUNDEDNESS" | "WRONG_POLICY_ASSESSMENT" | "INCOMPLETE_REFERENCE" | "OTHER" | null;
  note?: string | null;
  judge_profile_fingerprint?: string | null;
  judge_prompt_version?: string | null;
  judge_provider?: string | null;
  judge_model?: string | null;
  golden_case_category?: GoldenCaseCategory | null;
  golden_case_severity?: GoldenCaseSeverity | null;
  independent_from_generator?: boolean | null;
  reviewed_by: string;
  reviewed_at: string;
}

export interface JudgeCalibration {
  profile?: GoldenJudgeEvaluation["profile"];
  totalReviews: number;
  reviewed: number;
  agreed: number;
  disagreed: number;
  unsure: number;
  agreementRate: number;
  falsePasses: number;
  falseFails: number;
  criticalReviewed: number;
  criticalFalsePasses: number;
  independentReviewed: number;
  minimumReviews: number;
  minimumCriticalReviews: number;
  minimumAgreementRate: number;
  categoryCounts: Record<string, number>;
  requiredCategories: string[];
  eligibleForEnforcement: boolean;
  ineligibilityReasons: string[];
}

export type JudgeGateMode = "ADVISORY" | "SHADOW_ENFORCED" | "ENFORCED";

export interface JudgeEnforcementReadiness {
  config?: {
    id: string;
    mode: JudgeGateMode;
    pinned_profile?: GoldenJudgeEvaluation["profile"] | null;
    shadow_started_at?: string | null;
    updated_by: string;
    updated_at: string;
    reason: string;
  } | null;
  effectiveMode: JudgeGateMode;
  currentProfile: NonNullable<GoldenJudgeEvaluation["profile"]>;
  profileMatches: boolean;
  calibrationEligible: boolean;
  shadowEvidence: {
    completed_runs: number;
    evaluated_cases: number;
    would_block_cases: number;
    unavailable_cases: number;
    profile_mismatch_cases: number;
    provider_error_rate: number;
    minimum_runs: number;
    maximum_provider_error_rate: number;
  };
  canStartShadow: boolean;
  canEnforce: boolean;
  reasons: string[];
}

export interface JudgeEnforcementAudit {
  id: string;
  previousMode: JudgeGateMode;
  newMode: JudgeGateMode;
  previousProfileFingerprint?: string | null;
  newProfileFingerprint?: string | null;
  reason: string;
  changedBy: string;
  changedAt: string;
}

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
  title?: string | null;
  requirement?: GoldenSourceRequirement;
  version_mode?: GoldenSourceVersionMode;
}

export interface GoldenSourceDiagnostic {
  expected_source: GoldenExpectedSource;
  title?: string | null;
  active_in_snapshot?: boolean | null;
  retrieved: boolean;
  cited: boolean;
  version_matches: boolean;
  passed: boolean;
  failure_code?: GoldenSourceFailureCode | null;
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
  created_by: string;
  updated_by: string;
  created_at: string;
  updated_at: string;
  published_at?: string | null;
  published_by?: string | null;
  revision_of?: string | null;
  superseded_by?: string | null;
}

export interface PromptValidationIssue {
  code: string;
  level: "ERROR" | "WARNING" | "INFO";
  message: string;
  suggestion?: string | null;
}

export interface PromptValidation {
  valid: boolean;
  estimated_tokens: number;
  max_business_tokens: number;
  utilization_percent: number;
  will_truncate: boolean;
  retained_estimated_tokens: number;
  issues: PromptValidationIssue[];
}

export interface PromptReleaseEvidence {
  prompt_version_id: string;
  ready: boolean;
  latest_run_id?: string | null;
  last_run_at?: string | null;
  last_run_total: number;
  last_run_passed: number;
  baseline_id?: string | null;
  snapshot_changes: string[];
  violations: string[];
}

export interface PolicyRule {
  code: string;
  name?: string | null;
  description?: string | null;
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
  revision_of?: string | null;
  superseded_by?: string | null;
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
  media: {
    asset_id: string;
    url: string;
    content_type: string;
    source_chunk_id: string;
    confidence: number;
    page_number?: number | null;
    source_locator?: string | null;
    label?: string | null;
  }[];
  retrieved_count: number;
  safe_chunk_count: number;
  flagged_chunk_ids: string[];
  verification: Record<string, unknown>;
  policy_decisions: TestLabPolicyDecision[];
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
  expected_policy?: GoldenPolicyExpectation | null;
  reference_answer?: string | null;
  status: "DRAFT" | "APPROVED" | "ARCHIVED";
  created_by: string;
  created_at: string;
  approved_by?: string | null;
  approved_at?: string | null;
  revision_of?: string | null;
  superseded_by?: string | null;
  status_reason?: string | null;
  status_changed_by?: string | null;
  status_changed_at?: string | null;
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
  baselineId?: string | null;
  baselineRunId?: string | null;
  baselineApprovedBy?: string | null;
  baselineApprovedAt?: string | null;
  regression?: GoldenSuiteRegression | null;
  snapshotMatchesActive: boolean;
  caseSetMatchesCurrent: boolean;
  gateViolations: string[];
}

export interface GoldenMetricRegression {
  baseline: number;
  candidate: number;
  drop: number;
  max_drop: number;
  passed: boolean;
}

export interface GoldenSuiteRegression {
  baseline_id: string;
  baseline_run_id: string;
  comparable_suite: boolean;
  passed: boolean;
  quality_pass_rate: GoldenMetricRegression;
  recall_at_k: GoldenMetricRegression;
  mrr_at_k: GoldenMetricRegression;
  ndcg_at_k: GoldenMetricRegression;
  violations: string[];
}

export interface GoldenSuiteBaseline {
  id: string;
  runId: string;
  caseIds: string[];
  snapshot: NonNullable<GoldenSuiteRun["snapshot"]>;
  metrics: GoldenSuiteRun["metrics"];
  gate: GoldenSuiteRun["gate"];
  tolerance: {
    quality_pass_rate: number;
    recall_at_k: number;
    mrr_at_k: number;
    ndcg_at_k: number;
  };
  approvedBy: string;
  approvedAt: string;
  note?: string | null;
}

export interface GoldenSuiteBaselineAudit {
  id: string;
  previousBaselineId?: string | null;
  newBaselineId: string;
  previousRunId?: string | null;
  newRunId: string;
  previousTolerance?: GoldenSuiteBaseline["tolerance"] | null;
  newTolerance: GoldenSuiteBaseline["tolerance"];
  reason?: string | null;
  changedBy: string;
  changedAt: string;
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
    judge_mode: JudgeGateMode;
    judge_evaluated: number;
    judge_passed: number;
    judge_failed: number;
    judge_unavailable: number;
    judge_profile_mismatches: number;
    judge_would_block: number;
    violations: string[];
  };
  regression?: GoldenSuiteRegression | null;
  snapshot?: {
    prompt_version_id?: string | null;
    policy_version_id?: string | null;
    knowledge_generation_id?: string | null;
    embedding_profile_id: string;
    model_profile_id: string;
    system_prompt_version: string;
    knowledge_sources?: Record<string, string> | null;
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
    sourceDiagnostics: GoldenSourceDiagnostic[];
    mediaMatches: boolean;
    expectedPolicy?: GoldenPolicyExpectation | null;
    actualPolicyDecisions: TestLabPolicyDecision[];
    policyMatches: boolean;
    missingRequiredRuleCodes: string[];
    forbiddenMatchedRuleCodes: string[];
    policyViolations: string[];
    judge?: GoldenJudgeEvaluation | null;
    judgeReview?: GoldenJudgeReview | null;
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

  async validatePrompt(persona: string, instructions: string): Promise<PromptValidation> {
    return (await apiClient.post<PromptValidation>("/fin-ai/prompt-versions/validate", {
      persona,
      instructions,
    })).data;
  },

  async promptReleaseEvidence(id: string): Promise<PromptReleaseEvidence> {
    return (await apiClient.get<PromptReleaseEvidence>(
      `/fin-ai/prompt-versions/${id}/release-evidence`
    )).data;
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

  async createGoldenCase(runId: string): Promise<GoldenCase> {
    return (await apiClient.post<GoldenCase>(
      `/fin-ai/test-lab/runs/${runId}/golden-cases`,
    )).data;
  },

  async listGoldenCases(limit = 25, cursor?: string | null): Promise<GoldenCasePage> {
    return (await apiClient.get<GoldenCasePage>("/fin-ai/test-lab/golden-cases", {
      params: { limit, ...(cursor ? { cursor } : {}) },
    })).data;
  },

  async goldenSummary(candidatePromptVersionId?: string | null): Promise<GoldenSuiteSummary> {
    return (await apiClient.get<GoldenSuiteSummary>("/fin-ai/test-lab/golden-cases/summary", {
      params: candidatePromptVersionId
        ? { candidate_prompt_version_id: candidatePromptVersionId }
        : undefined,
    })).data;
  },

  async goldenBaseline(): Promise<GoldenSuiteBaseline | null> {
    return (await apiClient.get<GoldenSuiteBaseline | null>(
      "/fin-ai/test-lab/golden-cases/baseline",
    )).data;
  },

  async goldenBaselineHistory(): Promise<GoldenSuiteBaselineAudit[]> {
    return (await apiClient.get<GoldenSuiteBaselineAudit[]>(
      "/fin-ai/test-lab/golden-cases/baseline/history",
    )).data;
  },

  async approveGoldenCase(goldenId: string): Promise<GoldenCase> {
    return (await apiClient.post<GoldenCase>(`/fin-ai/test-lab/golden-cases/${goldenId}/approve`)).data;
  },

  async returnGoldenCaseToDraft(goldenId: string, reason: string): Promise<GoldenCase> {
    return (await apiClient.post<GoldenCase>(
      `/fin-ai/test-lab/golden-cases/${goldenId}/return-to-draft`,
      { reason },
    )).data;
  },

  async archiveGoldenCase(goldenId: string, reason: string): Promise<GoldenCase> {
    return (await apiClient.post<GoldenCase>(
      `/fin-ai/test-lab/golden-cases/${goldenId}/archive`,
      { reason },
    )).data;
  },

  async updateGoldenCase(
    goldenId: string,
    category: GoldenCaseCategory,
    severity: GoldenCaseSeverity,
    expectedPolicy?: GoldenPolicyExpectation | null,
    expectedSources?: GoldenExpectedSource[],
  ): Promise<GoldenCase> {
    return (await apiClient.patch<GoldenCase>(`/fin-ai/test-lab/golden-cases/${goldenId}`, {
      category,
      severity,
      expected_policy: expectedPolicy ?? null,
      ...(expectedSources === undefined ? {} : { expected_sources: expectedSources }),
    })).data;
  },

  async runGoldenSuite(candidate?: {
    prompt_version_id?: string | null;
    policy_version_id?: string | null;
    knowledge_generation_id?: string | null;
  }): Promise<GoldenSuiteRun> {
    return (await apiClient.post<GoldenSuiteRun>(
      "/fin-ai/test-lab/golden-cases/runs",
      candidate ?? {},
    )).data;
  },

  async goldenSuiteRunHistory(limit = 20): Promise<GoldenSuiteRun[]> {
    return (await apiClient.get<GoldenSuiteRun[]>(
      "/fin-ai/test-lab/golden-cases/runs",
      { params: { limit } },
    )).data;
  },

  async getGoldenSuiteRun(runId: string): Promise<GoldenSuiteRun> {
    return (await apiClient.get<GoldenSuiteRun>(`/fin-ai/test-lab/golden-cases/runs/by-id/${runId}`)).data;
  },

  async submitJudgeReview(
    runId: string,
    goldenCaseId: string,
    humanDecision: "PASS" | "FAIL" | "UNSURE",
    disagreementReason?: GoldenJudgeReview["disagreement_reason"],
    note?: string,
  ): Promise<GoldenJudgeReview> {
    return (await apiClient.post<GoldenJudgeReview>(
      `/fin-ai/test-lab/golden-cases/runs/by-id/${runId}/results/${goldenCaseId}/judge-review`,
      {
        humanDecision,
        disagreementReason: disagreementReason || null,
        note: note || null,
      },
    )).data;
  },

  async cancelGoldenSuiteRun(runId: string): Promise<GoldenSuiteRun> {
    return (await apiClient.post<GoldenSuiteRun>(
      `/fin-ai/test-lab/golden-cases/runs/by-id/${runId}/cancel`,
    )).data;
  },

  async approveGoldenSuiteBaseline(
    runId: string,
    maxDrop = 0.02,
    note?: string,
  ): Promise<GoldenSuiteBaseline> {
    return (await apiClient.post<GoldenSuiteBaseline>(
      `/fin-ai/test-lab/golden-cases/runs/by-id/${runId}/baseline`,
      {
        tolerance: {
          quality_pass_rate: maxDrop,
          recall_at_k: maxDrop,
          mrr_at_k: maxDrop,
          ndcg_at_k: maxDrop,
        },
        note: note || null,
      },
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
