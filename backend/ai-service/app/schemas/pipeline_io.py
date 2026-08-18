"""Input/output shapes for each pipeline module.

Mirrors docs/spec/api-contract-v0.1.md §4 (info-track chain only, per
Milestone 3 step 1). Keep both in sync when either changes.
"""

from __future__ import annotations

from enum import Enum
from typing import Any
from uuid import UUID

from pydantic import BaseModel

from app.schemas.entities import Track, Urgency, VerifierVerdict

# --- 4.1. Guardrail Pre ---------------------------------------------------


class GuardrailPreInput(BaseModel):
    turn_raw_text: str
    contact_id: str
    tenant_id: UUID
    rate_limit_counters: dict[str, int]


class GuardrailPreOutput(BaseModel):
    passed: bool
    blocked_reason: str | None = None
    redacted_text: str
    pii_flags: list[str] = []
    injection_flags: list[str] = []


# --- 4.2. Router (+ Coverage Check) ---------------------------------------


class OpenTask(BaseModel):
    id: UUID
    status: str  # NEEDS_INFO | NEEDS_CONFIRM | BLOCKED_ON_DEP


class RouterExample(BaseModel):
    bot_version_id: UUID
    tool_code: str
    sample_text: str


class RouterInput(BaseModel):
    redacted_text: str
    open_tasks: list[OpenTask]
    bot_version_id: UUID
    router_examples: list[RouterExample]


class RoutedTask(BaseModel):
    id: str
    task: str | None = None
    track: Track
    tier: int | None = None
    params: dict[str, Any] | None = None
    depends_on: list[str] = []
    confidence: float


class Coverage(BaseModel):
    uncovered_spans: list[str]
    status: str  # complete | partial


class Signals(BaseModel):
    sentiment: float
    urgency: Urgency


class RouterOutput(BaseModel):
    tasks: list[RoutedTask]
    coverage: Coverage
    signals: Signals


# --- 4.4. Retrieval / RAG (track = info) ----------------------------------


class RetrievalInput(BaseModel):
    query: str
    tenant_id: UUID
    visibility_allowed: list[str] = ["PUBLIC"]
    owner_id: UUID | None = None
    now_ts: str
    max_reformulate: int


class RetrievedChunk(BaseModel):
    chunk_id: UUID
    document_id: UUID
    content: str
    rerank_score: float
    authority_level: str
    effective_from: str
    effective_to: str | None = None


class RetrievalOutput(BaseModel):
    chunks: list[RetrievedChunk]
    reformulate_count: int


# --- 4.4a. Guardrail Mid ---------------------------------------------------


class GuardrailMidChunk(BaseModel):
    chunk_id: UUID
    content: str


class GuardrailMidInput(BaseModel):
    chunks: list[GuardrailMidChunk]


class FlaggedChunk(BaseModel):
    chunk_id: UUID
    pattern_matched: str


class GuardrailMidOutput(BaseModel):
    safe_chunk_ids: list[UUID]
    flagged: list[FlaggedChunk] = []


# --- 4.4b. Draft Generation (Generator) -----------------------------------


class SafeChunk(BaseModel):
    chunk_id: UUID
    content: str
    authority_level: str
    effective_from: str
    effective_to: str | None = None


class DraftGenerationInput(BaseModel):
    query: str
    safe_chunks: list[SafeChunk]
    bot_persona: str | None = None


class DraftSentence(BaseModel):
    text: str
    cited_chunk_ids: list[UUID] = []


class DraftGenerationOutput(BaseModel):
    draft_sentences: list[DraftSentence]


# --- 4.6. Verification — Tier A / B / C -----------------------------------


class DraftSentenceWithCitations(BaseModel):
    text: str
    cited_chunk_ids: list[UUID]


class VerifyAInput(BaseModel):
    draft_sentences: list[DraftSentenceWithCitations]
    source_chunks: list[RetrievedChunk]
    tool_result_literal: dict[str, Any] | None = None


class VerifyAOutput(BaseModel):
    all_cited: bool
    citation_ids_valid: bool
    literal_number_match: bool
    all_sources_in_date: bool


class VerifyBInput(BaseModel):
    claim: str
    source_text: str


class VerifyBOutput(BaseModel):
    verdict: VerifierVerdict
    reason: str


class VerifyCInput(BaseModel):
    query: str
    top_chunk_rerank_score: float
    generated_answer_variants: list[str] | None = None


class VerifyCOutput(BaseModel):
    answerable: bool
    self_consistency_score: float | None = None


# --- 4.7. Policy Engine -----------------------------------------------------


class PolicyAction(str, Enum):
    ALLOW = "ALLOW"
    BLOCK = "BLOCK"
    FORCE_HANDOFF = "FORCE_HANDOFF"
    REDACT = "REDACT"


class PolicyCheckPreInput(BaseModel):
    task: RoutedTask
    policy_rules: list[dict[str, Any]]


class PolicyCheckPostInput(BaseModel):
    draft_segment: str
    policy_rules: list[dict[str, Any]]


class PolicyCheckOutput(BaseModel):
    action: PolicyAction
    matched_rule_code: str | None = None


# --- 4.8. Thang leo (escalation ladder) ------------------------------------


class LadderAction(str, Enum):
    RETRY_REFORMULATE = "RETRY_REFORMULATE"
    HEDGE = "HEDGE"
    CLARIFY = "CLARIFY"
    PARTIAL = "PARTIAL"
    HANDOFF = "HANDOFF"


class GateResult(BaseModel):
    passed: bool
    reason: str | None = None


# --- 4.9. Assembler + Render ------------------------------------------------


class CitationForAssembly(BaseModel):
    chunk_id: UUID
    effective_to: str | None = None


class TaskResultForAssembly(BaseModel):
    task_id: UUID
    status: str
    result_or_hedge: str
    citations: list[CitationForAssembly] = []


class AssemblerInput(BaseModel):
    tasks: list[TaskResultForAssembly]
    uncovered_spans: list[str]


class AssemblerOutput(BaseModel):
    final_text: str
    per_task_status_shown: dict[str, str]
    citations_rendered: list[UUID] = []
