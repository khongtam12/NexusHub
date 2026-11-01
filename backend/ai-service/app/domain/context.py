
from __future__ import annotations

from typing import Literal
from uuid import UUID

from pydantic import BaseModel, Field

from app.domain.token_usage import TokenCountMethod


class ConversationMessage(BaseModel):
    role: Literal["USER", "ASSISTANT"]
    content: str


class ContextBudget(BaseModel):

    total_tokens: int = Field(default=6000, gt=0)
    business_prompt_tokens: int = Field(default=500, ge=0)
    history_tokens: int = Field(default=1000, ge=0)
    knowledge_tokens: int = Field(default=3500, ge=0)


class ContextComponentVersions(BaseModel):
    system_prompt_version: str
    business_prompt_version_id: UUID | None = None
    policy_version_id: UUID | None = None
    knowledge_index_versions: list[str] = Field(default_factory=list)
    knowledge_generation_id: UUID | None = None
    model_profile_id: str


class ContextTruncation(BaseModel):
    section: str
    reason: str
    omitted_items: int = 0
    original_estimated_tokens: int
    retained_estimated_tokens: int


class CompiledContextMetadata(BaseModel):
    prompt_hash: str
    estimated_tokens: int
    budgeted_tokens: int
    token_count_method: TokenCountMethod
    tokenizer_profile: str
    token_count_exact: bool = False
    safety_margin_percent: float = 0.0
    actual_input_tokens: int | None = None
    actual_output_tokens: int | None = None
    section_tokens: dict[str, int] = Field(default_factory=dict)
    component_versions: ContextComponentVersions
    truncations: list[ContextTruncation] = Field(default_factory=list)


class CompiledContext(BaseModel):
    prompt: str
    chunk_labels: dict[str, UUID] = Field(default_factory=dict)
    metadata: CompiledContextMetadata
