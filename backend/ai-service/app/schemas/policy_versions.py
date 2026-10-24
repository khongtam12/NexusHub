"""API and persistence contracts for versioned tenant policies."""

from __future__ import annotations

from datetime import datetime
from enum import Enum
from uuid import UUID

from pydantic import BaseModel, Field

from app.domain.policy import PolicyRule, PolicyRuleAction, PolicyStage


class PolicyVersionStatus(str, Enum):
    DRAFT = "DRAFT"
    PUBLISHED = "PUBLISHED"
    ARCHIVED = "ARCHIVED"


class PolicyRuleInput(PolicyRule):
    """API name retained for backwards-compatible OpenAPI contracts."""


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
    rules: list[PolicyRule]
    note: str | None = None
    created_by: str
    updated_by: str
    created_at: datetime
    updated_at: datetime
    published_at: datetime | None = None
    published_by: str | None = None
    rollback_of: UUID | None = None
