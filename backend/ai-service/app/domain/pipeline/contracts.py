

from __future__ import annotations

from enum import Enum
from datetime import datetime
from typing import Any
from uuid import UUID

from pydantic import BaseModel, Field

from app.domain.channels import KnowledgeAudience
from app.domain.conversation.models import CoverageStatus, TaskStatus, Track, UncoveredSpan, Urgency
from app.domain.context import CompiledContextMetadata, ContextBudget, ConversationMessage
from app.domain.evaluation.models import VerifierVerdict
from app.domain.knowledge.models import MediaReference, Visibility
from app.domain.policy import PolicyRule




class GuardrailPreInput(BaseModel):
    turn_raw_text: str
    contact_id: str
    tenant_id: UUID
    rate_limit_counters: dict[str, int]


class GuardrailPreOutput(BaseModel):
    passed: bool
    blocked_reason: str | None = None
    redacted_text: str
    pii_flags: list[str] = Field(default_factory=list)
    injection_flags: list[str] = Field(default_factory=list)





class OpenTask(BaseModel):
    id: UUID
    status: TaskStatus
    summary: str = ""
    tool_code: str | None = None
    collected_params: dict[str, Any] = Field(default_factory=dict)
    missing_params: list[str] = Field(default_factory=list)


class RouterExample(BaseModel):
    bot_version_id: UUID
    tool_code: str
    sample_text: str


class RouterInput(BaseModel):
    redacted_text: str
    open_tasks: list[OpenTask]
    bot_version_id: UUID
    router_examples: list[RouterExample]



    tool_param_schemas: dict[str, dict[str, Any]] = Field(default_factory=dict)
    tool_tracks: dict[str, str] = Field(default_factory=dict)
    tool_descriptions: dict[str, str] = Field(default_factory=dict)
    recent_messages: list[ConversationMessage] = Field(default_factory=list)
    entity_refs: list[dict[str, str]] = Field(default_factory=list)


class RoutedTask(BaseModel):
    missing_params: list[str] = Field(default_factory=list)
    id: str
    task: str | None = None
    query: str | None = None
    track: Track
    tier: int | None = None
    params: dict[str, Any] | None = None
    depends_on: list[str] = Field(default_factory=list)
    confidence: float


class Coverage(BaseModel):
    uncovered_spans: list[UncoveredSpan]
    status: CoverageStatus


class Signals(BaseModel):
    sentiment: float
    urgency: Urgency


class RouterOutput(BaseModel):
    tasks: list[RoutedTask]
    coverage: Coverage
    signals: Signals


class RouteResult(BaseModel):
    """Output of router.py::route() alone — NOT the full RouterOutput.
    Coverage is deliberately absent: §5.4 requires it come from a second,
    decorrelated call (router.py::check_coverage()) that never sees this
    step's reasoning. Combining RouteResult + Coverage into a RouterOutput
    is the caller's job (Orchestrator, Phase 4), not router.py's."""

    tasks: list[RoutedTask]
    signals: Signals





class RetrievalInput(BaseModel):
    query: str
    tenant_id: UUID
    visibility_allowed: list[Visibility] = Field(default_factory=lambda: [Visibility.PUBLIC])
    owner_id: UUID | None = None
    now_ts: datetime
    max_reformulate: int
    knowledge_generation_id: UUID | None = None





    audience: KnowledgeAudience = KnowledgeAudience.FIN


class RetrievedChunk(BaseModel):
    chunk_id: UUID
    document_id: UUID
    source_content_id: str | None = None
    source_version: str | None = None
    title: str | None = None
    content: str
    rerank_score: float
    authority_level: str
    effective_from: str
    effective_to: str | None = None
    section_path: list[str] = Field(default_factory=list)
    section_title: str | None = None
    previous_chunk_id: UUID | None = None
    next_chunk_id: UUID | None = None
    is_contextual: bool = False
    context_of_chunk_id: UUID | None = None
    media_references: list[MediaReference] = Field(default_factory=list)
    index_version: str | None = None


class RetrievalOutput(BaseModel):
    chunks: list[RetrievedChunk]
    reformulate_count: int
    knowledge_generation_id: UUID | None = None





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
    flagged: list[FlaggedChunk] = Field(default_factory=list)





class SafeChunk(BaseModel):
    chunk_id: UUID
    content: str
    authority_level: str
    effective_from: str
    effective_to: str | None = None
    index_version: str | None = None


class DraftGenerationInput(BaseModel):
    query: str
    safe_chunks: list[SafeChunk]
    bot_persona: str | None = None
    tenant_instructions: str | None = None
    policy_summary: list[str] = Field(default_factory=list)
    recent_messages: list[ConversationMessage] = Field(default_factory=list)
    prompt_version_id: UUID | None = None
    policy_version_id: UUID | None = None
    knowledge_generation_id: UUID | None = None
    model_profile_id: str = "generator:unknown"
    context_budget: ContextBudget = Field(default_factory=ContextBudget)


class DraftSentence(BaseModel):
    text: str
    cited_chunk_ids: list[UUID] = Field(default_factory=list)


class DraftGenerationOutput(BaseModel):
    draft_sentences: list[DraftSentence]
    context_metadata: CompiledContextMetadata | None = None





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




    threshold: float
    generated_answer_variants: list[str] | None = None


class VerifyCOutput(BaseModel):
    answerable: bool
    self_consistency_score: float | None = None





class PolicyAction(str, Enum):
    ALLOW = "ALLOW"
    BLOCK = "BLOCK"
    FORCE_HANDOFF = "FORCE_HANDOFF"
    REDACT = "REDACT"


class PolicyCheckPreInput(BaseModel):
    task: RoutedTask
    policy_rules: list[PolicyRule]


class PolicyCheckPostInput(BaseModel):
    draft_segment: str
    policy_rules: list[PolicyRule]


class PolicyCheckOutput(BaseModel):
    action: PolicyAction
    matched_rule_code: str | None = None
    matched_phrase: str | None = None





class LadderAction(str, Enum):
    RETRY_REFORMULATE = "RETRY_REFORMULATE"
    HEDGE = "HEDGE"
    CLARIFY = "CLARIFY"
    PARTIAL = "PARTIAL"
    HANDOFF = "HANDOFF"


class GateResult(BaseModel):
    passed: bool
    reason: str | None = None





class CitationForAssembly(BaseModel):
    chunk_id: UUID
    effective_to: str | None = None


class AnswerAttachment(BaseModel):

    asset_id: str
    url: str
    content_type: str
    label: str | None = None
    page_number: int | None = None
    source_locator: str | None = None
    source_chunk_id: UUID
    confidence: float


class TaskResultForAssembly(BaseModel):
    task_id: UUID
    status: str
    result_or_hedge: str
    citations: list[CitationForAssembly] = Field(default_factory=list)
    attachments: list[AnswerAttachment] = Field(default_factory=list)


class AssemblerInput(BaseModel):
    tasks: list[TaskResultForAssembly]
    uncovered_spans: list[str]


class AssemblerOutput(BaseModel):
    final_text: str
    per_task_status_shown: dict[str, str]
    citations_rendered: list[UUID] = Field(default_factory=list)
    attachments: list[AnswerAttachment] = Field(default_factory=list)
