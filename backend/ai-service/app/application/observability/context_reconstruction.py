from __future__ import annotations

from uuid import UUID

from app.application.ports.token_counter import TokenCounterPort
from app.application.pipeline.context_compiler import compile_context
from app.domain.context import ContextBudget, ContextComponentVersions, ConversationMessage
from app.domain.observability.context_reconstruction import ReconstructedContext, ReconstructionStatus
from app.domain.pipeline.contracts import SafeChunk
from app.infrastructure.llm.routing import EMBEDDING_PROFILE
from app.infrastructure.observability import trace_store
from app.infrastructure.persistence import knowledge_generation_store, policy_store, prompt_store
from app.infrastructure.vector_store import qdrant


def _uuid(value: object) -> UUID | None:
    if not value:
        return None
    try:
        return UUID(str(value))
    except (TypeError, ValueError):
        return None


async def reconstruct(
    tenant_id: UUID,
    trace_id: UUID,
    token_counter: TokenCounterPort | None = None,
) -> ReconstructedContext | None:
    span = await trace_store.get_generation_span(tenant_id, trace_id)
    if span is None:
        return None

    summary = span.input_summary or {}
    versions_data = span.component_versions or {}
    warnings: list[str] = []
    query = summary.get("redactedQuery")
    if not isinstance(query, str):
        warnings.append("Trace predates redacted context snapshots; the query cannot be reconstructed.")

    prompt_version_id = _uuid(versions_data.get("business_prompt_version_id"))
    policy_version_id = _uuid(versions_data.get("policy_version_id"))
    generation_id = _uuid(versions_data.get("knowledge_generation_id"))

    prompt_version = None
    if prompt_version_id:
        prompt_version = await prompt_store.get_version(tenant_id, span.bot_version_id, prompt_version_id)
        if prompt_version is None:
            warnings.append("The referenced business prompt version is no longer available.")

    if policy_version_id:
        policy_version = await policy_store.get_version(tenant_id, span.bot_version_id, policy_version_id)
        if policy_version is None:
            warnings.append("The referenced policy version is no longer available.")

    generation = None
    if generation_id:
        generation = await knowledge_generation_store.get_generation(
            tenant_id, EMBEDDING_PROFILE.profile_id, generation_id
        )
        if generation is None:
            warnings.append("The referenced knowledge generation is no longer available.")

    raw_ids = summary.get("safeChunkIds") or []
    chunk_ids = [value for value in (_uuid(item) for item in raw_ids) if value is not None]
    payloads: list[dict] = []
    if generation and chunk_ids:
        payloads = await qdrant.get_by_ids(generation.vector_collection, [str(item) for item in chunk_ids])
    by_id = {
        str(item["id"]): item
        for item in payloads
        if str(item.get("tenant_id")) == str(tenant_id)
        and generation is not None
        and generation.document_versions.get(str(item.get("document_id"))) == item.get("index_version")
    }
    safe_chunks = [
        SafeChunk(
            chunk_id=chunk_id,
            content=str(by_id[str(chunk_id)].get("content") or ""),
            authority_level=str(by_id[str(chunk_id)].get("authority_level") or "UNKNOWN"),
            effective_from=str(by_id[str(chunk_id)].get("effective_from") or ""),
            effective_to=by_id[str(chunk_id)].get("effective_to"),
            index_version=by_id[str(chunk_id)].get("index_version"),
        )
        for chunk_id in chunk_ids
        if str(chunk_id) in by_id
    ]
    missing_ids = [item for item in chunk_ids if str(item) not in by_id]
    if missing_ids:
        warnings.append(f"{len(missing_ids)} referenced knowledge chunk(s) could not be resolved.")

    fallback = summary.get("fallbackBusinessPrompt") or {}
    recent_messages = [
        ConversationMessage.model_validate(message)
        for message in summary.get("recentMessages") or []
    ]
    budget_data = summary.get("contextBudget")
    if not isinstance(budget_data, dict):
        warnings.append("The original context budget is missing from this trace.")

    can_compile = isinstance(query, str) and isinstance(budget_data, dict) and not missing_ids
    if prompt_version_id and prompt_version is None:
        can_compile = False
    if generation_id and generation is None:
        can_compile = False
    if not can_compile:
        return ReconstructedContext(
            trace_id=trace_id,
            turn_id=span.turn_id,
            status=ReconstructionStatus.PARTIAL,
            stored_prompt_hash=span.prompt_hash,
            resolved_chunk_ids=[item.chunk_id for item in safe_chunks],
            missing_chunk_ids=missing_ids,
            warnings=warnings,
        )

    versions = ContextComponentVersions.model_validate(versions_data)
    compiled = compile_context(
        query=query,
        safe_chunks=safe_chunks,
        persona=prompt_version.persona if prompt_version else fallback.get("persona"),
        tenant_instructions=prompt_version.instructions if prompt_version else fallback.get("instructions"),
        policy_summary=list(summary.get("policySummary") or []),
        recent_messages=recent_messages,
        versions=versions,
        budget=ContextBudget.model_validate(budget_data),
        token_counter=token_counter,
    )
    hash_matches = compiled.metadata.prompt_hash == span.prompt_hash
    if not hash_matches:
        warnings.append("The reconstructed prompt hash differs from the recorded runtime hash.")
    return ReconstructedContext(
        trace_id=trace_id,
        turn_id=span.turn_id,
        status=ReconstructionStatus.EXACT if hash_matches else ReconstructionStatus.PARTIAL,
        prompt=compiled.prompt,
        stored_prompt_hash=span.prompt_hash,
        reconstructed_prompt_hash=compiled.metadata.prompt_hash,
        hash_matches=hash_matches,
        metadata=compiled.metadata,
        resolved_chunk_ids=[item.chunk_id for item in safe_chunks],
        missing_chunk_ids=missing_ids,
        warnings=warnings,
    )
