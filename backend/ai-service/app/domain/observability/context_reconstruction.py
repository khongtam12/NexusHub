from __future__ import annotations

from enum import Enum
from uuid import UUID

from pydantic import BaseModel, Field

from app.domain.context import CompiledContextMetadata


class ReconstructionStatus(str, Enum):
    EXACT = "EXACT"
    PARTIAL = "PARTIAL"


class ReconstructedContext(BaseModel):
    trace_id: UUID
    turn_id: UUID
    status: ReconstructionStatus
    prompt: str | None = None
    stored_prompt_hash: str | None = None
    reconstructed_prompt_hash: str | None = None
    hash_matches: bool | None = None
    metadata: CompiledContextMetadata | None = None
    resolved_chunk_ids: list[UUID] = Field(default_factory=list)
    missing_chunk_ids: list[UUID] = Field(default_factory=list)
    warnings: list[str] = Field(default_factory=list)
