from __future__ import annotations

from time import monotonic
from types import SimpleNamespace
from unittest.mock import AsyncMock
from uuid import uuid4

import httpx
import pytest
from fastapi import FastAPI

from app.api.routers import knowledge_ai, test_lab as test_lab_router
from app.application import quota_guard
from app.application.conversations import escalation_service
from app.domain.deployment import DeploymentMode, RuntimeDeploymentContext
from app.domain.observability.rate_card import (
    MICRO_CREDITS_PER_CREDIT,
    RATE_CARD_VERSION,
    compute_micro_credits,
    credits_to_micro_credits,
)
from app.domain.observability.usage_models import (
    MeasurementType,
    UsageEvent,
    UsageEventPhase,
    UsageOperation,
    UsageSurface,
)
from app.infrastructure.http import plan_entitlements
from app.infrastructure.http.plan_entitlements import (
    CachedEntitlements,
    PlanEntitlementsUnavailable,
)
from app.infrastructure.observability import usage_store


def test_rate_card_computes_integer_micro_credits_without_premature_ceil():
    gen_event = UsageEvent(
        provider_attempt_id="a1",
        logical_request_id="r1",
        event_phase=UsageEventPhase.COMPLETED,
        tenant_id="t1",
        billing_period_id="2026-12",
        surface=UsageSurface.FIN,
        operation=UsageOperation.GENERATE,
        provider="openai",
        model="gpt-6-luna",
        measurement_type=MeasurementType.ACTUAL,
        input_units=1000,
        output_units=100,
    )
    version, micro = compute_micro_credits(gen_event)
    assert version == RATE_CARD_VERSION
    assert version == "v2"
    assert micro == 2_500_000 + 1_000_000  # v2: 1k * 2.5cr + 0.1k * 10cr = 3.5 credits

    rerank_event = UsageEvent(
        provider_attempt_id="a2",
        logical_request_id="r2",
        event_phase=UsageEventPhase.COMPLETED,
        tenant_id="t1",
        billing_period_id="2026-12",
        surface=UsageSurface.FIN,
        operation=UsageOperation.RERANK,
        provider="cohere",
        model="rerank-v4.0-pro",
        measurement_type=MeasurementType.ACTUAL,
        documents_sent=12,
        billed_units=1,
    )
    _, rerank_micro = compute_micro_credits(rerank_event)
    assert rerank_micro == 2_000_000  # v2: 2.0 credits per search unit

    # STARTED events never incur micro-credits
    started_event = gen_event.model_copy(update={"event_phase": UsageEventPhase.STARTED})
    _, started_micro = compute_micro_credits(started_event)
    assert started_micro == 0

    # Top-up granted micro-credits add cleanly on top of base + adjustment
    ent = CachedEntitlements(
        features={"FIN_AI_AGENT": True},
        plan_code="ESSENTIAL",
        access_mode="FULL",
        expires_at=monotonic() + 60.0,
        ai_credits_limit=100,
        ai_credits_adjustment_delta=0,
        ai_credits_topup_granted_micro=50 * MICRO_CREDITS_PER_CREDIT,
    )
    base_m, adj_m, limit_m = quota_guard.credit_limits(ent)
    assert base_m == 100 * MICRO_CREDITS_PER_CREDIT
    assert adj_m == 0
    assert limit_m == 150 * MICRO_CREDITS_PER_CREDIT

    # All 4 plan tiers resolve v2 limits when workspace quotas do not define AI_CREDITS
    expected_plan_limits = {
        ("ESSENTIAL", "TRIAL"): 500,
        ("ESSENTIAL", "ACTIVE"): 4_000,
        ("ADVANCED", "ACTIVE"): 10_000,
        ("EXPERT", "ACTIVE"): 25_000,
    }
    for (plan_code, sub_status), expected_credits in expected_plan_limits.items():
        plan_ent = CachedEntitlements(
            features={"FIN_AI_AGENT": True},
            plan_code=plan_code,
            subscription_status=sub_status,
            access_mode="FULL",
            expires_at=monotonic() + 60.0,
            ai_credits_limit=None,
            ai_credits_adjustment_delta=0,
        )
        base_plan, _, eff_plan = quota_guard.credit_limits(plan_ent)
        assert base_plan == expected_credits * MICRO_CREDITS_PER_CREDIT
        assert eff_plan == expected_credits * MICRO_CREDITS_PER_CREDIT

    # Mixed v1 + v2 events in the same period normalize v1 (x1000) onto v2 scale
    v1_doc = {"rate_card_version": "v1", "micro_credits": 3_500}
    v2_doc = {"rate_card_version": "v2", "micro_credits": 2_000_000}
    assert usage_store._normalized_micro_credits(v1_doc) == 3_500_000
    assert usage_store._normalized_micro_credits(v2_doc) == 2_000_000
    assert (
        usage_store._normalized_micro_credits(v1_doc)
        + usage_store._normalized_micro_credits(v2_doc)
        == 5_500_000
    )


