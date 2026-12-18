from __future__ import annotations

from datetime import datetime, timezone
from uuid import uuid4

import pytest
from fastapi import FastAPI
from httpx import ASGITransport, AsyncClient

from app.api.routers import admin_ai_evaluation
from app.domain.observability.models import SpanType, TraceSpan
from app.infrastructure.observability import trace_store

_test_app = FastAPI()
_test_app.include_router(admin_ai_evaluation.router)


def _sample_span(tenant_id, trace_id, *, output_summary=None) -> TraceSpan:
    return TraceSpan(
        id=uuid4(),
        trace_id=trace_id,
        turn_id=trace_id,
        task_id=uuid4(),
        tenant_id=tenant_id,
        bot_version_id=uuid4(),
        span_type=SpanType.GENERATE,
        input_summary={
            "question": "Chính sách chiết khấu nội bộ 35% cho đại lý VIP là gì?",
            "customer_email": "ceo@tenant-a.example",
        },
        output_summary=output_summary
        if output_summary is not None
        else {
            "answer": "Nội dung mật nội bộ của Tenant A",
            "error_code": "PROVIDER_TIMEOUT",
        },
        confidence_signals={"grounded": 0.91},
        provider_used="gemini",
        model_used="gemini-2.5-flash",
        input_tokens=420,
        output_tokens=110,
        cost_estimate=0.00042,
        prompt_hash="sha256:abc123",
        component_versions={"prompt": 2},
        token_budget={"limit": 4096},
        truncation_report=[{"chunk": "secret excerpt"}],
        latency_ms=345,
        started_at=datetime(2026, 12, 18, 12, 0, tzinfo=timezone.utc),
    )


@pytest.mark.asyncio
async def test_admin_trace_detail_strips_payload_even_with_legacy_include_payload_true(monkeypatch):
    tenant_a = uuid4()
    trace_id = uuid4()
    span = _sample_span(tenant_a, trace_id)

    async def fake_list_trace_spans(tenant_id, tid):
        assert tid == trace_id
        return [span]

    monkeypatch.setattr(trace_store, "list_trace_spans", fake_list_trace_spans)
    transport = ASGITransport(app=_test_app)

    async with AsyncClient(transport=transport, base_url="http://test") as client:
        for role in ("SUPER_ADMIN", "SUPPORT_ADMIN"):
            res = await client.get(
                f"/api/v1/admin/fin-ai/evaluation/trace/{trace_id}",
                params={"tenantId": str(tenant_a), "includePayload": "true"},
                headers={"X-System-Role": role},
            )
            assert res.status_code == 200
            body = res.json()
            assert len(body) == 1
            item = body[0]

            # Strict allowlist: never expose payload / internal content fields
            assert "input_summary" not in item
            assert "output_summary" not in item
            assert "confidence_signals" not in item
            assert "truncation_report" not in item
            assert "Nội dung mật" not in res.text
            assert "chiết khấu nội bộ" not in res.text

            # Allowed technical metadata + normalized error_code preserved
            assert item["id"] == str(span.id)
            assert item["trace_id"] == str(trace_id)
            assert item["tenant_id"] == str(tenant_a)
            assert item["span_type"] == "GENERATE"
            assert item["provider_used"] == "gemini"
            assert item["model_used"] == "gemini-2.5-flash"
            assert item["input_tokens"] == 420
            assert item["output_tokens"] == 110
            assert item["latency_ms"] == 345
            assert item["error_code"] == "PROVIDER_TIMEOUT"


@pytest.mark.asyncio
async def test_admin_trace_detail_never_leaks_raw_exception_in_error_code(monkeypatch):
    tenant_a = uuid4()
    trace_id = uuid4()
    span = _sample_span(
        tenant_a,
        trace_id,
        output_summary={
            "error_code": "ValueError: secret policy text leaked from provider",
        },
    )

    async def fake_list_trace_spans(tenant_id, tid):
        return [span]

    monkeypatch.setattr(trace_store, "list_trace_spans", fake_list_trace_spans)
    transport = ASGITransport(app=_test_app)

    async with AsyncClient(transport=transport, base_url="http://test") as client:
        res = await client.get(
            f"/api/v1/admin/fin-ai/evaluation/trace/{trace_id}",
            headers={"X-System-Role": "SUPER_ADMIN"},
        )
        assert res.status_code == 200
        assert res.json()[0]["error_code"] is None
        assert "secret policy text" not in res.text


