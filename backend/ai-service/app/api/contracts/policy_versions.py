from __future__ import annotations

from datetime import datetime
from uuid import UUID

from pydantic import BaseModel, Field, field_validator, model_validator

from app.domain.policy import PolicyRule, PolicyRuleAction, PolicyStage, PolicyVersionStatus


class PolicyRuleRequest(BaseModel):
    code: str = Field(min_length=1, max_length=100, pattern=r"^[a-z0-9][a-z0-9_-]*$")
    name: str | None = Field(default=None, max_length=120)
    description: str | None = Field(default=None, max_length=500)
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

    @model_validator(mode="after")
    def use_the_runtime_stage_for_the_selected_action(self):
        self.stage = PolicyStage.POST if self.action is PolicyRuleAction.REDACT else PolicyStage.PRE
        self.name = self.name.strip() if self.name else None
        self.description = self.description.strip() if self.description else None
        return self

    def to_domain(self) -> PolicyRule:
        return PolicyRule.model_validate(self.model_dump())


PolicyRuleInput = PolicyRuleRequest


class CreatePolicyVersionRequest(BaseModel):
    rules: list[PolicyRuleRequest] = Field(default_factory=list, max_length=200)
    note: str | None = Field(default=None, max_length=500)

    @model_validator(mode="after")
    def rules_must_not_conflict(self):
        _validate_rule_conflicts(self.rules)
        return self


class ReplacePolicyRulesRequest(BaseModel):
    rules: list[PolicyRuleRequest] = Field(max_length=200)
    note: str | None = Field(default=None, max_length=500)

    @model_validator(mode="after")
    def rules_must_not_conflict(self):
        _validate_rule_conflicts(self.rules)
        return self


def _validate_rule_conflicts(rules: list[PolicyRuleRequest]) -> None:
    """Reject equal-priority rules that map the same phrase to different actions."""
    seen: dict[tuple[PolicyStage, int, str], tuple[PolicyRuleAction, str]] = {}
    for rule in rules:
        for phrase in rule.phrases:
            key = (rule.stage, rule.priority, " ".join(phrase.casefold().split()))
            previous = seen.get(key)
            if previous and previous[0] != rule.action:
                raise ValueError(
                    f"Conflicting rules '{previous[1]}' and '{rule.code}' use phrase "
                    f"'{phrase}' at the same stage and priority"
                )
            seen[key] = (rule.action, rule.code)


class PolicySimulationRequest(BaseModel):
    stage: PolicyStage
    text: str = Field(min_length=1, max_length=8000)


class PolicySimulationResponse(BaseModel):
    matched: bool
    action: str
    matched_rule_code: str | None = None
    matched_phrase: str | None = None
    evaluated_rule_count: int
    explanation: str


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
    revision_of: UUID | None = None
    superseded_by: UUID | None = None
