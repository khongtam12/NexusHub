"""Provider-neutral token accounting contracts."""

from __future__ import annotations

from enum import Enum

from pydantic import BaseModel, Field


class TokenCountMethod(str, Enum):
    LOCAL_TOKENIZER = "LOCAL_TOKENIZER"
    PROVIDER_ESTIMATE = "PROVIDER_ESTIMATE"
    FALLBACK_ESTIMATE = "FALLBACK_ESTIMATE"
    RESPONSE_USAGE = "RESPONSE_USAGE"


class TokenCount(BaseModel):
    tokens: int = Field(ge=0)
    budget_tokens: int = Field(ge=0)
    method: TokenCountMethod
    provider: str
    model: str
    exact: bool = False
    safety_margin_percent: float = Field(default=0.0, ge=0.0)

    @property
    def profile(self) -> str:
        return f"{self.provider}:{self.model}:{self.method.value}"
