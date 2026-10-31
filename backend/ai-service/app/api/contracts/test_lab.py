from __future__ import annotations

from datetime import datetime
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field

from app.domain.channels import ChannelType
from app.domain.context import ConversationMessage
from app.domain.evaluation.test_lab import (
    GoldenCaseCategory,
    GoldenCaseSeverity,
    GoldenCaseStatus,
    GoldenEvaluationStatus,
    GoldenExpectedSource,
    GoldenSuiteGate,
    GoldenSuiteMetrics,
    GoldenSuiteRunStatus,
    GoldenSuiteSnapshot,
    TestLabFeedback,
    TestLabOutcome,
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


class UpdateGoldenCaseRequest(BaseModel):
    category: GoldenCaseCategory
    severity: GoldenCaseSeverity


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
    status: GoldenCaseStatus
    created_by: str
    created_at: datetime
    updated_by: str | None = None
    updated_at: datetime | None = None
    approved_by: str | None = None
    approved_at: datetime | None = None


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
    expected_media_asset_ids: list[str] = Field(default_factory=list, alias="expectedMediaAssetIds")
    actual_media_asset_ids: list[str] = Field(default_factory=list, alias="actualMediaAssetIds")
    expected_document_ids: list[UUID] = Field(default_factory=list, alias="expectedDocumentIds")
    actual_document_ids: list[UUID] = Field(default_factory=list, alias="actualDocumentIds")
    behavior_matches: bool = Field(alias="behaviorMatches")
    sources_match: bool = Field(alias="sourcesMatch")
    media_matches: bool = Field(alias="mediaMatches")
    recall_at_k: float | None = Field(default=None, alias="recallAtK")
    reciprocal_rank: float | None = Field(default=None, alias="reciprocalRank")
    ndcg_at_k: float | None = Field(default=None, alias="ndcgAtK")
    reason: str | None = None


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
    snapshot: GoldenSuiteSnapshot | None = None
    attempt: int = 0
    worker_id: str | None = Field(default=None, alias="workerId")
    lease_expires_at: datetime | None = Field(default=None, alias="leaseExpiresAt")
    heartbeat_at: datetime | None = Field(default=None, alias="heartbeatAt")
    recovery_count: int = Field(default=0, alias="recoveryCount")
    recovery_enqueued_at: datetime | None = Field(default=None, alias="recoveryEnqueuedAt")
    cancel_requested: bool = Field(default=False, alias="cancelRequested")
    error: str | None = None
    created_by: str = Field(alias="createdBy")
    created_at: datetime = Field(alias="createdAt")
    started_at: datetime | None = Field(default=None, alias="startedAt")
    completed_at: datetime | None = Field(default=None, alias="completedAt")
