from __future__ import annotations

from datetime import datetime
from enum import Enum
from uuid import UUID

from pydantic import BaseModel, Field

from app.domain.channels import ChannelType


class TestLabOutcome(str, Enum):
    ANSWER = "ANSWER"
    HANDOFF = "HANDOFF"
    BLOCKED = "BLOCKED"


class TestLabFeedback(str, Enum):
    CORRECT = "CORRECT"
    INCORRECT = "INCORRECT"
    NEEDS_REVIEW = "NEEDS_REVIEW"


class GoldenCaseStatus(str, Enum):
    DRAFT = "DRAFT"
    APPROVED = "APPROVED"


class GoldenEvaluationStatus(str, Enum):
    PASSED = "PASSED"
    FAILED = "FAILED"
    ERROR = "ERROR"


class TestLabRunSpec(BaseModel):
    question: str
    prompt_version_id: UUID | None = None
    policy_version_id: UUID | None = None
    channel_type: ChannelType = ChannelType.WEB_WIDGET


class TestLabCitation(BaseModel):
    chunk_id: UUID
    document_id: UUID
    score: float
    title: str | None = None
    section_title: str | None = None
    content_preview: str


class TestLabMedia(BaseModel):
    asset_id: str
    url: str
    content_type: str
    source_chunk_id: UUID
    confidence: float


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
    question: str
    expected_behavior: TestLabOutcome
    expected_document_ids: list[UUID] = Field(default_factory=list)
    expected_chunk_ids: list[UUID] = Field(default_factory=list)
    status: GoldenCaseStatus
    created_by: str
    created_at: datetime
    approved_by: str | None = None
    approved_at: datetime | None = None


class GoldenCaseEvaluation(BaseModel):
    golden_case_id: UUID
    status: GoldenEvaluationStatus
    expected_behavior: TestLabOutcome
    actual_behavior: TestLabOutcome | None = None
    expected_document_ids: list[UUID] = Field(default_factory=list)
    actual_document_ids: list[UUID] = Field(default_factory=list)
    behavior_matches: bool = False
    sources_match: bool = False
    reason: str | None = None


class GoldenSuiteRun(BaseModel):
    id: UUID
    tenant_id: UUID
    bot_version_id: UUID
    total: int
    passed: int
    failed: int
    errored: int
    results: list[GoldenCaseEvaluation] = Field(default_factory=list)
    created_by: str
    created_at: datetime
