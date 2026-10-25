from __future__ import annotations

from datetime import datetime, timezone
import hashlib
from typing import Any, Awaitable, Callable, TypeVar
from uuid import UUID, uuid4

from pydantic import BaseModel

from app.domain.observability.models import SpanType, TraceSpan
from app.domain.pipeline.guardrail_pre import redact_pii
from app.infrastructure.observability import trace_store
from app.infrastructure.llm import gateway as llm_gateway

T = TypeVar("T")


def now() -> datetime:
    return datetime.now(timezone.utc)


def summarize(value: Any) -> dict[str, Any] | None:
    if value is None:
        return None
    if isinstance(value, BaseModel):
        return value.model_dump(mode="json")
    if isinstance(value, dict):
        return value
    return {"value": str(value)}


def _generation_input_summary(value: Any) -> dict[str, Any]:
    query = str(getattr(value, "query", ""))
    chunks = list(getattr(value, "safe_chunks", []) or [])
    redacted_query, _ = redact_pii(query)
    recent_messages = []
    for message in list(getattr(value, "recent_messages", []) or []):
        redacted_content, _ = redact_pii(str(message.content))
        recent_messages.append({"role": message.role, "content": redacted_content})
    context_budget = getattr(value, "context_budget", None)
    return {
        "queryHash": "sha256:" + hashlib.sha256(query.encode("utf-8")).hexdigest(),
        "redactedQuery": redacted_query,
        "safeChunkCount": len(chunks),
        "safeChunkIds": [str(chunk.chunk_id) for chunk in chunks],
        "recentMessageCount": len(recent_messages),
        "recentMessages": recent_messages,
        "policySummary": list(getattr(value, "policy_summary", []) or []),
        "contextBudget": context_budget.model_dump(mode="json") if context_budget else None,
        "fallbackBusinessPrompt": {
            "persona": getattr(value, "bot_persona", None),
            "instructions": getattr(value, "tenant_instructions", None),
        },
        "promptVersionId": str(getattr(value, "prompt_version_id", "") or "") or None,
        "policyVersionId": str(getattr(value, "policy_version_id", "") or "") or None,
        "modelProfileId": getattr(value, "model_profile_id", None),
    }


def _generation_output_summary(value: Any) -> dict[str, Any]:
    sentences = list(getattr(value, "draft_sentences", []) or [])
    return {
        "draftSentenceCount": len(sentences),
        "citedChunkIds": list(dict.fromkeys(
            str(chunk_id)
            for sentence in sentences
            for chunk_id in sentence.cited_chunk_ids
        )),
    }


async def traced(
    operation: Callable[[], Awaitable[T]],
    *,
    turn_id: UUID,
    tenant_id: UUID,
    bot_version_id: UUID,
    span_type: SpanType,
    input_obj: Any,
    task_id: UUID | None = None,
    provider_used: str | None = None,
    model_used: str | None = None,
) -> T:
    started = now()
    input_summary = (
        _generation_input_summary(input_obj)
        if span_type is SpanType.GENERATE
        else summarize(input_obj)
    )
    if model_used is not None:
        llm_gateway.clear_last_call_metadata()
    result = await operation()
    if model_used is not None:
        call = llm_gateway.get_last_call_metadata()
        if call is not None:
            provider_used = call.provider.value
            model_used = call.model
            actual_input_tokens = call.input_tokens
            actual_output_tokens = call.output_tokens
        else:
            actual_input_tokens = None
            actual_output_tokens = None
    else:
        actual_input_tokens = None
        actual_output_tokens = None
    context_metadata = getattr(result, "context_metadata", None)
    await trace_store.emit(
        TraceSpan(
            id=uuid4(),
            trace_id=turn_id,
            turn_id=turn_id,
            task_id=task_id,
            tenant_id=tenant_id,
            bot_version_id=bot_version_id,
            span_type=span_type,
            input_summary=input_summary,
            output_summary=(
                _generation_output_summary(result)
                if span_type is SpanType.GENERATE
                else summarize(result)
            ),
            provider_used=provider_used,
            model_used=model_used,
            input_tokens=(
                context_metadata.actual_input_tokens
                if context_metadata and context_metadata.actual_input_tokens is not None
                else actual_input_tokens
            ),
            output_tokens=(
                context_metadata.actual_output_tokens
                if context_metadata and context_metadata.actual_output_tokens is not None
                else actual_output_tokens
            ),
            prompt_hash=(context_metadata.prompt_hash if context_metadata else None),
            component_versions=(
                context_metadata.component_versions.model_dump(mode="json")
                if context_metadata else None
            ),
            token_budget=(
                {
                    "estimatedTokens": context_metadata.estimated_tokens,
                    "budgetedTokens": context_metadata.budgeted_tokens,
                    "sectionTokens": context_metadata.section_tokens,
                    "method": context_metadata.token_count_method.value,
                    "tokenizerProfile": context_metadata.tokenizer_profile,
                    "exact": context_metadata.token_count_exact,
                    "safetyMarginPercent": context_metadata.safety_margin_percent,
                }
                if context_metadata else None
            ),
            truncation_report=(
                [item.model_dump(mode="json") for item in context_metadata.truncations]
                if context_metadata else None
            ),
            latency_ms=int((now() - started).total_seconds() * 1000),
            started_at=started,
        )
    )
    return result