@pytest.mark.asyncio
async def test_admin_trace_endpoints_reject_non_system_admin():
    trace_id = uuid4()
    transport = ASGITransport(app=_test_app)

    async with AsyncClient(transport=transport, base_url="http://test") as client:
        for headers in ({}, {"X-System-Role": "USER"}):
            assert (
                (
                    await client.get(
                        f"/api/v1/admin/fin-ai/evaluation/trace/{trace_id}",
                        headers=headers,
                    )
                ).status_code
                == 403
            )
            assert (
                (
                    await client.get(
                        "/api/v1/admin/fin-ai/evaluation/traces/lookup",
                        params={"tenantId": str(uuid4())},
                        headers=headers,
                    )
                ).status_code
                == 403
            )


@pytest.mark.asyncio
async def test_admin_trace_lookup_uses_strict_allowlist_and_drops_input_text_and_extra_fields(monkeypatch):
    tenant_a = uuid4()
    turn_id = str(uuid4())

    async def fake_lookup(**kwargs):
        return [
            {
                "turn_id": turn_id,
                "trace_id": turn_id,
                "tenant_id": str(tenant_a),
                "conversation_id": "conv-123",
                "inbound_message_id": "msg-in-1",
                "outbound_message_id": "msg-out-1",
                "input_text": "Khách hỏi mật khẩu nội bộ và bảng giá sỉ bí mật",
                "secret_future_field": "should-never-appear",
                "status": "DONE",
                "coverage_status": "COMPLETE",
                "started_at": "2026-12-18T12:00:00+00:00",
                "duration_ms": 512,
            }
        ]

    monkeypatch.setattr(trace_store, "lookup_turns_and_traces", fake_lookup)
    transport = ASGITransport(app=_test_app)

    async with AsyncClient(transport=transport, base_url="http://test") as client:
        res = await client.get(
            "/api/v1/admin/fin-ai/evaluation/traces/lookup",
            params={"tenantId": str(tenant_a)},
            headers={"X-System-Role": "SUPER_ADMIN"},
        )
        assert res.status_code == 200
        body = res.json()
        assert len(body) == 1
        item = body[0]
        assert "input_text" not in item
        assert "secret_future_field" not in item
        assert "bảng giá sỉ bí mật" not in res.text
        assert item["turn_id"] == turn_id
        assert item["tenant_id"] == str(tenant_a)
        assert item["conversation_id"] == "conv-123"
        assert item["status"] == "DONE"


@pytest.mark.asyncio
async def test_list_trace_spans_does_not_fallback_cross_tenant_when_tenant_id_is_given(monkeypatch):
    tenant_a = uuid4()
    tenant_b = uuid4()
    trace_id = uuid4()
    queries_seen: list[dict] = []

    class FakeCursor:
        def __init__(self, docs):
            self._docs = docs

        def sort(self, *_args, **_kwargs):
            return self

        def __aiter__(self):
            self._iter = iter(self._docs)
            return self

        async def __anext__(self):
            try:
                return next(self._iter)
            except StopIteration as exc:
                raise StopAsyncIteration from exc

    class FakeCollection:
        def find(self, query):
            queries_seen.append(dict(query))
            return FakeCursor([])

    monkeypatch.setattr(trace_store, "_collection", FakeCollection())
    spans = await trace_store.list_trace_spans(tenant_b, trace_id)
    assert spans == []
    # Must only run 1 scoped query for tenant_b; never fall back to a global cross-tenant query
    assert queries_seen == [{"trace_id": str(trace_id), "tenant_id": str(tenant_b)}]
    assert str(tenant_a) not in str(queries_seen)

