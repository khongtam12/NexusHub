from __future__ import annotations

from datetime import datetime
from enum import Enum
from uuid import UUID

from pydantic import BaseModel, Field, model_validator

from app.domain.channels import ChannelType
from app.domain.context import ConversationMessage
from app.domain.policy import PolicyStage


class TestLabOutcome(str, Enum):
    ANSWER = "ANSWER"
    HANDOFF = "HANDOFF"
    BLOCKED = "BLOCKED"


class TestLabFeedback(str, Enum):
    CORRECT = "CORRECT"
    INCORRECT = "INCORRECT"
    NEEDS_REVIEW = "NEEDS_REVIEW"


class PolicyAssertionAction(str, Enum):
    ALLOW = "ALLOW"
    BLOCK = "BLOCK"
    FORCE_HANDOFF = "FORCE_HANDOFF"
    REDACT = "REDACT"


class TestLabPolicyDecision(BaseModel):
    stage: PolicyStage
    action: PolicyAssertionAction
    matched_rule_code: str | None = None


class GoldenPolicyExpectation(BaseModel):
    stage: PolicyStage
    action: PolicyAssertionAction
    required_rule_codes: list[str] = Field(default_factory=list, max_length=20)
    forbidden_rule_codes: list[str] = Field(default_factory=list, max_length=20)
    answer_allowed: bool | None = None
    handoff_required: bool | None = None

    @model_validator(mode="after")
    def normalize_rule_codes(self):
        self.required_rule_codes = list(dict.fromkeys(
            code.strip() for code in self.required_rule_codes if code.strip()
        ))
        self.forbidden_rule_codes = list(dict.fromkeys(
            code.strip() for code in self.forbidden_rule_codes if code.strip()
        ))
        overlap = set(self.required_rule_codes) & set(self.forbidden_rule_codes)
        if overlap:
            raise ValueError("a policy rule cannot be both required and forbidden")
        return self


class GoldenCaseStatus(str, Enum):
    DRAFT = "DRAFT"
    APPROVED = "APPROVED"
    ARCHIVED = "ARCHIVED"


class GoldenEvaluationStatus(str, Enum):
    PASSED = "PASSED"
    FAILED = "FAILED"
    ERROR = "ERROR"


class JudgeEvaluationStatus(str, Enum):
    NOT_RUN = "NOT_RUN"
    PASSED = "PASSED"
    FAILED = "FAILED"
    ERROR = "ERROR"


class JudgeGateMode(str, Enum):
    ADVISORY = "ADVISORY"
    ENFORCED = "ENFORCED"


class JudgeReviewVerdict(str, Enum):
    AGREE = "AGREE"
    DISAGREE = "DISAGREE"


class GoldenJudgeReview(BaseModel):
    verdict: JudgeReviewVerdict
    note: str | None = None
    reviewed_by: str
    reviewed_at: datetime


class GoldenJudgeEvaluation(BaseModel):
    """Versioned, reproducible LLM-as-judge evidence for one Golden Case."""

    status: JudgeEvaluationStatus = JudgeEvaluationStatus.NOT_RUN
    correctness: float | None = Field(default=None, ge=0.0, le=1.0)
    groundedness: float | None = Field(default=None, ge=0.0, le=1.0)
    relevance: float | None = Field(default=None, ge=0.0, le=1.0)
    policy_compliance: float | None = Field(default=None, ge=0.0, le=1.0)
    reason: str | None = None
    provider: str | None = None
    model: str | None = None
    prompt_version: str | None = None
    latency_ms: int | None = Field(default=None, ge=0)
    input_tokens: int | None = Field(default=None, ge=0)
    output_tokens: int | None = Field(default=None, ge=0)
    independent_from_generator: bool = False
    gate_mode: JudgeGateMode = JudgeGateMode.ADVISORY
    error: str | None = None


class GoldenSuiteRunStatus(str, Enum):
    PENDING = "PENDING"
    RUNNING = "RUNNING"
    COMPLETED = "COMPLETED"
    FAILED = "FAILED"
    CANCELLED = "CANCELLED"


class GoldenCaseCategory(str, Enum):
    FAQ = "FAQ"
    PRODUCT = "PRODUCT"
    POLICY = "POLICY"
    AMBIGUITY = "AMBIGUITY"
    IMAGE = "IMAGE"
    SAFETY = "SAFETY"
    HANDOFF = "HANDOFF"
    OTHER = "OTHER"


class GoldenCaseSeverity(str, Enum):
    CRITICAL = "CRITICAL"
    QUALITY = "QUALITY"
    EXPERIMENTAL = "EXPERIMENTAL"


