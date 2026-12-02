import asyncio
from datetime import datetime, timezone
from unittest.mock import AsyncMock
from uuid import uuid4

import pytest

from app.application.knowledge import indexer, knowledge_sync
from app.domain.knowledge.models import AuthorityLevel, KBChunk, Visibility
from app.workers.knowledge_sync_worker import ContentChangedEvent


def _chunks(count):
    now = datetime.now(timezone.utc)
    tenant_id, document_id = uuid4(), uuid4()
    return [
        KBChunk(
            id=uuid4(), tenant_id=tenant_id, document_id=document_id, chunk_index=i,
            content=str(i), visibility=Visibility.PUBLIC, authority_level=AuthorityLevel.FAQ,
            effective_from=now, created_at=now, is_active=False, index_version="staged",
        )
        for i in range(count)
    ]


async def test_versioned_ingestion_embeds_and_writes_one_batch_at_a_time(monkeypatch):
    chunks = _chunks(35)
    operations = []
    running = peak = 0

    async def embed(content, task):
        nonlocal running, peak
        assert task == indexer.llm_gateway.EmbeddingTaskType.DOCUMENT
        operations.append(("embed", int(content)))
        running += 1
        peak = max(peak, running)
        await asyncio.sleep(0)
        running -= 1
        return [float(content)]

    async def write_vectors(_, points):
        operations.append(("vectors", len(points)))
        assert all(point.vector == [float(point.payload["chunk_index"])] for point in points)

    async def write_text(_, payloads):
        operations.append(("text", len(payloads)))

    monkeypatch.setattr(indexer.llm_gateway, "embed_text", embed)
    monkeypatch.setattr(indexer.qdrant, "upsert_chunks", write_vectors)
    monkeypatch.setattr(indexer.opensearch, "bulk_index_chunks", write_text)

    await indexer.ingest_chunks(chunks)

    assert peak == 5
    assert operations == (
        [("embed", i) for i in range(32)] + [("vectors", 32), ("text", 32)]
        + [("embed", i) for i in range(32, 35)] + [("vectors", 3), ("text", 3)]
    )


async def test_embedding_failure_drains_other_tasks_without_writing_failed_batch(monkeypatch):
    started = asyncio.Event()
    stopped = asyncio.Event()
    error = RuntimeError("embedding failed")

    async def embed(content, _task):
        if content == "0":
            await started.wait()
            raise error
        started.set()
        try:
            await asyncio.Event().wait()
        finally:
            stopped.set()

    vectors, text = AsyncMock(), AsyncMock()
    monkeypatch.setattr(indexer.llm_gateway, "embed_text", embed)
    monkeypatch.setattr(indexer.qdrant, "upsert_chunks", vectors)
    monkeypatch.setattr(indexer.opensearch, "bulk_index_chunks", text)

    with pytest.raises(RuntimeError) as exc:
        await indexer.ingest_chunks(_chunks(2))
    assert exc.value is error
    assert stopped.is_set()
    vectors.assert_not_awaited()
    text.assert_not_awaited()


async def test_opensearch_failure_does_not_publish_partially_written_version(monkeypatch):
    content_id = str(uuid4())
    tenant_id = str(uuid4())
    document_id = str(indexer.content_document_id(content_id))
    active_manifest = {document_id: "previous-version"}
    stored_versions = [("previous-version", True)]
    calls = []

    async def upsert(_, points):
        calls.append("qdrant")
        for point in points:
            assert point.payload["document_id"] == document_id
            stored_versions.append((point.payload["index_version"], point.payload["is_active"]))

    async def broken_search(*_args):
        calls.append("opensearch")
        raise RuntimeError("OpenSearch unavailable")

    async def publish(*, document_id, index_version, **_kwargs):
        active_manifest[str(document_id)] = index_version

    publish = AsyncMock(side_effect=publish)
    monkeypatch.setattr(knowledge_sync.generation_registry, "publish_document_version", publish)
    monkeypatch.setattr(knowledge_sync, "new_index_version", lambda: "candidate")
    monkeypatch.setattr(knowledge_sync.knowledge_service, "get_content", AsyncMock(return_value={
        "title": "Returns", "body": "Customers can return items within thirty days.",
        "visibility": "PUBLIC", "authorityLevel": "FAQ", "effectiveFrom": "2025-01-01T00:00:00",
    }))
    monkeypatch.setattr(indexer.llm_gateway, "embed_text", AsyncMock(return_value=[1.0]))
    monkeypatch.setattr(indexer.qdrant, "upsert_chunks", upsert)
    monkeypatch.setattr(indexer.opensearch, "bulk_index_chunks", broken_search)

    with pytest.raises(RuntimeError, match="OpenSearch unavailable"):
        await knowledge_sync.handle_content_changed(ContentChangedEvent(
            content_id=content_id, tenant_id=tenant_id, action="PUBLISHED",
            fin_enabled=True, copilot_enabled=False,
        ))
    assert calls == ["qdrant", "opensearch"]
    assert stored_versions == [("previous-version", True), ("candidate", False)]
    assert active_manifest == {document_id: "previous-version"}
    publish.assert_not_awaited()
