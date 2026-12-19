from __future__ import annotations

from datetime import datetime, timedelta, timezone
from typing import Any
from uuid import uuid4

import httpx
import pytest
from fastapi import FastAPI
from pymongo.errors import DuplicateKeyError

from app.api.routers import admin_ai_evaluation
from app.application.pipeline import verification
from app.domain.observability.usage_models import (
    MeasurementType,
    UsageEvent,
    UsageEventPhase,
    UsageOperation,
    UsageSurface,
)
from app.domain.pipeline.contracts import DraftSentenceWithCitations, VerifyAInput
from app.infrastructure.llm import gateway as llm_gateway
from app.infrastructure.llm.routing import EMBEDDING_PROFILE, ModelRoute
from app.infrastructure.llm.types import (
    EmbeddingCallResult,
    EmbeddingTaskType,
    Provider,
    RerankCallResult,
    Role,
    StructuredCallResult,
)
from app.infrastructure.observability import usage_store
from app.infrastructure.observability.usage_context import usage_scope


class _InMemoryCursor:
    def __init__(self, docs: list[dict[str, Any]]):
        self._docs = list(docs)

    def __aiter__(self):
        self._iter = iter(self._docs)
        return self

    async def __anext__(self):
        try:
            return next(self._iter)
        except StopIteration as exc:
            raise StopAsyncIteration from exc


def _matches(doc: dict[str, Any], query: dict[str, Any]) -> bool:
    for key, expected in query.items():
        actual = doc.get(key)
        if isinstance(expected, dict):
            if "$in" in expected and actual not in expected["$in"]:
                return False
            if "$lte" in expected and (actual is None or actual > expected["$lte"]):
                return False
            if "$gt" in expected and (actual is None or actual <= expected["$gt"]):
                return False
        elif actual != expected:
            return False
    return True


class _InMemoryEventsCollection:
    def __init__(self):
        self.docs: list[dict[str, Any]] = []
        self._unique_keys: set[tuple[str, str]] = set()

    async def insert_one(self, doc: dict[str, Any]):
        key = (str(doc.get("provider_attempt_id")), str(doc.get("event_phase")))
        if key in self._unique_keys:
            raise DuplicateKeyError("duplicate (provider_attempt_id, event_phase)")
        self._unique_keys.add(key)
        self.docs.append(dict(doc))

    def find(self, query: dict[str, Any]):
        return _InMemoryCursor([d for d in self.docs if _matches(d, query)])


class _InMemoryDailyCollection:
    def __init__(self):
        self.rows: dict[tuple[Any, ...], dict[str, Any]] = {}

    async def update_one(self, filt: dict[str, Any], update: dict[str, Any], upsert: bool = False):
        key = tuple(sorted(filt.items()))
        existing = dict(self.rows.get(key, filt))
        existing.update(update.get("$set", {}))
        self.rows[key] = existing

    def find(self, query: dict[str, Any]):
        return _InMemoryCursor([r for r in self.rows.values() if _matches(r, query)])


class _FakeRedis:
    def __init__(self):
        self.data: dict[str, str] = {}

    async def get(self, key: str) -> str | None:
        return self.data.get(key)

    async def set(self, key: str, value: str, ex: int | None = None) -> None:
        self.data[key] = value

    async def delete(self, key: str) -> None:
        self.data.pop(key, None)

    def flushall(self) -> None:
        self.data.clear()


@pytest.fixture
def in_memory_usage_db(monkeypatch):
    events_col = _InMemoryEventsCollection()
    daily_col = _InMemoryDailyCollection()
    monkeypatch.setattr(usage_store, "_events_collection", events_col)
    monkeypatch.setattr(usage_store, "_daily_collection", daily_col)
    return events_col, daily_col


