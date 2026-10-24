
from __future__ import annotations

from datetime import datetime
from enum import Enum
from uuid import UUID

from pydantic import BaseModel, Field

from app.domain.channels import ChannelType
from app.domain.deployment import DeploymentMode


class TurnStatus(str, Enum):
    PROCESSING = "PROCESSING"
    AWAITING_INFO = "AWAITING_INFO"
    AWAITING_CONFIRM = "AWAITING_CONFIRM"
    EXECUTING = "EXECUTING"
    DONE = "DONE"
    HANDOFF_PENDING = "HANDOFF_PENDING"
    FAILED = "FAILED"
    CANCELLED = "CANCELLED"


class CoverageStatus(str, Enum):
    COMPLETE = "COMPLETE"
    PARTIAL = "PARTIAL"


class Urgency(str, Enum):
    LOW = "LOW"
    MEDIUM = "MEDIUM"
    HIGH = "HIGH"


class UncoveredSpan(BaseModel):
    text: str
    reason: str | None = None


class Turn(BaseModel):
    id: UUID
    conversation_id: str
    contact_id: str
    tenant_id: UUID
    bot_version_id: UUID
    deployment_mode: DeploymentMode
    channel_type: ChannelType
    inbound_message_id: str
    input_text: str
    outbound_message_id: str | None = None
    status: TurnStatus
    coverage_status: CoverageStatus
    uncovered_spans: list[UncoveredSpan] = Field(default_factory=list)
    sentiment: float | None = None
    urgency: Urgency | None = None
    started_at: datetime
    updated_at: datetime
    ended_at: datetime | None = None


class Track(str, Enum):
    INFO = "INFO"
    READ = "READ"
    ACTION = "ACTION"


class TaskStatus(str, Enum):
    DRAFT = "DRAFT"
    READY = "READY"
    RUNNING = "RUNNING"
    NEEDS_INFO = "NEEDS_INFO"
    NEEDS_CONFIRM = "NEEDS_CONFIRM"
    BLOCKED_ON_DEP = "BLOCKED_ON_DEP"
    DONE = "DONE"
    FAILED = "FAILED"
    CANCELLED = "CANCELLED"
    ESCALATED = "ESCALATED"


class Task(BaseModel):
    id: UUID
    origin_turn_id: UUID
    last_touched_turn_id: UUID
    conversation_id: str
    tenant_id: UUID
    bot_version_id: UUID
    track: Track
    task_code: str | None = None
    query: str | None = None
    tool_code: str | None = None
    tier: int | None = None
    status: TaskStatus
    params: dict[str, object] = Field(default_factory=dict)
    depends_on: list[UUID] = Field(default_factory=list)
    confidence_raw: dict[str, object] | None = None
    confidence_calibrated: float | None = None
    result: dict[str, object] | None = None
    needs_info_prompt: str | None = None
    confirm_expires_at: datetime | None = None
    created_at: datetime
    updated_at: datetime
    resolved_at: datetime | None = None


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


class VerifierVerdict(str, Enum):
    SUPPORTED = "SUPPORTED"
    UNSUPPORTED = "UNSUPPORTED"
    CONFLICTING = "CONFLICTING"
    NOT_CHECKED = "NOT_CHECKED"


class Citation(BaseModel):
    id: UUID
    task_id: UUID
    chunk_id: UUID
    quoted_span: str
    rerank_score: float | None = None
    verifier_verdict: VerifierVerdict
    created_at: datetime


class ConfidenceSignalScope(str, Enum):
    ROUTER = "ROUTER"
    ANSWERABILITY = "ANSWERABILITY"
    GROUNDING = "GROUNDING"


class ConfidenceThresholdSource(str, Enum):
    DEFAULT_CONSERVATIVE = "DEFAULT_CONSERVATIVE"
    CALIBRATED = "CALIBRATED"


class ConfidenceThreshold(BaseModel):
    id: UUID
    bot_version_id: UUID
    signal_scope: ConfidenceSignalScope
    threshold_value: float
    source: ConfidenceThresholdSource
    calibrated_at: datetime | None = None
    sample_size: int | None = None


class SpanType(str, Enum):
    GUARDRAIL_PRE = "GUARDRAIL_PRE"
    ROUTER = "ROUTER"
    COVERAGE_CHECK = "COVERAGE_CHECK"
    RETRIEVAL = "RETRIEVAL"
    RERANK = "RERANK"
    GUARDRAIL_MID = "GUARDRAIL_MID"
    GENERATE = "GENERATE"
    ANSWERABILITY = "ANSWERABILITY"
    VERIFY_A = "VERIFY_A"
    VERIFY_B = "VERIFY_B"
    POLICY_CHECK = "POLICY_CHECK"
    ASSEMBLER = "ASSEMBLER"
    TOOL_CALL = "TOOL_CALL"
    RENDER = "RENDER"


class TraceSpan(BaseModel):
    id: UUID
    turn_id: UUID
    task_id: UUID | None = None
    tenant_id: UUID
    bot_version_id: UUID
    span_type: SpanType
    input_summary: dict[str, object] | None = None
    output_summary: dict[str, object] | None = None
    confidence_signals: dict[str, object] | None = None
    provider_used: str | None = None
    model_used: str | None = None
    input_tokens: int | None = None
    output_tokens: int | None = None
    cost_estimate: float | None = None
    latency_ms: int
    started_at: datetime
