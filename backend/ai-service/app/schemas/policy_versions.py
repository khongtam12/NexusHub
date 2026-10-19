"""API and persistence contracts for versioned tenant policies."""

from __future__ import annotations

from datetime import datetime
from enum import Enum
from typing import Any
from uuid import UUID

from pydantic import BaseModel, Field, field_validator


class PolicyVersionStatus(str, Enum):
    DRAFT = "DRAFT"
    PUBLISHED = "PUBLISHED"
    ARCHIVED = "ARCHIVED"


class PolicyRuleInput(BaseModel):
    code: str = Field(min_length=1, max_length=100, pattern=r"^[a-z0-9][a-z0-9_-]*$")
    stage: str = Field(pattern=r"^(PRE|POST)$")
    action: str = Field(pattern=r"^(BLOCK|FORCE_HANDOFF|REDACT)$")
    phrases: list[str] = Field(min_length=1, max_length=50)
    priority: int = 0
    enabled: bool = True

    @field_validator("phrases")
    @classmethod
    def phrases_must_contain_text(cls, values: list[str]) -> list[str]:
        cleaned = [value.strip() for value in values if value.strip()]
        if not cleaned:
            raise ValueError("phrases must contain at least one non-empty value")
        return cleaned


class CreatePolicyVersionRequest(BaseModel):
    rules: list[PolicyRuleInput] = Field(default_factory=list, max_length=200)
    note: str | None = Field(default=None, max_length=500)


class ReplacePolicyRulesRequest(BaseModel):
    rules: list[PolicyRuleInput] = Field(max_length=200)
    note: str | None = Field(default=None, max_length=500)


class PolicyVersion(BaseModel):
    id: UUID
    tenant_id: UUID
    bot_version_id: UUID
    version: int
    status: PolicyVersionStatus
    rules: list[dict[str, Any]]
    note: str | None = None
    created_by: str
    updated_by: str
    created_at: datetime
    updated_at: datetime
    published_at: datetime | None = None
    published_by: str | None = None
    rollback_of: UUID | None = None
