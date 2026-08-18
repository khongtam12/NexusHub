"""Integration tests for app/clients/qdrant.py (build-plan-v0.1.md task 2.5).

Needs a live Qdrant reachable at settings.qdrant_url (`docker compose up -d
qdrant`) — not part of the unit suite, run separately:
    pytest tests/integration/test_qdrant_client.py

Covers design-criteria.md §6.1's mandatory regression case: "user X hỏi về
tài nguyên của Y phải luôn trả về rỗng" — tenant isolation, visibility, and
effective_to must be enforced as an index-layer pre-filter, not re-derived
in Python after the fact.
"""

import random
import uuid

import pytest_asyncio
from qdrant_client import models

from app.clients import qdrant as qc


def _vec(seed: int) -> list[float]:
    rnd = random.Random(seed)
    return [rnd.random() for _ in range(qc.EMBEDDING_DIM)]


def _point(point_id: str, seed: int, payload: dict) -> models.PointStruct:
    return models.PointStruct(id=point_id, vector=_vec(seed), payload=payload)


@pytest_asyncio.fixture
async def collection():
    name = f"test_{uuid.uuid4().hex[:8]}"
    await qc.ensure_collection(name)
    yield name
    await qc.client.delete_collection(name)


async def test_ensure_collection_is_idempotent(collection):
    await qc.ensure_collection(collection)  # second call must not raise
    assert await qc.client.collection_exists(collection)


async def test_other_tenant_gets_empty_result_never_leaked_chunk(collection):
    tenant_a, tenant_b = str(uuid.uuid4()), str(uuid.uuid4())
    await qc.upsert_chunks(
        collection,
        [_point(str(uuid.uuid4()), 1, {"tenant_id": tenant_a, "visibility": "PUBLIC", "effective_to": None})],
    )

    leaked = await qc.search(
        collection, _vec(1), tenant_id=tenant_b, visibility_allowed=["PUBLIC"], now_ts="2026-08-18T00:00:00Z"
    )
    own = await qc.search(
        collection, _vec(1), tenant_id=tenant_a, visibility_allowed=["PUBLIC"], now_ts="2026-08-18T00:00:00Z"
    )

    assert leaked == []
    assert len(own) == 1


async def test_internal_chunk_not_returned_for_public_only_query(collection):
    tenant_id = str(uuid.uuid4())
    await qc.upsert_chunks(
        collection,
        [_point(str(uuid.uuid4()), 2, {"tenant_id": tenant_id, "visibility": "INTERNAL", "effective_to": None})],
    )

    results = await qc.search(
        collection, _vec(2), tenant_id=tenant_id, visibility_allowed=["PUBLIC"], now_ts="2026-08-18T00:00:00Z"
    )

    assert results == []


async def test_expired_chunk_excluded_but_null_and_future_included(collection):
    tenant_id = str(uuid.uuid4())
    await qc.upsert_chunks(
        collection,
        [
            _point(str(uuid.uuid4()), 3, {"tenant_id": tenant_id, "visibility": "PUBLIC", "effective_to": "2020-01-01T00:00:00Z"}),
            _point(str(uuid.uuid4()), 4, {"tenant_id": tenant_id, "visibility": "PUBLIC", "effective_to": None}),
            _point(str(uuid.uuid4()), 5, {"tenant_id": tenant_id, "visibility": "PUBLIC", "effective_to": "2099-01-01T00:00:00Z"}),
        ],
    )

    results = await qc.search(
        collection, _vec(3), tenant_id=tenant_id, visibility_allowed=["PUBLIC"], now_ts="2026-08-18T00:00:00Z", limit=10
    )

    effective_tos = {r["effective_to"] for r in results}
    assert "2020-01-01T00:00:00Z" not in effective_tos
    assert None in effective_tos
    assert "2099-01-01T00:00:00Z" in effective_tos