@pytest.mark.asyncio
async def test_quota_guard_distinguishes_exceeded_unavailable_grace_delta_and_indexing(monkeypatch):
    tenant_id = "tenant-a"
    now = monotonic()
    plan_entitlements.invalidate(tenant_id)
    monkeypatch.setenv("AI_QUOTA_ENFORCEMENT_ENABLED", "true")

    # 1. Verified exceeded -> AI_QUOTA_EXCEEDED
    ent = CachedEntitlements(
        features={"FIN_AI_AGENT": True},
        plan_code="ESSENTIAL",
        access_mode="FULL",
        expires_at=now + 60.0,
        billing_period_id="2026-12-01..2027-01-01",
        ai_credits_limit=100,
        ai_credits_adjustment_delta=0,
        stale_until=now + 360.0,
    )
    monkeypatch.setattr(
        plan_entitlements, "get_ai_quota_entitlements", AsyncMock(return_value=ent)
    )
    monkeypatch.setattr(
        usage_store,
        "read_quota_usage",
        AsyncMock(return_value=credits_to_micro_credits(100)),
    )

    decision = await quota_guard.check_quota(tenant_id, UsageSurface.FIN)
    assert decision.status is quota_guard.QuotaStatus.AI_QUOTA_EXCEEDED
    assert decision.allowed is False

    # 2. Additive SUPER_ADMIN delta (+50 credits) immediately lifts effective ceiling to 150 -> ALLOWED
    ent_with_delta = CachedEntitlements(
        features={"FIN_AI_AGENT": True},
        plan_code="ESSENTIAL",
        access_mode="FULL",
        expires_at=now + 60.0,
        billing_period_id="2026-12-01..2027-01-01",
        ai_credits_limit=100,
        ai_credits_adjustment_delta=50,
        stale_until=now + 360.0,
    )
    monkeypatch.setattr(
        plan_entitlements, "get_ai_quota_entitlements", AsyncMock(return_value=ent_with_delta)
    )
    decision_after_delta = await quota_guard.check_quota(tenant_id, UsageSurface.FIN)
    assert decision_after_delta.status is quota_guard.QuotaStatus.ALLOWED
    assert decision_after_delta.allowed is True

    # 3. INDEXING uses separate rate-limit policy (NOT blocked when customer reply quota is exhausted)
    monkeypatch.setattr(
        plan_entitlements, "get_ai_quota_entitlements", AsyncMock(return_value=ent)
    )
    indexing_decision = await quota_guard.check_quota(tenant_id, UsageSurface.INDEXING)
    assert indexing_decision.status is quota_guard.QuotaStatus.ALLOWED

    # 4. Entitlements unreachable -> AI_QUOTA_UNAVAILABLE (never reports AI_QUOTA_EXCEEDED)
    monkeypatch.setattr(
        plan_entitlements,
        "get_ai_quota_entitlements",
        AsyncMock(side_effect=PlanEntitlementsUnavailable()),
    )
    unavail = await quota_guard.check_quota(tenant_id, UsageSurface.FIN)
    assert unavail.status is quota_guard.QuotaStatus.AI_QUOTA_UNAVAILABLE
    assert unavail.allowed is False


