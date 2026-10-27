from uuid import uuid4

import pytest

from app.application import deployment_control
from app.domain.deployment import DeploymentMode, DeploymentSettings
from app.api.contracts.deployment import UpdateDeploymentSettingsRequest


@pytest.mark.asyncio
async def test_channel_override_wins_over_tenant_mode(monkeypatch):
    tenant_id = uuid4()
    bot_id = uuid4()

    async def fake_get(_tenant_id, _bot_id):
        return DeploymentSettings(
            tenant_id=tenant_id,
            bot_version_id=bot_id,
            mode=DeploymentMode.SHADOW,
            channel_type_modes={"EMAIL": DeploymentMode.OFF, "WEB_WIDGET": DeploymentMode.LIVE},
            channel_modes={"widget-vip": DeploymentMode.OFF},
        )

    monkeypatch.setattr(deployment_control.deployment_store, "get", fake_get)
    monkeypatch.setattr(deployment_control.settings, "fin_ai_global_enabled", True)

    assert await deployment_control.resolve_mode(tenant_id, bot_id, "email") == DeploymentMode.OFF
    assert await deployment_control.resolve_mode(tenant_id, bot_id, "WEB_WIDGET") == DeploymentMode.LIVE
    assert await deployment_control.resolve_mode(
        tenant_id, bot_id, "WEB_WIDGET", "widget-vip"
    ) == DeploymentMode.OFF
    assert await deployment_control.resolve_mode(tenant_id, bot_id, "TELEGRAM") == DeploymentMode.SHADOW


@pytest.mark.asyncio
async def test_global_kill_switch_always_returns_off(monkeypatch):
    monkeypatch.setattr(deployment_control.settings, "fin_ai_global_enabled", False)
    assert await deployment_control.resolve_mode(uuid4(), uuid4(), "WEB_WIDGET") == DeploymentMode.OFF


@pytest.mark.asyncio
async def test_tenant_off_dominates_saved_live_channel_override(monkeypatch):
    tenant_id, bot_id = uuid4(), uuid4()

    async def fake_get(*_args):
        return DeploymentSettings(
            tenant_id=tenant_id, bot_version_id=bot_id, mode=DeploymentMode.OFF,
            channel_modes={"widget-main": DeploymentMode.LIVE},
        )

    monkeypatch.setattr(deployment_control.deployment_store, "get", fake_get)
    monkeypatch.setattr(deployment_control.settings, "fin_ai_global_enabled", True)

    assert await deployment_control.resolve_mode(
        tenant_id, bot_id, "WEB_WIDGET", "widget-main"
    ) is DeploymentMode.OFF


@pytest.mark.asyncio
async def test_resolve_context_normalizes_channel_and_exposes_visibility(monkeypatch):
    tenant_id = uuid4()
    bot_id = uuid4()

    async def fake_resolve_mode(_tenant_id, _bot_id, channel_type, channel_id=None):
        assert channel_type == "WEB_WIDGET"
        assert channel_id == "widget-main"
        return DeploymentMode.LIVE

    monkeypatch.setattr(deployment_control, "resolve_mode", fake_resolve_mode)

    context = await deployment_control.resolve_context(
        tenant_id, bot_id, " web_widget ", " widget-main "
    )

    assert context.channel_type == "WEB_WIDGET"
    assert context.channel_id == "widget-main"
    assert context.mode == DeploymentMode.LIVE
    assert context.customer_visible is True


@pytest.mark.asyncio
async def test_storage_failure_fails_closed(monkeypatch):
    async def broken_get(_tenant_id, _bot_id):
        raise RuntimeError("mongo unavailable")

    monkeypatch.setattr(deployment_control.deployment_store, "get", broken_get)
    monkeypatch.setattr(deployment_control.settings, "fin_ai_global_enabled", True)
    assert await deployment_control.resolve_mode(uuid4(), uuid4(), "WEB_WIDGET") == DeploymentMode.OFF


def test_legacy_channel_modes_are_migrated_to_type_overrides():
    request = UpdateDeploymentSettingsRequest.model_validate({
        "mode": "SHADOW",
        "channel_modes": {"EMAIL": "OFF", "TELEGRAM": "LIVE"},
    })

    assert request.channel_type_modes == {
        "EMAIL": DeploymentMode.OFF,
        "TELEGRAM": DeploymentMode.LIVE,
    }
    assert request.channel_modes == {}


@pytest.mark.asyncio
async def test_update_rejects_channel_ids_outside_tenant(monkeypatch):
    class FakeDirectory:
        async def list_channel_ids(self, tenant_id):
            return {"widget-main"}

    async def should_not_update(*args, **kwargs):
        raise AssertionError("store must not be updated with an unknown channel")

    monkeypatch.setattr(deployment_control, "get_channel_directory", lambda: FakeDirectory())
    monkeypatch.setattr(deployment_control.deployment_store, "update", should_not_update)

    with pytest.raises(deployment_control.UnknownChannelIdsError) as exc_info:
        await deployment_control.update_settings(
            uuid4(),
            uuid4(),
            DeploymentMode.SHADOW,
            {},
            {"telegram-other-tenant": DeploymentMode.LIVE},
            "admin-1",
            "invalid override",
        )

    assert exc_info.value.channel_ids == {"telegram-other-tenant"}


@pytest.mark.asyncio
async def test_update_accepts_owned_channel_ids(monkeypatch):
    tenant_id = uuid4()
    bot_id = uuid4()
    expected = DeploymentSettings(
        tenant_id=tenant_id,
        bot_version_id=bot_id,
        mode=DeploymentMode.SHADOW,
        channel_type_modes={"TELEGRAM": DeploymentMode.OFF},
        channel_modes={"telegram-main": DeploymentMode.LIVE},
    )

    class FakeDirectory:
        async def list_channel_ids(self, checked_tenant_id):
            assert checked_tenant_id == tenant_id
            return {"telegram-main"}

    async def fake_update(*args):
        assert args[0] == tenant_id
        assert args[1] == bot_id
        assert args[3] == {"TELEGRAM": DeploymentMode.OFF}
        assert args[4] == {"telegram-main": DeploymentMode.LIVE}
        return expected

    monkeypatch.setattr(deployment_control, "get_channel_directory", lambda: FakeDirectory())
    monkeypatch.setattr(deployment_control.deployment_store, "update", fake_update)

    result = await deployment_control.update_settings(
        tenant_id,
        bot_id,
        DeploymentMode.SHADOW,
        {"TELEGRAM": DeploymentMode.OFF},
        {"telegram-main": DeploymentMode.LIVE},
        "admin-1",
        "enable production bot",
    )

    assert result == expected
