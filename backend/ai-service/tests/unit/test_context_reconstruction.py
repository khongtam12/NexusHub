from datetime import datetime, timezone
from uuid import uuid4

import pytest

from app.application.observability import context_reconstruction
from app.application.pipeline.context_compiler import CORE_SYSTEM_PROMPT_VERSION, compile_context
from app.domain.context import ContextBudget, ContextComponentVersions
from app.domain.knowledge.generations import KnowledgeGenerationStatus, KnowledgeIndexGeneration
from app.domain.observability.context_reconstruction import ReconstructionStatus
from app.domain.observability.models import SpanType, TraceSpan
from app.domain.pipeline.contracts import SafeChunk
from app.infrastructure.llm.routing import EMBEDDING_PROFILE


@pytest.mark.asyncio
async def test_reconstructs_generation_context_and_verifies_hash(monkeypatch):
    tenant_id = uuid4()
    trace_id = uuid4()
    bot_version_id = uuid4()
    generation_id = uuid4()
    chunk_id = uuid4()
    document_id = uuid4()
    budget = ContextBudget(total_tokens=2000, business_prompt_tokens=200, history_tokens=200, knowledge_tokens=1000)
    versions = ContextComponentVersions(
        system_prompt_version=CORE_SYSTEM_PROMPT_VERSION,
        knowledge_index_versions=["doc-v1"],
        knowledge_generation_id=generation_id,
        model_profile_id="test:model",
    )
    chunk = SafeChunk(
        chunk_id=chunk_id,
        content="Gói Pro có giá 490.000 đồng mỗi tháng.",
        authority_level="INTERNAL_APPROVED",
        effective_from="2026-01-01T00:00:00+00:00",
        index_version="doc-v1",
    )
    compiled = compile_context(
        query="Gói Pro giá bao nhiêu?",
        safe_chunks=[chunk],
        persona="Trợ lý rõ ràng",
        tenant_instructions="Trả lời ngắn gọn.",
        policy_summary=[],
        recent_messages=[],
        versions=versions,
        budget=budget,
    )
    span = TraceSpan(
        id=uuid4(), trace_id=trace_id, turn_id=trace_id, tenant_id=tenant_id,
        bot_version_id=bot_version_id, span_type=SpanType.GENERATE,
        input_summary={
            "redactedQuery": "Gói Pro giá bao nhiêu?",
            "safeChunkIds": [str(chunk_id)],
            "recentMessages": [],
            "policySummary": [],
            "contextBudget": budget.model_dump(mode="json"),
            "fallbackBusinessPrompt": {"persona": "Trợ lý rõ ràng", "instructions": "Trả lời ngắn gọn."},
        },
        prompt_hash=compiled.metadata.prompt_hash,
        component_versions=versions.model_dump(mode="json"),
        latency_ms=5, started_at=datetime.now(timezone.utc),
    )
    generation = KnowledgeIndexGeneration(
        id=generation_id, tenant_id=tenant_id, embedding_profile_id=EMBEDDING_PROFILE.profile_id,
        vector_collection="kb-test", search_index="kb-test",
        document_versions={str(document_id): "doc-v1"}, status=KnowledgeGenerationStatus.ACTIVE,
        created_by="owner", created_at=datetime.now(timezone.utc),
    )

    async def get_span(*_args):
        return span

    async def get_generation(*_args):
        return generation

    async def get_points(*_args):
        return [{
            "id": str(chunk_id), "tenant_id": str(tenant_id), "document_id": str(document_id),
            "content": chunk.content, "authority_level": chunk.authority_level,
            "effective_from": chunk.effective_from, "effective_to": None, "index_version": "doc-v1",
        }]

    monkeypatch.setattr(context_reconstruction.trace_store, "get_generation_span", get_span)
    monkeypatch.setattr(context_reconstruction.knowledge_generation_store, "get_generation", get_generation)
    monkeypatch.setattr(context_reconstruction.qdrant, "get_by_ids", get_points)

    result = await context_reconstruction.reconstruct(tenant_id, trace_id)

    assert result is not None
    assert result.status is ReconstructionStatus.EXACT
    assert result.hash_matches is True
    assert result.prompt == compiled.prompt
    assert result.resolved_chunk_ids == [chunk_id]


@pytest.mark.asyncio
async def test_legacy_trace_is_reported_as_partial(monkeypatch):
    tenant_id = uuid4()
    trace_id = uuid4()
    span = TraceSpan(
        id=uuid4(), trace_id=trace_id, turn_id=trace_id, tenant_id=tenant_id,
        bot_version_id=uuid4(), span_type=SpanType.GENERATE,
        input_summary={"safeChunkIds": []}, prompt_hash="sha256:old",
        component_versions={
            "system_prompt_version": CORE_SYSTEM_PROMPT_VERSION,
            "knowledge_index_versions": [],
            "model_profile_id": "test:model",
        },
        latency_ms=5, started_at=datetime.now(timezone.utc),
    )

    async def get_span(*_args):
        return span

    monkeypatch.setattr(context_reconstruction.trace_store, "get_generation_span", get_span)
    result = await context_reconstruction.reconstruct(tenant_id, trace_id)

    assert result is not None
    assert result.status is ReconstructionStatus.PARTIAL
    assert result.prompt is None
    assert result.warnings
