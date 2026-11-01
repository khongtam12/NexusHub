from __future__ import annotations

from datetime import datetime
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field

from app.domain.channels import ChannelType
from app.domain.conversation.models import CoverageStatus, TurnStatus
from app.domain.deployment import DeploymentMode
from app.domain.observability.models import SpanType
from app.domain.observability.quality import QualityReviewVerdict


class QualityMetric(BaseModel):
    value: float
    numerator: int
    denominator: int


class QualityOverviewResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    window_days: int = Field(alias="windowDays")
    total_turns: int = Field(alias="totalTurns")
    grounded_rate: QualityMetric = Field(alias="groundedRate")
    handoff_rate: QualityMetric = Field(alias="handoffRate")
    clarification_rate: QualityMetric = Field(alias="clarificationRate")
    failed_rate: QualityMetric = Field(alias="failedRate")
    flagged_reviews: int = Field(alias="flaggedReviews")
    generated_at: datetime = Field(alias="generatedAt")


class QualityResponseItem(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    trace_id: UUID = Field(alias="traceId")
    turn_id: UUID = Field(alias="turnId")
    conversation_id: str = Field(alias="conversationId")
    query_preview: str = Field(alias="queryPreview")
    status: TurnStatus
    coverage_status: CoverageStatus = Field(alias="coverageStatus")
    deployment_mode: DeploymentMode = Field(alias="deploymentMode")
    channel_type: ChannelType = Field(alias="channelType")
    grounded: bool
    citation_count: int = Field(alias="citationCount")
    latency_ms: int = Field(alias="latencyMs")
    started_at: datetime = Field(alias="startedAt")


class QualityResponsePage(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    items: list[QualityResponseItem]
    next_cursor: str | None = Field(default=None, alias="nextCursor")
    has_more: bool = Field(alias="hasMore")


class QualityReviewRequest(BaseModel):
    verdict: QualityReviewVerdict
    note: str | None = Field(default=None, max_length=1000)


class QualityReviewResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    verdict: QualityReviewVerdict
    note: str | None = None
    reviewed_by: str = Field(alias="reviewedBy")
    reviewed_at: datetime = Field(alias="reviewedAt")
    golden_case_id: UUID | None = Field(default=None, alias="goldenCaseId")


class TraceSpanResponse(BaseModel):
    model_config = ConfigDict(populate_by_name=True)

    id: UUID
    span_type: SpanType = Field(alias="spanType")
    latency_ms: int = Field(alias="latencyMs")
    provider_used: str | None = Field(default=None, alias="providerUsed")
    model_used: str | None = Field(default=None, alias="modelUsed")
    input_tokens: int | None = Field(default=None, alias="inputTokens")
    output_tokens: int | None = Field(default=None, alias="outputTokens")
    input_summary: dict | None = Field(default=None, alias="inputSummary")
    output_summary: dict | None = Field(default=None, alias="outputSummary")
    started_at: datetime = Field(alias="startedAt")


class QualityResponseDetail(QualityResponseItem):
    spans: list[TraceSpanResponse] = Field(default_factory=list)
    total_input_tokens: int = Field(alias="totalInputTokens")
    total_output_tokens: int = Field(alias="totalOutputTokens")
    review: QualityReviewResponse | None = None