@pytest.mark.asyncio
async def test_retry_records_distinct_attempts_and_deduplicates_same_attempt(
    monkeypatch, in_memory_usage_db
):
    events_col, _ = in_memory_usage_db
    call_count = 0

    async def flaky_caller(route, prompt, schema):
        nonlocal call_count
        call_count += 1
        if call_count == 1:
            raise httpx.ReadTimeout("provider timed out")
        return StructuredCallResult(text='{"ok": true}', input_tokens=120, output_tokens=45)

    monkeypatch.setitem(llm_gateway._CALLERS, Provider.GEMINI, flaky_caller)
    monkeypatch.setitem(
        llm_gateway.ROLE_ROUTES,
        Role.GENERATOR,
        [ModelRoute(Provider.GEMINI, "gemini-2.5-flash", "https://example.test")],
    )
    monkeypatch.setattr(llm_gateway, "_retry_delay", lambda _attempt: 0.0)

    with usage_scope(
        tenant_id="tenant-a",
        surface=UsageSurface.FIN,
        billing_period_id="2026-12",
        trace_id="trace-1",
    ):
        output = await llm_gateway.generate_draft("Hello customer", {"type": "object"})

    assert output == '{"ok": true}'
    assert len(events_col.docs) == 4  # attempt 1 (STARTED, UNKNOWN) + attempt 2 (STARTED, COMPLETED)

    by_phase = [(d["attempt_number"], d["event_phase"], d["measurement_type"]) for d in events_col.docs]
    assert by_phase == [
        (1, "STARTED", "UNKNOWN"),
        (1, "UNKNOWN", "UNKNOWN"),
        (2, "STARTED", "UNKNOWN"),
        (2, "COMPLETED", "ACTUAL"),
    ]
    # Both attempts share logical_request_id but have distinct provider_attempt_ids
    logical_ids = {d["logical_request_id"] for d in events_col.docs}
    attempt_ids = {d["provider_attempt_id"] for d in events_col.docs}
    assert len(logical_ids) == 1
    assert len(attempt_ids) == 2

    # Re-recording the exact same (provider_attempt_id, COMPLETED) must be idempotently ignored
    completed_doc = events_col.docs[-1]
    duplicate = UsageEvent(
        provider_attempt_id=completed_doc["provider_attempt_id"],
        logical_request_id=completed_doc["logical_request_id"],
        event_phase=UsageEventPhase.COMPLETED,
        tenant_id="tenant-a",
        billing_period_id="2026-12",
        surface=UsageSurface.FIN,
        operation=UsageOperation.GENERATE,
        provider="gemini",
        model="gemini-2.5-flash",
        measurement_type=MeasurementType.ACTUAL,
        input_units=120,
        output_units=45,
    )
    inserted = await usage_store.record_event(duplicate)
    assert inserted is False
    assert len(events_col.docs) == 4


