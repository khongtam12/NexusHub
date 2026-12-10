from unittest.mock import AsyncMock
from types import SimpleNamespace
from uuid import uuid4

from app.application.conversations import escalation_service, runtime_routing
from app.domain.deployment import DeploymentMode


async def test_customer_followup_does_not_reclaim_an_unassigned_handoff(monkeypatch):
    update = AsyncMock()
    monkeypatch.setattr(runtime_routing.platform_gateway, "update_conversation_status", update)

    should_run = await runtime_routing.ensure_mode_ownership(
        "conversation-1",
        {"status": "PENDING_AGENT", "assignedAgentId": None, "awaitingHumanHandoff": True},
        DeploymentMode.LIVE,
    )

    assert should_run is False
    update.assert_not_awaited()


async def test_duplicate_or_superseded_handoff_sends_no_note_or_notice(monkeypatch):
    claim = AsyncMock(return_value=False)
    send = AsyncMock()
    monkeypatch.setattr(escalation_service.deployment_control, "resolve_mode",
                        AsyncMock(return_value=DeploymentMode.LIVE))
    monkeypatch.setattr(escalation_service.platform_gateway, "request_ai_handoff", claim)
    monkeypatch.setattr(escalation_service.platform_gateway, "send_message", send)
    monkeypatch.setattr(escalation_service.conversation_state_store, "update_turn", AsyncMock())

    tenant_id = uuid4()
    await escalation_service.handoff(
        turn_id=uuid4(), tenant_id=tenant_id, bot_version=SimpleNamespace(id=uuid4()),
        conversation_id="conversation-1", turn_raw_text="Xin gặp nhân viên", reason="user_requested_agent",
        task_summaries=[],
        deployment=SimpleNamespace(customer_visible=True, channel_type="WEB_WIDGET", channel_id="channel-1"),
    )

    claim.assert_awaited_once_with("conversation-1", str(tenant_id), "user_requested_agent")
    send.assert_not_awaited()


async def test_shadow_handoff_never_requests_live_assignment(monkeypatch):
    claim = AsyncMock()
    send = AsyncMock(return_value={"data": {"id": "internal-note"}})
    monkeypatch.setattr(escalation_service.deployment_control, "resolve_mode",
                        AsyncMock(return_value=DeploymentMode.SHADOW))
    monkeypatch.setattr(escalation_service.platform_gateway, "request_ai_handoff", claim)
    monkeypatch.setattr(escalation_service.platform_gateway, "send_message", send)
    monkeypatch.setattr(escalation_service, "emit_event", AsyncMock())
    monkeypatch.setattr(escalation_service, "_handoff_settings",
                        AsyncMock(return_value=SimpleNamespace(attach_conversation_summary=True)))
    monkeypatch.setattr(escalation_service.analytics_store, "record_handoff", AsyncMock())
    monkeypatch.setattr(escalation_service.conversation_state_store, "update_turn", AsyncMock())

    await escalation_service.handoff(
        turn_id=uuid4(), tenant_id=uuid4(), bot_version=SimpleNamespace(id=uuid4()),
        conversation_id="conversation-1", turn_raw_text="Xin gặp nhân viên", reason="user_requested_agent",
        task_summaries=[],
        deployment=SimpleNamespace(customer_visible=False, channel_type="WEB_WIDGET", channel_id="channel-1"),
    )

    claim.assert_not_awaited()
    send.assert_awaited_once()
    assert send.await_args.args[0]["direction"] == "INTERNAL"
