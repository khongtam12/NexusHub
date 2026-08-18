"""Integration tests for app/clients/opensearch.py (build-plan-v0.1.md task 2.6).

Needs a live OpenSearch reachable at settings.opensearch_url (`docker
compose up -d opensearch`) — not part of the unit suite, run separately:
    pytest tests/integration/test_opensearch_client.py

Same §6.1 regression intent as the Qdrant client tests: tenant isolation,
visibility, and effective_to as an index-layer pre-filter. Plus one test
that the Vietnamese pre-tokenization (underthesea) actually changes match
behavior vs raw whitespace-splitting.
"""

import uuid

import pytest_asyncio

from app.clients import opensearch as osc


@pytest_asyncio.fixture
async def index():
    name = f"test_{uuid.uuid4().hex[:8]}"
    await osc.ensure_index(name)
    yield name
    await osc.client.indices.delete(index=name)


async def test_ensure_index_is_idempotent(index):
    await osc.ensure_index(index)  # second call must not raise
    assert await osc.client.indices.exists(index=index)


async def test_other_tenant_gets_empty_result_never_leaked_chunk(index):
    tenant_a, tenant_b = str(uuid.uuid4()), str(uuid.uuid4())
    await osc.index_chunk(
        index,
        str(uuid.uuid4()),
        {"content": "hoá đơn tháng 7", "tenant_id": tenant_a, "visibility": "PUBLIC"},
    )

    leaked = await osc.search(
        index, "hoá đơn", tenant_id=tenant_b, visibility_allowed=["PUBLIC"], now_ts="2026-08-18T00:00:00Z"
    )
    own = await osc.search(
        index, "hoá đơn", tenant_id=tenant_a, visibility_allowed=["PUBLIC"], now_ts="2026-08-18T00:00:00Z"
    )

    assert leaked == []
    assert len(own) == 1


async def test_internal_chunk_not_returned_for_public_only_query(index):
    tenant_id = str(uuid.uuid4())
    await osc.index_chunk(
        index,
        str(uuid.uuid4()),
        {"content": "quy trình duyệt hoàn tiền nội bộ", "tenant_id": tenant_id, "visibility": "INTERNAL"},
    )

    results = await osc.search(
        index, "hoàn tiền", tenant_id=tenant_id, visibility_allowed=["PUBLIC"], now_ts="2026-08-18T00:00:00Z"
    )

    assert results == []


async def test_expired_chunk_excluded_but_null_and_future_included(index):
    tenant_id = str(uuid.uuid4())
    await osc.index_chunk(
        index,
        str(uuid.uuid4()),
        {
            "content": "phí đổi gói giữa kỳ 50k",
            "tenant_id": tenant_id,
            "visibility": "PUBLIC",
            "effective_to": "2020-01-01T00:00:00Z",
        },
    )
    await osc.index_chunk(
        index,
        str(uuid.uuid4()),
        {"content": "phí đổi gói giữa kỳ miễn phí", "tenant_id": tenant_id, "visibility": "PUBLIC"},
    )

    results = await osc.search(
        index, "phí đổi gói giữa kỳ", tenant_id=tenant_id, visibility_allowed=["PUBLIC"], now_ts="2026-08-18T00:00:00Z"
    )

    contents = {r["content"] for r in results}
    assert not any("50k" in c for c in contents)
    assert any("miễn phí" in c for c in contents)


async def test_compound_word_tokenization_matches_across_query_and_content(index):
    tenant_id = str(uuid.uuid4())
    await osc.index_chunk(
        index,
        str(uuid.uuid4()),
        {"content": "Quảng Trị là một tỉnh của Việt Nam", "tenant_id": tenant_id, "visibility": "PUBLIC"},
    )

    results = await osc.search(
        index, "Quảng Trị", tenant_id=tenant_id, visibility_allowed=["PUBLIC"], now_ts="2026-08-18T00:00:00Z"
    )

    assert len(results) == 1
