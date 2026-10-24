from __future__ import annotations

from datetime import datetime
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field

from app.domain.channels import ChannelType
from app.domain.evaluation.test_lab import (
    GoldenCaseStatus,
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

