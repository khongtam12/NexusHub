from datetime import datetime, timezone
from types import SimpleNamespace
from unittest.mock import AsyncMock
from uuid import uuid4

from fastapi import FastAPI
from httpx import ASGITransport, AsyncClient
from pydantic import SecretStr
from pymongo.errors import PyMongoError

from app.api.routers import tenant_ai_usage
from app.infrastructure.http.plan_entitlements import CachedEntitlements
from app.infrastructure.observability import usage_store


async def test_usage_requires_gateway_and_reports_period_totals(monkeypatch):
    monkeypatch.setattr(tenant_ai_usage.settings, "ai_usage_gateway_token", SecretStr("test-token"))
    monkeypatch.setenv("AI_QUOTA_ENFORCEMENT_ENABLED", "true")
    start = datetime(2026, 12, 1, tzinfo=timezone.utc)
    end = datetime(2027, 1, 1, tzinfo=timezone.utc)
    monkeypatch.setattr(tenant_ai_usage.plan_entitlements, "get_ai_quota_entitlements", AsyncMock(
        return_value=CachedEntitlements({}, "ESSENTIAL", "FULL", 0,
            billing_period_id="period-1", ai_credits_limit=3, ai_credits_adjustment_delta=-1,
            current_period_start=start, current_period_end=end),
    ))
    ledger = AsyncMock(return_value=[
        {"_id": {"surface": "FIN", "operation": "RERANK", "measurement": "ACTUAL"},
         "calls": 1, "micro_credits": 1_600_000, "billed_units": 3, "documents": 18, "raw_payload": "private"},
        {"_id": {"surface": "INDEXING", "operation": "INDEX_EMBEDDING", "measurement": "ESTIMATED"},
         "calls": 1, "micro_credits": 500_000, "input_tokens": 900},
        {"_id": {"surface": "FIN", "operation": "GENERATE", "measurement": "UNKNOWN"}, "calls": 1},
    ])
    monkeypatch.setattr(usage_store, "read_period_breakdown", ledger)
    daily = AsyncMock(return_value=[{"_id": "2026-12-20", "micro_credits": 50, "calls": 1}])
    monkeypatch.setattr(usage_store, "read_daily_breakdown", daily)
    monkeypatch.setattr(tenant_ai_usage, "datetime", SimpleNamespace(
        now=lambda tz: datetime(2026, 12, 20, 12, tzinfo=tz), combine=datetime.combine,
    ))
    app = FastAPI()
    app.include_router(tenant_ai_usage.router)
    tenant = str(uuid4())
    headers = {"X-Tenant-Id": tenant}
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as client:
        assert (await client.get("/api/v1/fin-ai/usage/summary", headers=headers)).status_code == 403
        ledger.assert_not_awaited()
        headers["X-AI-Usage-Gateway-Token"] = "test-token"
        response = await client.get("/api/v1/fin-ai/usage/summary", headers=headers)
        assert response.status_code == 200
        result = response.json()
        assert result["used_micro_credits"] == 2_100_000
        assert result["quota_tracked_micro_credits"] == 1_600_000
        assert result["indexing_observed_micro_credits"] == 500_000
        assert result["quota_status"] == "WARNING_80"
        assert result["measurement_counts"] == {"ACTUAL": 1, "ESTIMATED": 1, "UNKNOWN": 1}
        assert result["total_rerank_billed_units"] == 3
        assert "private" not in response.text
        assert response.headers["Cache-Control"] == "private, no-store"
        assert ledger.await_args.args[:4] == (tenant, "period-1", start, end)
        assert (await client.get("/api/v1/fin-ai/usage/daily?days=91", headers=headers)).status_code == 422
        response = await client.get("/api/v1/fin-ai/usage/daily?days=7", headers=headers)
        assert response.status_code == 200
        days = response.json()["days"]
        assert len(days) == 7 and days[0]["date_utc"] == "2026-12-14"
        assert days[0]["micro_credits"] == 0 and days[-1]["micro_credits"] == 50
        assert daily.await_args.args[1] == datetime(2026, 12, 14, tzinfo=timezone.utc)
        ledger.side_effect = PyMongoError("Usage store down")
        assert (await client.get("/api/v1/fin-ai/usage/summary", headers=headers)).status_code == 503


async def test_quota_query_filters_surfaces_and_counts_monthly_rows_within_period(monkeypatch):
    async def rows():
        yield {"micro_credits": 42}

    aggregate = AsyncMock(return_value=rows())
    monkeypatch.setattr(usage_store, "_events_collection", SimpleNamespace(aggregate=aggregate))
    start = datetime(2026, 12, 12, tzinfo=timezone.utc)
    end = datetime(2027, 1, 12, tzinfo=timezone.utc)
    assert await usage_store.read_quota_usage("tenant-a", "period-1", start, end) == 42
    filters = aggregate.await_args.args[0][0]["$match"]
    assert filters["tenant_id"] == "tenant-a"
    assert filters["event_phase"]["$in"] == ["COMPLETED", "UNKNOWN"]
    assert "INDEXING" not in filters["surface"]["$in"]
    assert filters["$or"][0] == {"billing_period_id": "period-1"}
    assert filters["$or"][1]["recorded_at"] == {"$gte": start, "$lt": end}