@pytest.mark.asyncio
async def test_fin_quota_handoff_uses_zero_llm_prevents_double_handoff_and_respects_shadow(
    monkeypatch,
):
    tenant_id = uuid4()
    bot_version = SimpleNamespace(id=uuid4())
    localize_mock = AsyncMock(side_effect=AssertionError("LLM localization MUST NOT be called!"))
    send_message_mock = AsyncMock(return_value={"data": {"id": "msg-1"}})
    request_handoff_mock = AsyncMock(return_value=True)

    monkeypatch.setattr(escalation_service, "localize_system_message", localize_mock)
    monkeypatch.setattr(escalation_service.platform_gateway, "send_message", send_message_mock)
    monkeypatch.setattr(
        escalation_service.platform_gateway, "request_ai_handoff", request_handoff_mock
    )
    monkeypatch.setattr(escalation_service, "emit_event", AsyncMock())
    monkeypatch.setattr(
        escalation_service,
        "_handoff_settings",
        AsyncMock(
            return_value=SimpleNamespace(
                attach_conversation_summary=False,
                customer_message_enabled=True,
                customer_message="Đang chuyển sang nhân viên hỗ trợ.",
            )
        ),
    )
    monkeypatch.setattr(escalation_service.analytics_store, "record_handoff", AsyncMock())
    monkeypatch.setattr(escalation_service.conversation_state_store, "update_turn", AsyncMock())

    # (a) LIVE mode: Zero-LLM handoff even for English customer message
    monkeypatch.setattr(
        escalation_service.deployment_control,
        "resolve_mode",
        AsyncMock(return_value=DeploymentMode.LIVE),
    )
    live_deployment = RuntimeDeploymentContext(
        tenant_id=tenant_id,
        bot_version_id=bot_version.id,
        mode=DeploymentMode.LIVE,
        channel_type="WEB_WIDGET",
        channel_id="ch-1",
    )
    await escalation_service.handoff(
        turn_id=uuid4(),
        tenant_id=tenant_id,
        bot_version=bot_version,
        conversation_id="conv-1",
        turn_raw_text="Hello, I need help with my invoice!",
        reason="AI_QUOTA_EXCEEDED",
        task_summaries=[],
        deployment=live_deployment,
        skip_llm_localization=True,
    )
    assert localize_mock.await_count == 0
    # 1 INTERNAL note + 1 OUTBOUND static customer notice
    assert send_message_mock.await_count == 2
    assert send_message_mock.await_args_list[1].args[0]["direction"] == "OUTBOUND"

    # (b) Concurrent second message / already-assigned human agent (request_ai_handoff returns False)
    send_message_mock.reset_mock()
    request_handoff_mock.return_value = False
    await escalation_service.handoff(
        turn_id=uuid4(),
        tenant_id=tenant_id,
        bot_version=bot_version,
        conversation_id="conv-1",
        turn_raw_text="Second concurrent message",
        reason="AI_QUOTA_EXCEEDED",
        task_summaries=[],
        deployment=live_deployment,
        skip_llm_localization=True,
    )
    assert send_message_mock.await_count == 0
    assert localize_mock.await_count == 0

    # (c) SHADOW mode: NEVER sends any outbound customer message
    send_message_mock.reset_mock()
    request_handoff_mock.return_value = True
    monkeypatch.setattr(
        escalation_service.deployment_control,
        "resolve_mode",
        AsyncMock(return_value=DeploymentMode.SHADOW),
    )
    shadow_deployment = RuntimeDeploymentContext(
        tenant_id=tenant_id,
        bot_version_id=bot_version.id,
        mode=DeploymentMode.SHADOW,
        channel_type="WEB_WIDGET",
        channel_id="ch-1",
    )
    await escalation_service.handoff(
        turn_id=uuid4(),
        tenant_id=tenant_id,
        bot_version=bot_version,
        conversation_id="conv-shadow",
        turn_raw_text="Hello in shadow mode",
        reason="AI_QUOTA_EXCEEDED",
        task_summaries=[],
        deployment=shadow_deployment,
        skip_llm_localization=True,
    )
    assert localize_mock.await_count == 0
    # Only INTERNAL note, zero OUTBOUND customer messages
    assert send_message_mock.await_count == 1
    assert send_message_mock.await_args_list[0].args[0]["direction"] == "INTERNAL"


