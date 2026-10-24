from __future__ import annotations

from datetime import datetime
from uuid import UUID

from pydantic import BaseModel, Field, field_validator

from app.domain.policy import PolicyRule, PolicyRuleAction, PolicyStage, PolicyVersionStatus


class PolicyRuleRequest(BaseModel):
    code: str = Field(min_length=1, max_length=100, pattern=r"^[a-z0-9][a-z0-9_-]*$")
    stage: PolicyStage
    action: PolicyRuleAction
    phrases: list[str] = Field(min_length=1, max_length=50)
    priority: int = 0
    enabled: bool = True

    @field_validator("phrases")
    @classmethod
    def phrases_must_contain_text(cls, values: list[str]) -> list[str]:
        cleaned = list(dict.fromkeys(value.strip() for value in values if value.strip()))
        if not cleaned:
            raise ValueError("phrases must contain at least one non-empty value")
        return cleaned

    def to_domain(self) -> PolicyRule:
        return PolicyRule.model_validate(self.model_dump())


PolicyRuleInput = PolicyRuleRequest


class CreatePolicyVersionRequest(BaseModel):
    rules: list[PolicyRuleRequest] = Field(default_factory=list, max_length=200)
    note: str | None = Field(default=None, max_length=500)


class ReplacePolicyRulesRequest(BaseModel):
    rules: list[PolicyRuleRequest] = Field(max_length=200)
    note: str | None = Field(default=None, max_length=500)


class PolicyVersionResponse(BaseModel):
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