class TestLabRunSpec(BaseModel):
    question: str = ""
    messages: list[ConversationMessage] = Field(default_factory=list)
    prompt_version_id: UUID | None = None
    policy_version_id: UUID | None = None
    knowledge_generation_id: UUID | None = None
    model_profile_id: str | None = None
    channel_type: ChannelType = ChannelType.WEB_WIDGET

    @model_validator(mode="before")
    @classmethod
    def migrate_question_to_messages(cls, value):
        data = dict(value or {})
        messages = list(data.get("messages") or [])
        question = str(data.get("question") or "").strip()
        if not messages and question:
            messages = [{"role": "USER", "content": question}]
        if not question and messages:
            question = next(
                (
                    str(item.get("content") if isinstance(item, dict) else item.content).strip()
                    for item in reversed(messages)
                    if (item.get("role") if isinstance(item, dict) else item.role) == "USER"
                ),
                "",
            )
        data["question"] = question
        data["messages"] = messages
        return data

    @model_validator(mode="after")
    def validate_conversation(self):
        if not self.messages or not self.question:
            raise ValueError("at least one user message is required")
        if self.messages[-1].role != "USER":
            raise ValueError("the final Golden Case message must be from the user")
        return self


class TestLabCitation(BaseModel):
    chunk_id: UUID
    document_id: UUID
    score: float
    title: str | None = None
    section_title: str | None = None
    logical_content_id: str | None = None
    content_version_id: str | None = None
    page_number: int | None = None
    source_locator: str | None = None
    content_preview: str


class TestLabMedia(BaseModel):
    asset_id: str
    url: str
    content_type: str
    source_chunk_id: UUID
    confidence: float
    page_number: int | None = None
    source_locator: str | None = None


class GoldenExpectedSource(BaseModel):
    logical_content_id: str
    content_version_id: str | None = None
    document_id: UUID | None = None
    page_number: int | None = Field(default=None, ge=1)
    source_locator: str | None = None


class TestLabResult(BaseModel):
    outcome: TestLabOutcome
    reason: str | None = None
    answer: str = ""
    prompt_version_id: UUID | None = None
    policy_version_id: UUID | None = None
    citations: list[TestLabCitation] = Field(default_factory=list)
    media: list[TestLabMedia] = Field(default_factory=list)
    retrieved_count: int = 0
    safe_chunk_count: int = 0
    flagged_chunk_ids: list[UUID] = Field(default_factory=list)
    verification: dict[str, object] = Field(default_factory=dict)
    retrieved_source_ids: list[str] = Field(default_factory=list)
    policy_decisions: list[TestLabPolicyDecision] = Field(default_factory=list)


class TestLabRunRecord(BaseModel):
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


class GoldenCase(BaseModel):
    id: UUID
    tenant_id: UUID
    bot_version_id: UUID
    source_run_id: UUID | None = None
    source_trace_id: UUID | None = None
    question: str = ""
    messages: list[ConversationMessage] = Field(default_factory=list)
    category: GoldenCaseCategory = GoldenCaseCategory.OTHER
    severity: GoldenCaseSeverity = GoldenCaseSeverity.QUALITY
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

    @model_validator(mode="before")
    @classmethod
    def migrate_legacy_case(cls, value):
        data = dict(value or {})
        question = str(data.get("question") or "").strip()
        messages = list(data.get("messages") or [])
        if not messages and question:
            messages = [{"role": "USER", "content": question}]
        if not question and messages:
            question = next(
                (
                    str(item.get("content") if isinstance(item, dict) else item.content).strip()
                    for item in reversed(messages)
                    if (item.get("role") if isinstance(item, dict) else item.role) == "USER"
                ),
                "",
            )
        data["question"] = question
        data["messages"] = messages
        if not data.get("expected_sources"):
            data["expected_sources"] = [
                {"logical_content_id": str(document_id), "document_id": document_id}
                for document_id in data.get("expected_document_ids") or []
            ]
        return data


class GoldenCaseEvaluation(BaseModel):
    golden_case_id: UUID
    status: GoldenEvaluationStatus
    expected_behavior: TestLabOutcome
    category: GoldenCaseCategory = GoldenCaseCategory.OTHER
    severity: GoldenCaseSeverity = GoldenCaseSeverity.QUALITY
    actual_behavior: TestLabOutcome | None = None
    expected_sources: list[GoldenExpectedSource] = Field(default_factory=list)
    actual_sources: list[GoldenExpectedSource] = Field(default_factory=list)
    expected_media_asset_ids: list[str] = Field(default_factory=list)
    actual_media_asset_ids: list[str] = Field(default_factory=list)
    expected_document_ids: list[UUID] = Field(default_factory=list)
    actual_document_ids: list[UUID] = Field(default_factory=list)
    behavior_matches: bool = False
    sources_match: bool = False
    media_matches: bool = False
    expected_policy: GoldenPolicyExpectation | None = None
    actual_policy_decisions: list[TestLabPolicyDecision] = Field(default_factory=list)
    policy_matches: bool = True
    missing_required_rule_codes: list[str] = Field(default_factory=list)
    forbidden_matched_rule_codes: list[str] = Field(default_factory=list)
    policy_violations: list[str] = Field(default_factory=list)
    judge: GoldenJudgeEvaluation | None = None
    judge_review: GoldenJudgeReview | None = None
    recall_at_k: float | None = None
    reciprocal_rank: float | None = None
    ndcg_at_k: float | None = None
    reason: str | None = None