@pytest.mark.asyncio
async def test_copilot_and_test_lab_return_429_and_503_without_handoff(monkeypatch):
    tenant_id = str(uuid4())
    test_app = FastAPI()
    test_app.include_router(knowledge_ai.router)
    test_app.include_router(test_lab_router.router)
    transport = httpx.ASGITransport(app=test_app)

    async with httpx.AsyncClient(transport=transport, base_url="http://test") as client:
        # AI_QUOTA_EXCEEDED -> 429
        monkeypatch.setattr(
            quota_guard,
            "check_quota",
            AsyncMock(
                return_value=quota_guard.QuotaDecision(
                    status=quota_guard.QuotaStatus.AI_QUOTA_EXCEEDED
                )
            ),
        )
        res_copilot_429 = await client.post(
            "/api/v1/knowledge/ai/copilot/suggest",
            headers={"X-Tenant-Id": tenant_id},
            json={"query": "Summarize refund policy"},
        )
        assert res_copilot_429.status_code == 429
        assert "AI_QUOTA_EXCEEDED" in res_copilot_429.text

        res_testlab_429 = await client.post(
            "/api/v1/fin-ai/test-lab/runs",
            headers={"X-Tenant-Id": tenant_id, "X-User-Id": "u1", "X-User-Role": "ADMIN"},
            json={"question": "What is your refund policy?"},
        )
        assert res_testlab_429.status_code == 429
        assert "AI_QUOTA_EXCEEDED" in res_testlab_429.text

        # AI_QUOTA_UNAVAILABLE -> 503
        monkeypatch.setattr(
            quota_guard,
            "check_quota",
            AsyncMock(
                return_value=quota_guard.QuotaDecision(
                    status=quota_guard.QuotaStatus.AI_QUOTA_UNAVAILABLE
                )
            ),
        )
        res_copilot_503 = await client.post(
            "/api/v1/knowledge/ai/copilot/suggest",
            headers={"X-Tenant-Id": tenant_id},
            json={"query": "Summarize refund policy"},
        )
        assert res_copilot_503.status_code == 503
        assert "AI_QUOTA_UNAVAILABLE" in res_copilot_503.text

        res_testlab_503 = await client.post(
            "/api/v1/fin-ai/test-lab/runs",
            headers={"X-Tenant-Id": tenant_id, "X-User-Id": "u1", "X-User-Role": "ADMIN"},
            json={"question": "What is your refund policy?"},
        )
        assert res_testlab_503.status_code == 503
        assert "AI_QUOTA_UNAVAILABLE" in res_testlab_503.text

        # Golden Suite also enforces quota (503 when unavailable, 429 when exceeded)
        res_golden_503 = await client.post(
            "/api/v1/fin-ai/test-lab/golden-cases/runs",
            headers={"X-Tenant-Id": tenant_id, "X-User-Id": "u1", "X-User-Role": "ADMIN"},
            json={},
        )
        assert res_golden_503.status_code == 503
        assert "AI_QUOTA_UNAVAILABLE" in res_golden_503.text

        monkeypatch.setattr(
            quota_guard,
            "check_quota",
            AsyncMock(
                return_value=quota_guard.QuotaDecision(
                    status=quota_guard.QuotaStatus.AI_QUOTA_EXCEEDED
                )
            ),
        )
        res_golden_429 = await client.post(
            "/api/v1/fin-ai/test-lab/golden-cases/runs",
            headers={"X-Tenant-Id": tenant_id, "X-User-Id": "u1", "X-User-Role": "ADMIN"},
            json={},
        )
        assert res_golden_429.status_code == 429
        assert "AI_QUOTA_EXCEEDED" in res_golden_429.text


@pytest.mark.asyncio
async def test_enforcement_disabled_restores_observe_only_even_on_usage_store_error(monkeypatch):
    tenant_id = "tenant-a"
    now = monotonic()
    ent = CachedEntitlements(
        features={"FIN_AI_AGENT": True},
        plan_code="ESSENTIAL",
        access_mode="FULL",
        expires_at=now + 60.0,
        billing_period_id="2026-12-01T00:00:00..2027-01-01T00:00:00",
        ai_credits_limit=100,
        stale_until=now + 360.0,
    )
    monkeypatch.setenv("AI_QUOTA_ENFORCEMENT_ENABLED", "false")
    monkeypatch.setattr(
        plan_entitlements, "get_ai_quota_entitlements", AsyncMock(return_value=ent)
    )
    monkeypatch.setattr(
        usage_store,
        "read_quota_usage",
        AsyncMock(side_effect=RuntimeError("MongoDB temporarily unreachable")),
    )
    decision = await quota_guard.check_quota(tenant_id, UsageSurface.FIN)
    assert decision.status is quota_guard.QuotaStatus.ALLOWED
    assert decision.reason == "ENFORCEMENT_DISABLED"
