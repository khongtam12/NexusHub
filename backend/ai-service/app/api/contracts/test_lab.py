from __future__ import annotations

from datetime import datetime
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, field_validator, model_validator

from app.domain.channels import ChannelType
from app.domain.context import ConversationMessage
from app.domain.evaluation.test_lab import (
    GoldenCaseCategory,
    GoldenCaseSeverity,
    GoldenCaseStatus,
    GoldenJudgeEvaluation,
    GoldenJudgeReview,
    HumanJudgeDecision,
    JudgeDisagreementReason,
    JudgeProfileSnapshot,
    JudgeEnforcementConfig,
    JudgeGateMode,
    JudgeShadowEvidence,
    JudgeReviewVerdict,
    GoldenPolicyExpectation,
    GoldenEvaluationStatus,
    GoldenExpectedSource,
    GoldenSourceDiagnostic,
    GoldenSuiteGate,
    GoldenSuiteBaselineAudit,
    GoldenSuiteRegression,
    GoldenSuiteMetrics,
    GoldenSuiteRunStatus,
    GoldenSuiteSnapshot,
    GoldenSuiteTolerance,
    TestLabFeedback,
    TestLabOutcome,
    TestLabPolicyDecision,
    TestLabResult,
    TestLabRunSpec,
)


class TestLabRunRequest(BaseModel):
    question: str = Field(default="", max_length=4000)
    messages: list[ConversationMessage] = Field(default_factory=list, max_length=30)
    prompt_version_id: UUID | None = None
    policy_version_id: UUID | None = None
    channel_type: ChannelType = ChannelType.WEB_WIDGET

    def to_spec(self) -> TestLabRunSpec:
        return TestLabRunSpec.model_validate(self.model_dump())


class SubmitTestLabFeedbackRequest(BaseModel):
    feedback: TestLabFeedback
    note: str | None = Field(default=None, max_length=1000)


class SubmitJudgeReviewRequest(BaseModel):
    human_decision: HumanJudgeDecision | None = Field(default=None, alias="humanDecision")
    # Legacy clients may continue to send AGREE/DISAGREE during the transition.
    verdict: JudgeReviewVerdict | None = None
    disagreement_reason: JudgeDisagreementReason | None = Field(
        default=None, alias="disagreementReason"
    )
    note: str | None = Field(default=None, max_length=1000)

    model_config = ConfigDict(populate_by_name=True)

    @model_validator(mode="after")
    def require_decision(self):
        if self.human_decision is None and self.verdict is None:
            raise ValueError("humanDecision or legacy verdict is required")
        return self


class JudgeCalibrationResponse(BaseModel):
    profile: JudgeProfileSnapshot | None = None
    total_reviews: int = Field(alias="totalReviews")
    reviewed: int
    agreed: int
    disagreed: int
    unsure: int
    agreement_rate: float = Field(alias="agreementRate")
    false_passes: int = Field(alias="falsePasses")
    false_fails: int = Field(alias="falseFails")
    critical_reviewed: int = Field(alias="criticalReviewed")
    critical_false_passes: int = Field(alias="criticalFalsePasses")
    independent_reviewed: int = Field(alias="independentReviewed")
    minimum_reviews: int = Field(alias="minimumReviews")
    minimum_critical_reviews: int = Field(alias="minimumCriticalReviews")
    minimum_agreement_rate: float = Field(alias="minimumAgreementRate")
    category_counts: dict[str, int] = Field(default_factory=dict, alias="categoryCounts")
    required_categories: list[str] = Field(default_factory=list, alias="requiredCategories")
    eligible_for_enforcement: bool = Field(alias="eligibleForEnforcement")
    ineligibility_reasons: list[str] = Field(
        default_factory=list, alias="ineligibilityReasons"
    )

    model_config = ConfigDict(populate_by_name=True)


class ChangeJudgeEnforcementRequest(BaseModel):
    target_mode: JudgeGateMode | None = Field(default=None, alias="targetMode")
    reason: str = Field(min_length=3, max_length=1000)

    model_config = ConfigDict(populate_by_name=True)


class JudgeEnforcementReadinessResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    config: JudgeEnforcementConfig | None = None
    effective_mode: JudgeGateMode = Field(alias="effectiveMode")
    current_profile: JudgeProfileSnapshot = Field(alias="currentProfile")
    profile_matches: bool = Field(alias="profileMatches")
    calibration_eligible: bool = Field(alias="calibrationEligible")
    shadow_evidence: JudgeShadowEvidence = Field(alias="shadowEvidence")
    can_start_shadow: bool = Field(alias="canStartShadow")
    can_enforce: bool = Field(alias="canEnforce")
    reasons: list[str] = Field(default_factory=list)


class JudgeEnforcementAuditResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    id: UUID
    previous_mode: JudgeGateMode = Field(alias="previousMode")
    new_mode: JudgeGateMode = Field(alias="newMode")
    previous_profile_fingerprint: str | None = Field(
        default=None, alias="previousProfileFingerprint"
    )
    new_profile_fingerprint: str | None = Field(
        default=None, alias="newProfileFingerprint"
    )
    reason: str
    changed_by: str = Field(alias="changedBy")
    changed_at: datetime = Field(alias="changedAt")


class UpdateGoldenCaseRequest(BaseModel):
    category: GoldenCaseCategory
    severity: GoldenCaseSeverity
    expected_policy: GoldenPolicyExpectation | None = None
    expected_sources: list[GoldenExpectedSource] | None = None


class ChangeGoldenCaseStatusRequest(BaseModel):
    reason: str = Field(min_length=3, max_length=1000)


class ApproveGoldenSuiteBaselineRequest(BaseModel):
    tolerance: GoldenSuiteTolerance = Field(default_factory=GoldenSuiteTolerance)
    note: str | None = Field(default=None, max_length=1000)


class RunGoldenSuiteRequest(BaseModel):
    """Optional candidate versions to freeze into the evaluation snapshot."""

    prompt_version_id: UUID | None = None
    policy_version_id: UUID | None = None
    knowledge_generation_id: UUID | None = None


class TestLabRunCreatedResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    run_id: UUID = Field(alias="runId")
    result: TestLabResult


class TestLabRunRecordResponse(BaseModel):
    id: UUID
    tenant_id: UUID
    bot_version_id: UUID
    created_by: str
    created_at: datetime
    request: TestLabRunSpec
    result: TestLabResult
    feedback: TestLabFeedback | None = None
    feedback_note: str | None = None
    feedback_by: str | None = None
    feedback_at: datetime | None = None


class GoldenCaseResponse(BaseModel):
    id: UUID
    tenant_id: UUID
    bot_version_id: UUID
    source_run_id: UUID | None = None
    source_trace_id: UUID | None = None
    question: str
    messages: list[ConversationMessage] = Field(default_factory=list)
    category: GoldenCaseCategory
    severity: GoldenCaseSeverity
    expected_behavior: TestLabOutcome
    expected_sources: list[GoldenExpectedSource] = Field(default_factory=list)
    expected_media_asset_ids: list[str] = Field(default_factory=list)
    expected_document_ids: list[UUID] = Field(default_factory=list)
    expected_chunk_ids: list[UUID] = Field(default_factory=list)
    expected_policy: GoldenPolicyExpectation | None = None
    reference_answer: str | None = None
    status: GoldenCaseStatus
    created_by: str
    created_at: datetime
    updated_by: str | None = None
    updated_at: datetime | None = None
    approved_by: str | None = None
    approved_at: datetime | None = None
    revision_of: UUID | None = None
    superseded_by: UUID | None = None
    status_reason: str | None = None
    status_changed_by: str | None = None
    status_changed_at: datetime | None = None


class GoldenCasePageResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    items: list[GoldenCaseResponse]
    next_cursor: str | None = Field(default=None, alias="nextCursor")
    has_more: bool = Field(alias="hasMore")


class GoldenSuiteSummaryResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    total: int
    draft: int
    approved: int
    suite_ready: bool = Field(alias="suiteReady")
    release_ready: bool = Field(alias="releaseReady")
    last_run_total: int = Field(default=0, alias="lastRunTotal")
    last_run_passed: int = Field(default=0, alias="lastRunPassed")
    last_run_failed: int = Field(default=0, alias="lastRunFailed")
    last_run_at: datetime | None = Field(default=None, alias="lastRunAt")
    critical_total: int = Field(default=0, alias="criticalTotal")
    critical_passed: int = Field(default=0, alias="criticalPassed")
    quality_total: int = Field(default=0, alias="qualityTotal")
    quality_passed: int = Field(default=0, alias="qualityPassed")
    quality_pass_rate: float = Field(default=0.0, alias="qualityPassRate")
    quality_min_pass_rate: float = Field(default=0.9, alias="qualityMinPassRate")
    baseline_id: UUID | None = Field(default=None, alias="baselineId")
    baseline_run_id: UUID | None = Field(default=None, alias="baselineRunId")
    baseline_approved_by: str | None = Field(default=None, alias="baselineApprovedBy")
    baseline_approved_at: datetime | None = Field(default=None, alias="baselineApprovedAt")
    regression: GoldenSuiteRegression | None = None
    snapshot_matches_active: bool = Field(default=False, alias="snapshotMatchesActive")
    case_set_matches_current: bool = Field(default=False, alias="caseSetMatchesCurrent")
    gate_violations: list[str] = Field(default_factory=list, alias="gateViolations")


class GoldenCaseEvaluationResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    golden_case_id: UUID = Field(alias="goldenCaseId")
    status: GoldenEvaluationStatus
    expected_behavior: TestLabOutcome = Field(alias="expectedBehavior")
    category: GoldenCaseCategory
    severity: GoldenCaseSeverity
    actual_behavior: TestLabOutcome | None = Field(default=None, alias="actualBehavior")
    expected_sources: list[GoldenExpectedSource] = Field(default_factory=list, alias="expectedSources")
    actual_sources: list[GoldenExpectedSource] = Field(default_factory=list, alias="actualSources")
    source_diagnostics: list[GoldenSourceDiagnostic] = Field(
        default_factory=list, alias="sourceDiagnostics"
    )
    expected_media_asset_ids: list[str] = Field(default_factory=list, alias="expectedMediaAssetIds")
    actual_media_asset_ids: list[str] = Field(default_factory=list, alias="actualMediaAssetIds")
    expected_document_ids: list[UUID] = Field(default_factory=list, alias="expectedDocumentIds")
    actual_document_ids: list[UUID] = Field(default_factory=list, alias="actualDocumentIds")
    behavior_matches: bool = Field(alias="behaviorMatches")
    sources_match: bool = Field(alias="sourcesMatch")
    media_matches: bool = Field(alias="mediaMatches")
    expected_policy: GoldenPolicyExpectation | None = Field(default=None, alias="expectedPolicy")
    actual_policy_decisions: list[TestLabPolicyDecision] = Field(default_factory=list, alias="actualPolicyDecisions")
    policy_matches: bool = Field(default=True, alias="policyMatches")
    missing_required_rule_codes: list[str] = Field(default_factory=list, alias="missingRequiredRuleCodes")
    forbidden_matched_rule_codes: list[str] = Field(default_factory=list, alias="forbiddenMatchedRuleCodes")
    policy_violations: list[str] = Field(default_factory=list, alias="policyViolations")
    judge: GoldenJudgeEvaluation | None = None
    judge_review: GoldenJudgeReview | None = Field(default=None, alias="judgeReview")
    recall_at_k: float | None = Field(default=None, alias="recallAtK")
    reciprocal_rank: float | None = Field(default=None, alias="reciprocalRank")
    ndcg_at_k: float | None = Field(default=None, alias="ndcgAtK")
    reason: str | None = None

    @model_validator(mode="after")
    def hide_internal_errors(self):
        if self.status is GoldenEvaluationStatus.ERROR and self.reason:
            self.reason = "This question could not be evaluated. Please try again."
        if self.judge is not None and self.judge.error:
            self.judge = self.judge.model_copy(update={"error": None})
        return self


class GoldenSuiteRunResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    id: UUID
    total: int
    passed: int
    failed: int
    errored: int
    completed: int
    status: GoldenSuiteRunStatus
    results: list[GoldenCaseEvaluationResponse]
    metrics: GoldenSuiteMetrics
    gate: GoldenSuiteGate
    regression: GoldenSuiteRegression | None = None
    snapshot: GoldenSuiteSnapshot | None = None
    attempt: int = 0
    worker_id: str | None = Field(default=None, alias="workerId")
    lease_expires_at: datetime | None = Field(default=None, alias="leaseExpiresAt")
    heartbeat_at: datetime | None = Field(default=None, alias="heartbeatAt")
    recovery_count: int = Field(default=0, alias="recoveryCount")
    recovery_enqueued_at: datetime | None = Field(default=None, alias="recoveryEnqueuedAt")
    cancel_requested: bool = Field(default=False, alias="cancelRequested")
    error: str | None = None

    @field_validator("error", mode="before")
    @classmethod
    def safe_run_error(cls, value: object) -> str | None:
        if value is None or value == "":
            return None
        return "The test could not be completed. Please try again or contact support."

    created_by: str = Field(alias="createdBy")
    created_at: datetime = Field(alias="createdAt")
    started_at: datetime | None = Field(default=None, alias="startedAt")
    completed_at: datetime | None = Field(default=None, alias="completedAt")


class GoldenSuiteBaselineResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    id: UUID
    run_id: UUID = Field(alias="runId")
    case_ids: list[UUID] = Field(default_factory=list, alias="caseIds")
    snapshot: GoldenSuiteSnapshot
    metrics: GoldenSuiteMetrics
    gate: GoldenSuiteGate
    tolerance: GoldenSuiteTolerance
    approved_by: str = Field(alias="approvedBy")
    approved_at: datetime = Field(alias="approvedAt")
    note: str | None = None


class GoldenSuiteBaselineAuditResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    id: UUID
    previous_baseline_id: UUID | None = Field(default=None, alias="previousBaselineId")
    new_baseline_id: UUID = Field(alias="newBaselineId")
    previous_run_id: UUID | None = Field(default=None, alias="previousRunId")
    new_run_id: UUID = Field(alias="newRunId")
    previous_tolerance: GoldenSuiteTolerance | None = Field(default=None, alias="previousTolerance")
    new_tolerance: GoldenSuiteTolerance = Field(alias="newTolerance")
    reason: str | None = None
    changed_by: str = Field(alias="changedBy")
    changed_at: datetime = Field(alias="changedAt")
