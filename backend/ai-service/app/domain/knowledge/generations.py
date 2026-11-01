from __future__ import annotations

from datetime import datetime
from enum import Enum
from uuid import UUID

from pydantic import BaseModel, Field


class KnowledgeGenerationStatus(str, Enum):
    VALIDATED = "VALIDATED"
    ACTIVE = "ACTIVE"
    RETIRED = "RETIRED"
    FAILED = "FAILED"


class KnowledgeGenerationChangeAction(str, Enum):
    ADDED = "ADDED"
    UPDATED = "UPDATED"
    REMOVED = "REMOVED"


class KnowledgeSourceSnapshot(BaseModel):

    document_id: UUID
    source_content_id: str | None = None
    title: str
    source_type: str | None = None
    source_version: str | None = None
    index_version: str
    searchable_section_count: int = Field(default=0, ge=0)


class KnowledgeGenerationChange(BaseModel):
    document_id: UUID
    source_content_id: str | None = None
    title: str
    action: KnowledgeGenerationChangeAction
    previous_index_version: str | None = None
    current_index_version: str | None = None


class KnowledgeIndexGeneration(BaseModel):

    id: UUID
    tenant_id: UUID
    embedding_profile_id: str
    vector_collection: str
    search_index: str
    document_versions: dict[str, str] = Field(default_factory=dict)
    source_snapshots: dict[str, KnowledgeSourceSnapshot] = Field(default_factory=dict)
    changes: list[KnowledgeGenerationChange] = Field(default_factory=list)
    status: KnowledgeGenerationStatus
    previous_generation_id: UUID | None = None
    created_by: str
    created_at: datetime
    activated_by: str | None = None
    activated_at: datetime | None = None
    reason: str | None = None