@pytest.mark.asyncio
async def test_rerank_embedding_judge_and_verify_a_zero_events(monkeypatch, in_memory_usage_db):
    events_col, _ = in_memory_usage_db

    # 1. Rerank with Cohere billed_units (ACTUAL) and without billed_units (ESTIMATED)
    async def cohere_with_billed(route, query, docs):
        return RerankCallResult(scores=[0.9, 0.4], billed_units=1)

    async def cohere_without_billed(route, query, docs):
        return [0.8, 0.2]

    monkeypatch.setitem(
        llm_gateway.ROLE_ROUTES,
        Role.RERANKER,
        [ModelRoute(Provider.COHERE, "rerank-v3.5", "https://example.test")],
    )
    monkeypatch.setitem(llm_gateway._RERANKERS, Provider.COHERE, cohere_with_billed)
    with usage_scope(tenant_id="tenant-a", surface=UsageSurface.FIN, billing_period_id="2026-12"):
        scores = await llm_gateway.score_pairs("refund policy", ["doc1", "doc2"])
    assert scores == [0.9, 0.4]

    monkeypatch.setitem(llm_gateway._RERANKERS, Provider.COHERE, cohere_without_billed)
    with usage_scope(tenant_id="tenant-a", surface=UsageSurface.COPILOT, billing_period_id="2026-12"):
        await llm_gateway.score_pairs("refund policy", ["doc1", "doc2"])

    # 2. Embedding with OpenAI actual tokens vs Gemini estimated tokens
    dim = EMBEDDING_PROFILE.dimension

    async def embed_with_tokens(route, text, task_type):
        return EmbeddingCallResult(vector=[0.1] * dim, input_tokens=33)

    async def embed_without_tokens(route, text, task_type):
        return [0.2] * dim

    monkeypatch.setitem(llm_gateway._EMBEDDERS, EMBEDDING_PROFILE.route.provider, embed_with_tokens)
    with usage_scope(tenant_id="tenant-a", surface=UsageSurface.INDEXING, billing_period_id="2026-12"):
        await llm_gateway.embed_text("Knowledge document body", EmbeddingTaskType.DOCUMENT)

    monkeypatch.setitem(llm_gateway._EMBEDDERS, EMBEDDING_PROFILE.route.provider, embed_without_tokens)
    with usage_scope(tenant_id="tenant-a", surface=UsageSurface.GAP_DETECTION, billing_period_id="2026-12"):
        await llm_gateway.embed_text("Customer question query", EmbeddingTaskType.QUERY)

    # 3. Judge call under GOLDEN_SUITE
    async def judge_ok(route, prompt, schema):
        return StructuredCallResult(text='{"pass": true}', input_tokens=200, output_tokens=20)

    monkeypatch.setitem(llm_gateway._CALLERS, Provider.GEMINI, judge_ok)
    monkeypatch.setitem(
        llm_gateway.ROLE_ROUTES,
        Role.JUDGE,
        [ModelRoute(Provider.GEMINI, "gemini-2.5-pro", "https://example.test")],
    )
    with usage_scope(tenant_id="tenant-a", surface=UsageSurface.GOLDEN_SUITE, billing_period_id="2026-12"):
        await llm_gateway.judge_call("Judge prompt", {"type": "object"})

    # 4. Verify A (pure Python) must NOT emit any usage events
    count_before_verify_a = len(events_col.docs)
    verify_a_out = await verification.verify_a(
        VerifyAInput(
            draft_sentences=[
                DraftSentenceWithCitations(text="Policy states 7 days refund.", cited_chunk_ids=[uuid4()])
            ],
            source_chunks=[],
        )
    )
    assert verify_a_out.citation_ids_valid is False
    assert len(events_col.docs) == count_before_verify_a

    completed = [d for d in events_col.docs if d["event_phase"] == "COMPLETED"]
    assert len(completed) == 5

    # Rerank ACTUAL vs ESTIMATED keep documents_sent separate from billed_units
    rerank_actual, rerank_est = completed[0], completed[1]
    assert rerank_actual["operation"] == "RERANK"
    assert rerank_actual["documents_sent"] == 2
    assert rerank_actual["billed_units"] == 1
    assert rerank_actual["measurement_type"] == "ACTUAL"

    assert rerank_est["documents_sent"] == 2
    assert rerank_est["billed_units"] is None
    assert rerank_est["measurement_type"] == "ESTIMATED"

    # Embedding ACTUAL (INDEX_EMBEDDING) vs ESTIMATED (QUERY_EMBEDDING)
    emb_index, emb_query = completed[2], completed[3]
    assert emb_index["surface"] == "INDEXING"
    assert emb_index["operation"] == "INDEX_EMBEDDING"
    assert emb_index["measurement_type"] == "ACTUAL"
    assert emb_index["input_units"] == 33

    assert emb_query["surface"] == "GAP_DETECTION"
    assert emb_query["operation"] == "QUERY_EMBEDDING"
    assert emb_query["measurement_type"] == "ESTIMATED"
    assert emb_query["input_units"] > 0

    # Judge under GOLDEN_SUITE
    judge_ev = completed[4]
    assert judge_ev["surface"] == "GOLDEN_SUITE"
    assert judge_ev["operation"] == "JUDGE"
    assert judge_ev["measurement_type"] == "ACTUAL"


