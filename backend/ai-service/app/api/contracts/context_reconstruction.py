from __future__ import annotations

from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field

from app.domain.context import CompiledContextMetadata
from app.domain.observability.context_reconstruction import ReconstructionStatus


class ReconstructedContextResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    trace_id: UUID = Field(alias="traceId")
    turn_id: UUID = Field(alias="turnId")
    status: ReconstructionStatus
    prompt: str | None = None
    stored_prompt_hash: str | None = Field(default=None, alias="storedPromptHash")
    reconstructed_prompt_hash: str | None = Field(default=None, alias="reconstructedPromptHash")
    hash_matches: bool | None = Field(default=None, alias="hashMatches")
    metadata: CompiledContextMetadata | None = None
    resolved_chunk_ids: list[UUID] = Field(default_factory=list, alias="resolvedChunkIds")
    missing_chunk_ids: list[UUID] = Field(default_factory=list, alias="missingChunkIds")
    warnings: list[str] = Field(default_factory=list)
