"""Contracts for the non-delivery Fin AI Agent Test Lab."""

from __future__ import annotations

from enum import Enum
from datetime import datetime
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


class TestLabRunRequest(BaseModel):
    question: str = Field(min_length=1, max_length=4000)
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


class TestLabRunResponse(BaseModel):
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
    request: TestLabRunRequest
    result: TestLabRunResponse
    feedback: TestLabFeedback | None = None
    feedback_note: str | None = None
    feedback_by: str | None = None
    feedback_at: datetime | None = None


class SubmitTestLabFeedbackRequest(BaseModel):
    feedback: TestLabFeedback
    note: str | None = Field(default=None, max_length=1000)


class GoldenCase(BaseModel):
    id: UUID
    tenant_id: UUID
    bot_version_id: UUID
    source_run_id: UUID
    question: str
    expected_behavior: TestLabOutcome
    expected_document_ids: list[UUID] = Field(default_factory=list)
    expected_chunk_ids: list[UUID] = Field(default_factory=list)
    status: GoldenCaseStatus
    created_by: str
    created_at: datetime
    approved_by: str | None = None
    approved_at: datetime | None = None
