"""Opt-in, read-only check against existing local Qdrant data."""
import os
from datetime import datetime, timezone
from uuid import UUID

import pytest
from qdrant_client import AsyncQdrantClient

from app.application.pipeline.retrieval import _context_allowed
from app.domain.pipeline.contracts import RetrievalInput
from app.infrastructure.vector_store import qdrant
from app.domain.knowledge.access import KnowledgeScope
from app.infrastructure.search import opensearch
from app.application.knowledge.indexer import SEARCH_INDEX_NAME
from opensearchpy import AsyncOpenSearch


@pytest.mark.skipif(os.getenv("RUN_LOCAL_QDRANT_READONLY") != "1", reason="requires local data")
async def test_existing_qdrant_vector_obeys_scope(monkeypatch):
    client = AsyncQdrantClient(url="http://127.0.0.1:6333", timeout=15)
    monkeypatch.setattr(qdrant, "client", client)
    collection = "kb_chunks_gemini_v1"
    try:
        points, _ = await client.scroll(collection, limit=100, with_payload=True, with_vectors=True)
        now = datetime.now(timezone.utc)
        for point in points:
            payload = point.payload or {}
            if not (isinstance(point.vector, list) and payload.get("fin_enabled") is True
                    and payload.get("visibility") in ("PUBLIC", "INTERNAL")
                    and payload.get("embedding_profile_id") and payload.get("tenant_id")):
                continue
            try:
                data = RetrievalInput(query="readonly", tenant_id=UUID(payload["tenant_id"]),
                                      visibility_allowed=[payload["visibility"]], now_ts=now,
                                      max_reformulate=0)
            except ValueError:
                continue
            if not _context_allowed(payload, data, payload["embedding_profile_id"], None):
                continue
            found = await qdrant.search(collection, point.vector, tenant_id=str(data.tenant_id),
                                        visibility_allowed=[payload["visibility"]], now_ts=now.isoformat(),
                                        audience=data.audience, embedding_profile_id=payload["embedding_profile_id"], limit=10)
            assert found, "existing eligible vector produced no search results"
            assert all(_context_allowed(item, data, payload["embedding_profile_id"], None) for item in found)
            return
        pytest.skip("no eligible existing FIN vector in first 100 points")
    finally:
        await client.close()


@pytest.mark.skipif(os.getenv("RUN_LOCAL_KNOWLEDGE_SCOPE") != "1", reason="requires local Qdrant and OpenSearch")
async def test_customer_filters_in_both_indexes_using_existing_vector(monkeypatch):
    vector_client = AsyncQdrantClient(url="http://127.0.0.1:6333", timeout=10)
    search_client = AsyncOpenSearch(hosts=["http://127.0.0.1:9200"])
    monkeypatch.setattr(qdrant, "client", vector_client)
    monkeypatch.setattr(opensearch, "client", search_client)
    collection = "kb_chunks_gemini_v1"
    try:
        points, _ = await vector_client.scroll(collection, limit=100, with_payload=True, with_vectors=True)
        for point in points:
            p = point.payload or {}
            if not (isinstance(point.vector, list) and p.get("tenant_id") and p.get("content")
                    and p.get("embedding_profile_id") and p.get("fin_enabled") and p.get("visibility") == "PUBLIC"):
                continue
            data = RetrievalInput(query=p["content"][:180], tenant_id=UUID(p["tenant_id"]),
                                  visibility_allowed=KnowledgeScope.CUSTOMER_FIN.visibility,
                                  now_ts=datetime.now(timezone.utc), max_reformulate=0)
            args = dict(tenant_id=str(data.tenant_id), visibility_allowed=[v.value for v in data.visibility_allowed],
                        now_ts=data.now_ts.isoformat(), audience=data.audience, limit=10)
            vectors = await qdrant.search(collection, point.vector, embedding_profile_id=p["embedding_profile_id"], **args)
            words = await opensearch.search(SEARCH_INDEX_NAME, data.query, **args)
            if not vectors or not words:
                continue
            assert all(item["visibility"] == "PUBLIC" and item["tenant_id"] == str(data.tenant_id) for item in vectors + words)
            return
        pytest.skip("no eligible matching PUBLIC sample across both local indexes")
    finally:
        await vector_client.close()
        await search_client.close()