@pytest.mark.asyncio
async def test_redis_restart_hydrates_from_daily_rollup_plus_tail_events_without_reset_or_double_count(
    in_memory_usage_db,
):
    fake_redis = _FakeRedis()
    t0 = datetime(2026, 12, 18, 10, 0, 0, tzinfo=timezone.utc)
    watermark = datetime(2026, 12, 18, 10, 5, 0, tzinfo=timezone.utc)
    t_after = datetime(2026, 12, 18, 10, 10, 0, tzinfo=timezone.utc)

    # Event 1 recorded BEFORE watermark (will be rolled up into ai_usage_daily)
    await usage_store.record_event(
        UsageEvent(
            provider_attempt_id="att-1",
            logical_request_id="req-1",
            event_phase=UsageEventPhase.COMPLETED,
            tenant_id="tenant-a",
            billing_period_id="period-2026-12",
            surface=UsageSurface.FIN,
            operation=UsageOperation.GENERATE,
            provider="gemini",
            model="gemini-2.5-flash",
            measurement_type=MeasurementType.ACTUAL,
            input_units=500,
            output_units=150,
            recorded_at=t0,
        )
    )
    upserted = await usage_store.rollup_daily("tenant-a", "period-2026-12", up_to=watermark)
    assert upserted == 1

    # Event 2 recorded AFTER watermark (not yet rolled up into ai_usage_daily)
    await usage_store.record_event(
        UsageEvent(
            provider_attempt_id="att-2",
            logical_request_id="req-2",
            event_phase=UsageEventPhase.COMPLETED,
            tenant_id="tenant-a",
            billing_period_id="period-2026-12",
            surface=UsageSurface.COPILOT,
            operation=UsageOperation.GENERATE,
            provider="gemini",
            model="gemini-2.5-flash",
            measurement_type=MeasurementType.ACTUAL,
            input_units=300,
            output_units=100,
            recorded_at=t_after,
        )
    )

    # First hydration populates Redis with exact sum (500+300=800 input, 150+100=250 output)
    summary_before = await usage_store.get_or_hydrate_period_usage(
        "tenant-a", "period-2026-12", redis_client=fake_redis
    )
    assert summary_before.input_units == 800
    assert summary_before.output_units == 250
    assert summary_before.completed_attempts == 2
    assert summary_before.watermark_at == watermark

    # Simulate Redis restart / data loss -> must hydrate back to 800/250, NEVER 0 and NEVER double-counted
    fake_redis.flushall()
    assert await fake_redis.get("ai:usage:tenant-a:period-2026-12") is None

    summary_after = await usage_store.get_or_hydrate_period_usage(
        "tenant-a", "period-2026-12", redis_client=fake_redis
    )
    assert summary_after.input_units == 800
    assert summary_after.output_units == 250
    assert summary_after.completed_attempts == 2
    assert await fake_redis.get("ai:usage:tenant-a:period-2026-12") is not None

    # Writing a new COMPLETED event MUST invalidate the warm Redis cache so the next read is fresh
    usage_store.set_redis_client(fake_redis)
    try:
        await usage_store.record_event(
            UsageEvent(
                provider_attempt_id="att-3",
                logical_request_id="req-3",
                event_phase=UsageEventPhase.COMPLETED,
                tenant_id="tenant-a",
                billing_period_id="period-2026-12",
                surface=UsageSurface.FIN,
                operation=UsageOperation.GENERATE,
                provider="gemini",
                model="gemini-2.5-flash",
                measurement_type=MeasurementType.ACTUAL,
                input_units=200,
                output_units=50,
                recorded_at=t_after + timedelta(minutes=1),
            )
        )
        summary_fresh = await usage_store.get_or_hydrate_period_usage(
            "tenant-a", "period-2026-12", redis_client=fake_redis
        )
        assert summary_fresh.input_units == 1000
        assert summary_fresh.output_units == 300
        assert summary_fresh.completed_attempts == 3
    finally:
        usage_store.set_redis_client(None)


