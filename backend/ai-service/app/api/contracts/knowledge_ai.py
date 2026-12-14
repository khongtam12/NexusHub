from __future__ import annotations

from datetime import datetime
from uuid import UUID
from typing import Any, Literal

from pydantic import BaseModel, ConfigDict, Field

from app.domain.channels import KnowledgeAudience


class CopilotSuggestRequest(BaseModel):
    query: str = Field(min_length=1, max_length=4000)
    conversation_id: UUID | None = None
    inbox: bool = False


class CopilotCitationResponse(BaseModel):
    chunk_id: UUID
    document_id: UUID


class CopilotMediaResponse(BaseModel):
    asset_id: str
    url: str
    content_type: str
    label: str | None = None
    page_number: int | None = None


class CopilotConversationSource(BaseModel):
    kind: Literal["message", "ticket", "crm"]
    id: str
    label: str


class CopilotSuggestResponse(BaseModel):
    tool: str | None = None
    confident: bool
    suggestion: str | None = None
    citations: list[CopilotCitationResponse] = Field(default_factory=list)
    media: list[CopilotMediaResponse] = Field(default_factory=list)
    tool_data: dict[str, Any] | None = None
    unavailable_sources: list[str] = Field(default_factory=list)
    conversation_sources: list[CopilotConversationSource] = Field(default_factory=list)


class RetrievalDebugRequest(BaseModel):
    query: str = Field(min_length=1, max_length=4000)
    visibility_allowed: list[str] = Field(default_factory=lambda: ["PUBLIC", "INTERNAL"])
    audience: KnowledgeAudience = KnowledgeAudience.FIN
    owner_id: UUID | None = None
    limit: int = Field(default=5, ge=1, le=50)
    now: datetime | None = None


class RetrievalDebugChunkResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    chunk_id: UUID = Field(alias="chunkId")
    document_id: UUID = Field(alias="documentId")
    content_id: str | None = Field(default=None, alias="contentId")
    title: str | None = None
    rerank_score: float = Field(alias="rerankScore")
    authority_level: str = Field(alias="authorityLevel")
    effective_from: str = Field(alias="effectiveFrom")
    effective_to: str | None = Field(default=None, alias="effectiveTo")
    content_preview: str = Field(alias="contentPreview")


class RetrievalDebugResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    query: str
    tenant_id: UUID = Field(alias="tenantId")
    now: datetime = Field(alias="nowTs")
    count: int
    chunks: list[RetrievalDebugChunkResponse] = Field(default_factory=list)


class ContentCitationAnalyticsResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    document_id: UUID = Field(alias="documentId")
    content_id: str | None = Field(default=None, alias="contentId")
    title: str | None = None
    total_citations: int = Field(alias="totalCitations")
    fin_citations: int = Field(default=0, alias="finCitations")
    copilot_citations: int = Field(default=0, alias="copilotCitations")
    supported_ratio: float = Field(alias="supportedRatio")
    unsupported_count: int = Field(alias="unsupportedCount")
    conflicting_count: int = Field(alias="conflictingCount")



class GapDetectionRunResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    id: UUID
    trigger: str
    status: str
    started_at: datetime = Field(alias="startedAt")
    finished_at: datetime | None = Field(default=None, alias="finishedAt")
    handoffs_processed: int = Field(alias="handoffsProcessed")
    handoffs_waiting_for_reply: int = Field(alias="handoffsWaitingForReply")
    handoffs_failed: int = Field(default=0, alias="handoffsFailed")
    clusters_skipped_as_dismissed: int = Field(default=0, alias="clustersSkippedAsDismissed")
    clusters_skipped_as_promoted: int = Field(default=0, alias="clustersSkippedAsPromoted")
    suggestions_created: int = Field(alias="suggestionsCreated")
    suggestions_merged: int = Field(default=0, alias="suggestionsMerged")
    error: str | None = None


class UncitedContentResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    content_id: str = Field(alias="contentId")
    title: str | None = None
    fin_enabled: bool = Field(alias="finEnabled")
    copilot_enabled: bool = Field(alias="copilotEnabled")
    published_at: datetime | None = Field(default=None, alias="publishedAt")
    updated_at: datetime | None = Field(default=None, alias="updatedAt")


class KnowledgeAnalyticsOverviewResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    fin_answered_turns: int = Field(alias="finAnsweredTurns")
    handoffs: int
    handoff_rate: float | None = Field(default=None, alias="handoffRate")
    copilot_suggestions: int = Field(alias="copilotSuggestions")
    new_gap_suggestions: int = Field(alias="newGapSuggestions")
