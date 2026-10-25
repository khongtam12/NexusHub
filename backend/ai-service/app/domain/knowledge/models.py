from __future__ import annotations

from datetime import datetime
from enum import Enum
from uuid import UUID

from pydantic import BaseModel, Field


class Visibility(str, Enum):
    PUBLIC = "PUBLIC"
    INTERNAL = "INTERNAL"
    AGENT_ONLY = "AGENT_ONLY"


class AuthorityLevel(str, Enum):
    OFFICIAL_POLICY = "OFFICIAL_POLICY"
    PRODUCT_DOC = "PRODUCT_DOC"
    FAQ = "FAQ"
    AGENT_TRANSCRIPT = "AGENT_TRANSCRIPT"
    EXTERNAL_CONTRIBUTED = "EXTERNAL_CONTRIBUTED"


class MediaReference(BaseModel):
    asset_id: str
    url: str
    content_type: str
    label: str | None = None
    page_number: int | None = None
    source_locator: str | None = None
    confidence: float = 0.0


class KBChunk(BaseModel):
    id: UUID
    document_id: UUID
    source_content_id: str | None = None
    source_type: str | None = None
    tenant_id: UUID
    chunk_index: int
    content: str
    embedding_ref: str | None = None
    title: str | None = None
    external_ref: str | None = None
    visibility: Visibility
    owner_id: UUID | None = None
    effective_from: datetime
    effective_to: datetime | None = None
    authority_level: AuthorityLevel
    created_at: datetime
    fin_enabled: bool = False
    copilot_enabled: bool = False
    section_path: list[str] = Field(default_factory=list)
    section_title: str | None = None
    previous_chunk_id: UUID | None = None
    next_chunk_id: UUID | None = None
    content_hash: str | None = None
    raw_content_hash: str | None = None
    normalized_content_hash: str | None = None
    source_version: str | None = None
    parser_version: str | None = None
    quality_flags: list[str] = Field(default_factory=list)
    index_version: str | None = None
    is_active: bool = True
    source_image_count: int = 0
    media_references: list[MediaReference] = Field(default_factory=list)
