from uuid import uuid4

import pytest

from app.application import deployment_control
from app.schemas.deployment import DeploymentMode, DeploymentSettings


@pytest.mark.asyncio
async def test_channel_override_wins_over_tenant_mode(monkeypatch):
    tenant_id = uuid4()
    bot_id = uuid4()

    async def fake_get(_tenant_id, _bot_id):
        return DeploymentSettings(
            tenant_id=tenant_id,
            bot_version_id=bot_id,
            mode=DeploymentMode.SHADOW,
            channel_modes={"EMAIL": DeploymentMode.OFF, "WEB_WIDGET": DeploymentMode.LIVE},
        )

    monkeypatch.setattr(deployment_control.deployment_store, "get", fake_get)
    monkeypatch.setattr(deployment_control.settings, "fin_ai_global_enabled", True)

    assert await deployment_control.resolve_mode(tenant_id, bot_id, "email") == DeploymentMode.OFF
    assert await deployment_control.resolve_mode(tenant_id, bot_id, "WEB_WIDGET") == DeploymentMode.LIVE
    assert await deployment_control.resolve_mode(tenant_id, bot_id, "TELEGRAM") == DeploymentMode.SHADOW


@pytest.mark.asyncio
async def test_global_kill_switch_always_returns_off(monkeypatch):
    monkeypatch.setattr(deployment_control.settings, "fin_ai_global_enabled", False)
    assert await deployment_control.resolve_mode(uuid4(), uuid4(), "WEB_WIDGET") == DeploymentMode.OFF


@pytest.mark.asyncio
async def test_resolve_context_normalizes_channel_and_exposes_visibility(monkeypatch):
    tenant_id = uuid4()
    bot_id = uuid4()

    async def fake_resolve_mode(_tenant_id, _bot_id, channel_type):
        assert channel_type == "WEB_WIDGET"
        return DeploymentMode.LIVE

    monkeypatch.setattr(deployment_control, "resolve_mode", fake_resolve_mode)

    context = await deployment_control.resolve_context(
        tenant_id, bot_id, " web_widget "
    )

    assert context.channel_type == "WEB_WIDGET"
    assert context.mode == DeploymentMode.LIVE
    assert context.customer_visible is True


@pytest.mark.asyncio
async def test_storage_failure_fails_closed(monkeypatch):
    async def broken_get(_tenant_id, _bot_id):
        raise RuntimeError("mongo unavailable")

    monkeypatch.setattr(deployment_control.deployment_store, "get", broken_get)
    monkeypatch.setattr(deployment_control.settings, "fin_ai_global_enabled", True)
    assert await deployment_control.resolve_mode(uuid4(), uuid4(), "WEB_WIDGET") == DeploymentMode.OFF
