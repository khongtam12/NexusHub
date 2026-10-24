"""Versioned business response guidance for the generator prompt."""

from __future__ import annotations

from datetime import datetime
from enum import Enum
from uuid import UUID

from pydantic import BaseModel, Field, field_validator


class PromptVersionStatus(str, Enum):
    DRAFT = "DRAFT"
    PUBLISHED = "PUBLISHED"
    ARCHIVED = "ARCHIVED"


class PromptGuidanceInput(BaseModel):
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


class CreatePromptVersionRequest(PromptGuidanceInput):
    note: str | None = Field(default=None, max_length=500)


class ReplacePromptGuidanceRequest(PromptGuidanceInput):
    note: str | None = Field(default=None, max_length=500)


class PromptVersion(BaseModel):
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
