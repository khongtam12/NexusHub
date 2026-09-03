"""Mirrors docs/spec/schema-v0.1.md. Keep both in sync when either changes."""

from __future__ import annotations

from datetime import datetime
from enum import Enum
from typing import Any
from uuid import UUID

from pydantic import BaseModel


class VisibilityMode(str, Enum):
    SHADOW = "SHADOW"
    LIVE = "LIVE"


class TurnStatus(str, Enum):
    PROCESSING = "PROCESSING"
    AWAITING_INFO = "AWAITING_INFO"
    AWAITING_CONFIRM = "AWAITING_CONFIRM"
    EXECUTING = "EXECUTING"
    DONE = "DONE"
    HANDOFF_PENDING = "HANDOFF_PENDING"


class CoverageStatus(str, Enum):
    COMPLETE = "COMPLETE"
    PARTIAL = "PARTIAL"


class Urgency(str, Enum):
    LOW = "LOW"
    MEDIUM = "MEDIUM"
    HIGH = "HIGH"


class Turn(BaseModel):
    id: UUID
    conversation_id: str
    contact_id: str
    tenant_id: UUID
    bot_version_id: UUID
    visibility_mode: VisibilityMode
    inbound_message_id: str
    outbound_message_id: str | None = None
    status: TurnStatus
    coverage_status: CoverageStatus
    uncovered_spans: list[Any] | None = None
    sentiment: float | None = None
    urgency: Urgency | None = None
    started_at: datetime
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
    tool_code: str | None = None
    tier: int | None = None
    status: TaskStatus
    params: dict[str, Any]
    depends_on: list[UUID] = []
    confidence_raw: dict[str, Any] | None = None
    confidence_calibrated: float | None = None
    result: dict[str, Any] | None = None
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


class KBChunk(BaseModel):
    id: UUID
    document_id: UUID
    tenant_id: UUID
    chunk_index: int
    content: str
    embedding_ref: str | None = None
    # Giai đoạn A2 (knowledge-w1-master-execution-plan-v1.0.md) -- denormalized
    # from the parent document, same reasoning as visibility/authority_level
    # below. Needed for citations ("Nguồn: <title>") without a join back to
    # knowledge-service. knowledge-service must set `touchesIndex = true` on
    # title edits (KnowledgeContentService.java) or this goes stale silently.
    title: str | None = None
    # Giai đoạn D8 (knowledge-w1-master-execution-plan-v1.0.md) -- URL trang
    # gốc với content crawl từ website (KnowledgeContent.external_ref bên
    # knowledge-service). None với bài viết tay. Đây là thứ cho phép citation
    # của Fin trỏ về đúng trang nguồn thay vì chỉ có chunk_id -- lý do chính
    # v0.1 chọn mô hình "1 trang = 1 content" (§3 quyết định #1).
    external_ref: str | None = None
    visibility: Visibility
    owner_id: UUID | None = None
    effective_from: datetime
    effective_to: datetime | None = None
    # Denormalized from KBDocument, same reasoning as visibility/owner_id/
    # effective_from/effective_to (schema-v0.1.md §5.2) — api-contract §4.4
    # RetrievedChunk/§4.4b SafeChunk both require it per-chunk (design-criteria
    # §6.3 thứ bậc thẩm quyền), so retrieval can't join back to KBDocument for
    # it. Missing from the original §5.2 field list — gap found wiring
    # build-plan task 2.9, fixed here rather than left implicit.
    authority_level: AuthorityLevel
    created_at: datetime
    # B0.5 (knowledge-b0-index-sync-fix-plan-v0.1.md §4) -- denormalized same
    # as visibility/effective_to: trước B0, copilot_enabled tồn tại ở
    # knowledge-service nhưng KHÔNG có mặt ở đây -- chunk index-layer filter
    # (qdrant.py/opensearch.py::search channel=...) chỉ hoạt động đúng khi
    # mỗi chunk tự mang cờ kênh của chính nó.
    fin_enabled: bool = False
    copilot_enabled: bool = False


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
    input_summary: dict[str, Any] | None = None
    output_summary: dict[str, Any] | None = None
    confidence_signals: dict[str, Any] | None = None
    model_used: str | None = None
    input_tokens: int | None = None
    output_tokens: int | None = None
    cost_estimate: float | None = None
    latency_ms: int
    started_at: datetime
