from __future__ import annotations

import asyncio
from datetime import datetime, timezone
from types import SimpleNamespace
from unittest.mock import AsyncMock
from uuid import uuid4

import pytest

from app.application.conversations import pipeline_runner
from app.application.pipeline import retrieval, router
from app.domain.pipeline.contracts import RetrievalInput
from app.infrastructure.persistence import knowledge_generation_store as store


async def test_active_generation_reads_pointer_even_after_cached_miss_or_rollback(monkeypatch):
    tenant = uuid4()
    previous, next_id = uuid4(), uuid4()
    pointers = AsyncMock(side_effect=[
        None, {"generation_id": str(previous)}, {"generation_id": str(next_id)},
        {"generation_id": str(previous)},
    ])
    monkeypatch.setattr(store, "_active_pointers", SimpleNamespace(find_one=pointers))
    monkeypatch.setattr(store, "get_generation", AsyncMock(side_effect=lambda *args: args[-1]))

    assert [await store.get_active(tenant, "profile") for _ in range(4)] == [
        None, previous, next_id, previous,
    ]
    assert pointers.await_count == 4


async def test_bm25_runs_before_embedding_finishes_and_both_share_snapshot(monkeypatch):
    # These tests exercise retrieval concurrency, not the remote quota endpoint.
    monkeypatch.setattr(retrieval, "is_knowledge_over_quota", AsyncMock(return_value=False))
    embedding_started = asyncio.Event()
    lexical_finished = asyncio.Event()
    snapshot = SimpleNamespace(id=uuid4(), document_versions={"doc": "v2"})

    async def active(*args):
        await embedding_started.wait()
        return snapshot

    async def embed(*args):
        embedding_started.set()
        await lexical_finished.wait()
        return [1.0]

    async def lexical(*args, document_versions, **kwargs):
        assert document_versions == snapshot.document_versions
        lexical_finished.set()
        return []

    async def vector(*args, document_versions, **kwargs):
        assert document_versions == snapshot.document_versions
        return []

    get_active = AsyncMock(side_effect=active)
    monkeypatch.setattr(retrieval, "get_pipeline_dependencies", lambda: SimpleNamespace(
        knowledge_generations=SimpleNamespace(get_active=get_active), embedding_profile_id="profile",
        llm=SimpleNamespace(embed_text=embed),
        lexical_search=SimpleNamespace(search=lexical),
        vector_search=SimpleNamespace(search=vector),
    ))
    result = await asyncio.wait_for(retrieval.run(RetrievalInput(
        query="price", tenant_id=uuid4(), now_ts=datetime.now(timezone.utc), max_reformulate=0,
    )), timeout=2)
    assert result.knowledge_generation_id == snapshot.id
    get_active.assert_awaited_once()


async def test_unavailable_pinned_snapshot_stops_search_and_drains_embedding(monkeypatch):
    monkeypatch.setattr(retrieval, "is_knowledge_over_quota", AsyncMock(return_value=False))
    started, finished = asyncio.Event(), asyncio.Event()

    async def embed(*args):
        started.set()
        try:
            await asyncio.Future()
        finally:
            finished.set()

    async def pinned(*args):
        await started.wait()
        return None

    search = AsyncMock()
    monkeypatch.setattr(retrieval, "get_pipeline_dependencies", lambda: SimpleNamespace(
        knowledge_generations=SimpleNamespace(get_generation=pinned), embedding_profile_id="profile",
        llm=SimpleNamespace(embed_text=embed),
        lexical_search=SimpleNamespace(search=search),
        vector_search=SimpleNamespace(search=search),
    ))
    with pytest.raises(ValueError, match="Pinned knowledge generation is not available"):
        await asyncio.wait_for(retrieval.run(RetrievalInput(
            query="price", tenant_id=uuid4(), now_ts=datetime.now(timezone.utc),
            max_reformulate=0, knowledge_generation_id=uuid4(),
        )), timeout=2)
    assert finished.is_set()
    search.assert_not_awaited()


async def test_coverage_cleanup_drains_pending_and_already_failed_tasks():
    started, finished = asyncio.Event(), asyncio.Event()

    async def pending():
        started.set()
        try:
            await asyncio.Future()
        finally:
            finished.set()

    async def failed():
        raise ValueError("coverage failed")

    pending_task = asyncio.create_task(pending())
    await started.wait()
    await pipeline_runner._dispose_coverage(pending_task)
    assert pending_task.cancelled() and finished.is_set()

    failed_task = asyncio.create_task(failed())
    await asyncio.wait({failed_task})
    await pipeline_runner._dispose_coverage(failed_task)
    with pytest.raises(ValueError, match="coverage failed"):
        await failed_task


async def test_example_embeddings_are_bounded_across_routes_and_cache_unique_examples(monkeypatch):
    monkeypatch.setattr(router, "_EXAMPLE_VECTORS", router.OrderedDict())
    active = peak = 0
    calls = []
    filled, release = asyncio.Event(), asyncio.Event()

    async def embed(example, task):
        nonlocal active, peak
        active += 1
        peak = max(peak, active)
        calls.append(example)
        if active == 4:
            filled.set()
        try:
            await release.wait()
            return [1.0]
        finally:
            active -= 1

    monkeypatch.setattr(router, "get_pipeline_dependencies", lambda: SimpleNamespace(
        embedding_profile_id="profile", llm=SimpleNamespace(embed_text=embed),
    ))
    version = uuid4()
    examples = [f"example {index}" for index in range(9)]
    first = asyncio.create_task(router._example_similarity([1.0], examples + examples, version, "first"))
    second = asyncio.create_task(router._example_similarity([1.0], examples, version, "second"))
    try:
        await asyncio.wait_for(filled.wait(), timeout=2)
        assert peak == 4
    finally:
        release.set()
        assert await asyncio.gather(first, second) == [1.0, 1.0]
    assert peak == 4
    assert len(calls) == 18
    assert await router._example_similarity([1.0], examples, version, "first") == 1.0
    assert len(calls) == 18
