from __future__ import annotations

from datetime import datetime
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field

from app.domain.channels import ChannelType
from app.domain.evaluation.test_lab import (
    GoldenCaseStatus,
    GoldenEvaluationStatus,
    TestLabFeedback,
    TestLabOutcome,
    TestLabResult,
    TestLabRunSpec,
)


class TestLabRunRequest(BaseModel):
    question: str = Field(min_length=1, max_length=4000)
    prompt_version_id: UUID | None = None
    policy_version_id: UUID | None = None
    channel_type: ChannelType = ChannelType.WEB_WIDGET

    def to_spec(self) -> TestLabRunSpec:
        return TestLabRunSpec.model_validate(self.model_dump())


class SubmitTestLabFeedbackRequest(BaseModel):
    feedback: TestLabFeedback
    note: str | None = Field(default=None, max_length=1000)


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
    expected_behavior: TestLabOutcome
    expected_document_ids: list[UUID] = Field(default_factory=list)
    expected_chunk_ids: list[UUID] = Field(default_factory=list)
    status: GoldenCaseStatus
    created_by: str
    created_at: datetime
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


class GoldenCaseEvaluationResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    golden_case_id: UUID = Field(alias="goldenCaseId")
    status: GoldenEvaluationStatus
    expected_behavior: TestLabOutcome = Field(alias="expectedBehavior")
    actual_behavior: TestLabOutcome | None = Field(default=None, alias="actualBehavior")
    expected_document_ids: list[UUID] = Field(default_factory=list, alias="expectedDocumentIds")
    actual_document_ids: list[UUID] = Field(default_factory=list, alias="actualDocumentIds")
    behavior_matches: bool = Field(alias="behaviorMatches")
    sources_match: bool = Field(alias="sourcesMatch")
    reason: str | None = None


class GoldenSuiteRunResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    id: UUID
    total: int
    passed: int
    failed: int
    errored: int
    results: list[GoldenCaseEvaluationResponse]
    created_by: str = Field(alias="createdBy")
    created_at: datetime = Field(alias="createdAt")
