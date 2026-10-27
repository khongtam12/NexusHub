from uuid import uuid4

import pytest
from fastapi import HTTPException

from app.api.contracts.handoff import UpdateHandoffSettingsRequest
from app.api.routers import handoff
from app.application.conversations import escalation_service
from app.bot_version import BotVersionConfig, RuntimeLimits
from app.domain.deployment import DeploymentMode, RuntimeDeploymentContext
from app.domain.handoff import HandoffSettings
from app.infrastructure.http import process_event_gateway


@pytest.mark.asyncio
async def test_owner_can_save_handoff_settings(monkeypatch):
    tenant_id, bot_id = uuid4(), uuid4()

    async def ids(_raw): return tenant_id, bot_id
    async def update(*args, **kwargs):
        assert args[2] == 1
        assert args[3] is False
        assert args[4] == "owner-1"
        assert kwargs["customer_message_enabled"] is True
        return HandoffSettings(
            tenant_id=tenant_id, bot_version_id=bot_id, configured=True,
            max_clarification_attempts=1, attach_conversation_summary=False,
        )

    monkeypatch.setattr(handoff, "_ids", ids)
    monkeypatch.setattr(handoff.handoff_store, "update", update)

    result = await handoff.update_handoff_settings(
        UpdateHandoffSettingsRequest(
            max_clarification_attempts=1, attach_conversation_summary=False,
        ),
        x_tenant_id=str(tenant_id), x_user_id="owner-1", x_user_role="OWNER",
    )

    assert result.configured is True
    assert result.max_clarification_attempts == 1


@pytest.mark.asyncio
async def test_member_cannot_update_handoff_settings():
    with pytest.raises(HTTPException) as exc_info:
        await handoff.update_handoff_settings(
            UpdateHandoffSettingsRequest(
                max_clarification_attempts=2, attach_conversation_summary=True,
            ),
            x_tenant_id=str(uuid4()), x_user_id="member-1", x_user_role="MEMBER",
        )

    assert exc_info.value.status_code == 403


@pytest.mark.asyncio
async def test_zero_clarification_attempts_hands_off_immediately(monkeypatch):
    tenant_id, bot_id, turn_id = uuid4(), uuid4(), uuid4()

    async def settings(*_args):
        return HandoffSettings(
            tenant_id=tenant_id, bot_version_id=bot_id, configured=True,
            max_clarification_attempts=0,
        )

    async def increment(_conversation_id): return 1
    reset_called = False

    async def reset(_conversation_id):
        nonlocal reset_called
        reset_called = True

    monkeypatch.setattr(escalation_service, "_handoff_settings", settings)
    monkeypatch.setattr(
        process_event_gateway,
        "increment_clarification_count",
        increment,
        raising=False,
    )
    monkeypatch.setattr(
        process_event_gateway,
        "reset_clarification_count",
        reset,
        raising=False,
    )

    result = await escalation_service.ask_clarification(
        conversation_id="conversation-1",
        bot_version=BotVersionConfig(
            id=bot_id,
            tenant_id=tenant_id,
            runtime_limits=RuntimeLimits(
                max_retrieval_reformulate=1, max_clarification_turns=2,
                confirm_ttl_seconds=60, max_tool_retry=1, turn_timeout_seconds=30,
                rate_limit_per_enduser_hour=10, rate_limit_per_tenant_hour=100,
            ),
            policy_rules=[],
        ),
        turn_raw_text="unknown",
        task_summaries=[],
        turn_id=turn_id,
        tenant_id=tenant_id,
        deployment=RuntimeDeploymentContext(
            tenant_id=tenant_id, bot_version_id=bot_id,
            channel_type="WEB_WIDGET", mode=DeploymentMode.SHADOW,
        ),
    )

    assert result is False
    assert reset_called is True