@pytest.mark.asyncio
async def test_reconciliation_report_detects_orphaned_started_and_admin_endpoint_enforces_rbac(
    in_memory_usage_db,
):
    now = datetime(2026, 12, 18, 12, 0, 0, tzinfo=timezone.utc)
    stale_time = now - timedelta(minutes=10)

    # Orphaned STARTED attempt (worker crashed before COMPLETED/UNKNOWN)
    await usage_store.record_event(
        UsageEvent(
            provider_attempt_id="att-orphan",
            logical_request_id="req-orphan",
            event_phase=UsageEventPhase.STARTED,
            tenant_id="tenant-a",
            billing_period_id="2026-12",
            surface=UsageSurface.FIN,
            operation=UsageOperation.GENERATE,
            provider="gemini",
            model="gemini-2.5-flash",
            recorded_at=stale_time,
        )
    )
    # Completed ACTUAL + ESTIMATED + UNKNOWN
    await usage_store.record_event(
        UsageEvent(
            provider_attempt_id="att-actual",
            logical_request_id="req-a",
            event_phase=UsageEventPhase.COMPLETED,
            tenant_id="tenant-a",
            billing_period_id="2026-12",
            surface=UsageSurface.FIN,
            operation=UsageOperation.GENERATE,
            provider="gemini",
            model="gemini-2.5-flash",
            measurement_type=MeasurementType.ACTUAL,
            input_units=100,
            output_units=50,
            recorded_at=now,
        )
    )
    await usage_store.record_event(
        UsageEvent(
            provider_attempt_id="att-est",
            logical_request_id="req-e",
            event_phase=UsageEventPhase.COMPLETED,
            tenant_id="tenant-a",
            billing_period_id="2026-12",
            surface=UsageSurface.INDEXING,
            operation=UsageOperation.INDEX_EMBEDDING,
            provider="gemini",
            model="gemini-embedding-001",
            measurement_type=MeasurementType.ESTIMATED,
            input_units=40,
            recorded_at=now,
        )
    )

    report = await usage_store.get_reconciliation_report(
        tenant_id="tenant-a", billing_period_id="2026-12", stale_started_seconds=120, now=now
    )
    assert report["total_terminal_attempts"] == 2
    assert report["measurement_counts"] == {"ACTUAL": 1, "ESTIMATED": 1, "UNKNOWN": 0}
    assert report["measurement_ratios"] == {"ACTUAL": 0.5, "ESTIMATED": 0.5, "UNKNOWN": 0.0}
    assert report["orphaned_started_count"] == 1
    assert report["orphaned_started"][0]["provider_attempt_id"] == "att-orphan"
    assert len(report["unmeasured_sources"]) == 1
    assert report["unmeasured_sources"][0]["operation"] == "INDEX_EMBEDDING"

    # Admin API RBAC check
    test_app = FastAPI()
    test_app.include_router(admin_ai_evaluation.router)
    transport = httpx.ASGITransport(app=test_app)
    async with httpx.AsyncClient(transport=transport, base_url="http://test") as client:
        res_admin = await client.get(
            "/api/v1/admin/fin-ai/evaluation/usage/reconciliation?billingPeriodId=2026-12",
            headers={"X-System-Role": "SUPER_ADMIN"},
        )
        assert res_admin.status_code == 200
        body = res_admin.json()
        assert body["total_terminal_attempts"] == 2
        assert "input_summary" not in body
        assert "output_summary" not in body

        res_user = await client.get(
            "/api/v1/admin/fin-ai/evaluation/usage/reconciliation",
            headers={"X-System-Role": "USER"},
        )
        assert res_user.status_code == 403
