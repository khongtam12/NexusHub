"""Typed tenant policy rules shared by API, storage, and runtime."""

from enum import Enum

from pydantic import BaseModel, Field, field_validator


class PolicyStage(str, Enum):
    PRE = "PRE"
    POST = "POST"


class PolicyRuleAction(str, Enum):
    BLOCK = "BLOCK"
    FORCE_HANDOFF = "FORCE_HANDOFF"
    REDACT = "REDACT"


class PolicyRule(BaseModel):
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