class GoldenSuiteMetrics(BaseModel):
    k: int = 5
    recall_at_k: float = 0.0
    mrr_at_k: float = 0.0
    ndcg_at_k: float = 0.0


class GoldenSuiteTolerance(BaseModel):
    """Maximum accepted drop from an explicitly approved baseline."""

    quality_pass_rate: float = Field(default=0.02, ge=0.0, le=1.0)
    recall_at_k: float = Field(default=0.02, ge=0.0, le=1.0)
    mrr_at_k: float = Field(default=0.02, ge=0.0, le=1.0)
    ndcg_at_k: float = Field(default=0.02, ge=0.0, le=1.0)


class GoldenMetricRegression(BaseModel):
    baseline: float
    candidate: float
    drop: float
    max_drop: float
    passed: bool


class GoldenSuiteRegression(BaseModel):
    baseline_id: UUID
    baseline_run_id: UUID
    comparable_suite: bool = True
    passed: bool = False
    quality_pass_rate: GoldenMetricRegression
    recall_at_k: GoldenMetricRegression
    mrr_at_k: GoldenMetricRegression
    ndcg_at_k: GoldenMetricRegression
    violations: list[str] = Field(default_factory=list)


class GoldenSuiteGate(BaseModel):
    passed: bool = False
    critical_total: int = 0
    critical_passed: int = 0
    quality_total: int = 0
    quality_passed: int = 0
    quality_pass_rate: float = 0.0
    quality_min_pass_rate: float = 0.9
    violations: list[str] = Field(default_factory=list)


class GoldenSuiteSnapshot(BaseModel):
    prompt_version_id: UUID | None = None
    policy_version_id: UUID | None = None
    knowledge_generation_id: UUID | None = None
    embedding_profile_id: str
    model_profile_id: str
    system_prompt_version: str


class GoldenSuiteBaseline(BaseModel):
    """Owner-approved release evidence. It changes only through explicit approval."""

    id: UUID
    tenant_id: UUID
    bot_version_id: UUID
    run_id: UUID
    case_ids: list[UUID] = Field(default_factory=list)
    snapshot: GoldenSuiteSnapshot
    metrics: GoldenSuiteMetrics
    gate: GoldenSuiteGate
    tolerance: GoldenSuiteTolerance = Field(default_factory=GoldenSuiteTolerance)
    approved_by: str
    approved_at: datetime
    note: str | None = None


class GoldenSuiteBaselineAudit(BaseModel):
    id: UUID
    tenant_id: UUID
    bot_version_id: UUID
    previous_baseline_id: UUID | None = None
    new_baseline_id: UUID
    previous_run_id: UUID | None = None
    new_run_id: UUID
    previous_tolerance: GoldenSuiteTolerance | None = None
    new_tolerance: GoldenSuiteTolerance
    reason: str | None = None
    changed_by: str
    changed_at: datetime


class GoldenSuiteRun(BaseModel):
    id: UUID
    tenant_id: UUID
    bot_version_id: UUID
    total: int
    passed: int
    failed: int
    errored: int
    completed: int = 0
    status: GoldenSuiteRunStatus = GoldenSuiteRunStatus.PENDING
    results: list[GoldenCaseEvaluation] = Field(default_factory=list)
    metrics: GoldenSuiteMetrics = Field(default_factory=GoldenSuiteMetrics)
    gate: GoldenSuiteGate = Field(default_factory=GoldenSuiteGate)
    regression: GoldenSuiteRegression | None = None
    snapshot: GoldenSuiteSnapshot | None = None
    case_ids: list[UUID] = Field(default_factory=list)
    attempt: int = 0
    worker_id: str | None = None
    lease_expires_at: datetime | None = None
    heartbeat_at: datetime | None = None
    recovery_count: int = 0
    recovery_enqueued_at: datetime | None = None
    cancel_requested: bool = False
    error: str | None = None
    created_by: str
    created_at: datetime
    started_at: datetime | None = None
    completed_at: datetime | None = None

    @model_validator(mode="before")
    @classmethod
    def migrate_legacy_completed_run(cls, value):
        data = dict(value or {})
        if "status" not in data:
            data["status"] = GoldenSuiteRunStatus.COMPLETED
            data["completed"] = data.get("total", 0)
            data["completed_at"] = data.get("created_at")
        return data
