from __future__ import annotations

from datetime import datetime
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field

from app.domain.knowledge.generations import (
    KnowledgeGenerationChangeAction,
    KnowledgeGenerationStatus,
)


class ActivateKnowledgeGenerationRequest(BaseModel):
    reason: str | None = Field(default=None, max_length=500)


class KnowledgeSourceSnapshotResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    document_id: UUID = Field(alias="documentId")
    source_content_id: str | None = Field(default=None, alias="sourceContentId")
    title: str
    source_type: str | None = Field(default=None, alias="sourceType")
    source_version: str | None = Field(default=None, alias="sourceVersion")
    index_version: str = Field(alias="indexVersion")
    searchable_section_count: int = Field(alias="searchableSectionCount")


class KnowledgeGenerationChangeResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    document_id: UUID = Field(alias="documentId")
    source_content_id: str | None = Field(default=None, alias="sourceContentId")
    title: str
    action: KnowledgeGenerationChangeAction
    previous_index_version: str | None = Field(default=None, alias="previousIndexVersion")
    current_index_version: str | None = Field(default=None, alias="currentIndexVersion")


class KnowledgeIndexGenerationResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    id: UUID
    tenant_id: UUID = Field(alias="tenantId")
    embedding_profile_id: str = Field(alias="embeddingProfileId")
    vector_collection: str = Field(alias="vectorCollection")
    search_index: str = Field(alias="searchIndex")
    document_versions: dict[str, str] = Field(alias="documentVersions")
    source_snapshots: dict[str, KnowledgeSourceSnapshotResponse] = Field(
        default_factory=dict, alias="sourceSnapshots"
    )
    changes: list[KnowledgeGenerationChangeResponse] = Field(default_factory=list)
    status: KnowledgeGenerationStatus
    previous_generation_id: UUID | None = Field(default=None, alias="previousGenerationId")
    created_by: str = Field(alias="createdBy")
    created_at: datetime = Field(alias="createdAt")
    activated_by: str | None = Field(default=None, alias="activatedBy")
    activated_at: datetime | None = Field(default=None, alias="activatedAt")
    reason: str | None = None


class KnowledgeGenerationPageResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    items: list[KnowledgeIndexGenerationResponse]
    next_cursor: str | None = Field(default=None, alias="nextCursor")
    has_more: bool = Field(alias="hasMore")


class KnowledgeSyncStatusResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    generation_id: UUID | None = Field(default=None, alias="generationId")
    source_count: int = Field(alias="sourceCount")
    expected_source_count: int = Field(alias="expectedSourceCount")
    ready_source_count: int = Field(alias="readySourceCount")
    freshness_verified: bool = Field(alias="freshnessVerified")
    missing_source_ids: list[str] = Field(default_factory=list, alias="missingSourceIds")
    stale_source_ids: list[str] = Field(default_factory=list, alias="staleSourceIds")
    metadata_backfill_source_ids: list[str] = Field(
        default_factory=list, alias="metadataBackfillSourceIds"
    )
    unexpected_document_ids: list[str] = Field(
        default_factory=list, alias="unexpectedDocumentIds"
    )
    duplicate_source_groups: list[list[str]] = Field(
        default_factory=list, alias="duplicateSourceGroups"
    )
    activated_at: datetime | None = Field(default=None, alias="activatedAt")


class KnowledgeSyncFailureResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    source_id: str = Field(alias="sourceId")
    reason: str


class KnowledgeReconciliationResponse(BaseModel):
    attempted: int
    succeeded: int
    failures: list[KnowledgeSyncFailureResponse] = Field(default_factory=list)
    status: KnowledgeSyncStatusResponse
