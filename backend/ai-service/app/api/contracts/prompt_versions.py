from __future__ import annotations

from datetime import datetime
from typing import Literal
from uuid import UUID

from pydantic import BaseModel, Field, field_validator

from app.domain.prompt_versions import PromptVersionStatus


class PromptGuidanceRequest(BaseModel):
    persona: str = Field(
        default="Trợ lý chăm sóc khách hàng thân thiện, ngắn gọn",
        min_length=3,
        max_length=200,
    )
    instructions: str = Field(min_length=1, max_length=6000)

    @field_validator("persona", "instructions")
    @classmethod
    def text_must_not_be_blank(cls, value: str) -> str:
        value = value.strip()
        if not value:
            raise ValueError("value must not be blank")
        return value


PromptGuidanceInput = PromptGuidanceRequest


class CreatePromptVersionRequest(PromptGuidanceRequest):
    note: str | None = Field(default=None, max_length=500)


class ReplacePromptGuidanceRequest(PromptGuidanceRequest):
    note: str | None = Field(default=None, max_length=500)


class PromptVersionResponse(BaseModel):
    id: UUID
    tenant_id: UUID
    bot_version_id: UUID
    version: int
    status: PromptVersionStatus
    persona: str
    instructions: str
    note: str | None = None
    created_by: str
    updated_by: str
    created_at: datetime
    updated_at: datetime
    published_at: datetime | None = None
    published_by: str | None = None
    rollback_of: UUID | None = None
    revision_of: UUID | None = None
    superseded_by: UUID | None = None


class PromptValidationIssueResponse(BaseModel):
    code: str
    level: Literal["ERROR", "WARNING", "INFO"]
    message: str
    suggestion: str | None = None


class PromptValidationResponse(BaseModel):
    valid: bool
    estimated_tokens: int
    max_business_tokens: int
    utilization_percent: float
    will_truncate: bool
    retained_estimated_tokens: int
    issues: list[PromptValidationIssueResponse] = Field(default_factory=list)


class PromptReleaseEvidenceResponse(BaseModel):
    prompt_version_id: UUID
    ready: bool
    latest_run_id: UUID | None = None
    last_run_at: datetime | None = None
    last_run_total: int = 0
    last_run_passed: int = 0
    baseline_id: UUID | None = None
    snapshot_changes: list[str] = Field(default_factory=list)
    violations: list[str] = Field(default_factory=list)

