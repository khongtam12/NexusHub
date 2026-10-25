from __future__ import annotations

from datetime import datetime
from enum import Enum
from uuid import UUID

from pydantic import BaseModel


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
    trace_id: UUID | None = None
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
    prompt_hash: str | None = None
    component_versions: dict[str, object] | None = None
    token_budget: dict[str, object] | None = None
    truncation_report: list[dict[str, object]] | None = None
    latency_ms: int
    started_at: datetime
