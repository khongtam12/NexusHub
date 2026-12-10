from uuid import uuid4

import pytest
from fastapi import HTTPException

from app.api.contracts.deployment import UpdateDeploymentSettingsRequest
from app.api.routers import deployment
from app.domain.channels import ChannelIdentity, ChannelType
from app.domain.deployment import DeploymentMode, DeploymentSettings


@pytest.mark.asyncio
async def test_initial_routing_uses_effective_channel_mode(monkeypatch):
    tenant_id = uuid4()

    async def get_settings(requested_tenant_id, bot_version_id):
        assert requested_tenant_id == tenant_id
        assert bot_version_id is None
        return DeploymentSettings(
            tenant_id=tenant_id,
            mode=DeploymentMode.SHADOW,
            channel_type_modes={ChannelType.WEB_WIDGET: DeploymentMode.LIVE},
            channel_modes={"widget-human": DeploymentMode.OFF},
        )

    monkeypatch.setattr(deployment.deployment_control, "get_settings", get_settings)
    monkeypatch.setattr(deployment.settings, "fin_ai_global_enabled", True)

    assert await deployment.read_initial_routing(
        ChannelType.WEB_WIDGET, "widget-fin", str(tenant_id)
    ) == {"finLive": True}
    assert await deployment.read_initial_routing(
        ChannelType.WEB_WIDGET, "widget-human", str(tenant_id)
    ) == {"finLive": False}
    assert await deployment.read_initial_routing(
        ChannelType.TELEGRAM, "telegram-preview", str(tenant_id)
    ) == {"finLive": False}

    monkeypatch.setattr(deployment.settings, "fin_ai_global_enabled", False)
    assert await deployment.read_initial_routing(
        ChannelType.WEB_WIDGET, "widget-fin", str(tenant_id)
    ) == {"finLive": False}


@pytest.mark.asyncio
async def test_deployment_channels_are_scoped_to_current_tenant(monkeypatch):
    tenant_id = uuid4()

    class Directory:
        async def list_channels(self, requested_tenant_id):
            assert requested_tenant_id == tenant_id
            return [ChannelIdentity(id="web", channel_type="WEB_WIDGET", display_name="Support")]

    monkeypatch.setattr(deployment, "get_channel_directory", Directory)
    channels = await deployment.read_deployment_channels(str(tenant_id), "CUSTOM")
    assert [channel.model_dump() for channel in channels] == [{
        "id": "web", "channel_type": "WEB_WIDGET", "display_name": "Support",
        "active": True, "target_inbox_id": None,
    }]

    with pytest.raises(HTTPException) as denied:
        await deployment.read_deployment_channels(str(tenant_id), "USER")
    assert denied.value.status_code == 403


@pytest.mark.asyncio
async def test_channel_directory_unavailable_does_not_break_deployment_reads(monkeypatch):
    tenant_id = uuid4()

    def unavailable():
        raise deployment.ChannelDirectoryUnavailableError("not reachable")

    async def get_settings(requested_tenant_id):
        assert requested_tenant_id == tenant_id
        return DeploymentSettings(tenant_id=tenant_id, mode=DeploymentMode.SHADOW)

    monkeypatch.setattr(deployment, "get_channel_directory", unavailable)
    monkeypatch.setattr(deployment.deployment_control, "get_settings", get_settings)
    with pytest.raises(HTTPException) as exc:
        await deployment.read_deployment_channels(str(tenant_id), "CUSTOM")
    assert exc.value.status_code == 503
    assert (await deployment.read_deployment(str(tenant_id), "CUSTOM")).mode is DeploymentMode.SHADOW


@pytest.mark.asyncio
async def test_live_promotion_is_blocked_without_passing_golden_suite(monkeypatch):
    tenant_id = uuid4()

    async def fake_gate(*_args):
        return {"ready": False, "gates": [{"code": "EVALUATION_PASSED", "passed": False}]}
    async def should_not_update(*_args, **_kwargs):
        raise AssertionError("deployment must not update when the release gate fails")

    monkeypatch.setattr(deployment.release_preflight, "status", fake_gate)
    monkeypatch.setattr(deployment.deployment_control, "update_settings", should_not_update)

    with pytest.raises(HTTPException) as exc_info:
        await deployment.update_deployment(
            UpdateDeploymentSettingsRequest(mode="LIVE"),
            x_tenant_id=str(tenant_id), x_user_id="owner-1", x_user_role="OWNER",
        )

    assert exc_info.value.status_code == 409
    assert exc_info.value.detail["code"] == "PREFLIGHT_FAILED"
    assert exc_info.value.detail["gates"][0]["code"] == "EVALUATION_PASSED"


@pytest.mark.asyncio
async def test_shadow_remains_available_when_preflight_fails(monkeypatch):
    tenant_id = uuid4()
    updated = DeploymentSettings(
        tenant_id=tenant_id,
        mode=DeploymentMode.SHADOW,
    )

    async def fake_update(*_args, **_kwargs): return updated
    async def must_not_check(*_args):
        raise AssertionError("preflight must only block customer-visible LIVE traffic")

    monkeypatch.setattr(deployment.release_preflight, "status", must_not_check)
    monkeypatch.setattr(deployment.deployment_control, "update_settings", fake_update)

    result = await deployment.update_deployment(
        UpdateDeploymentSettingsRequest(mode="SHADOW"),
        x_tenant_id=str(tenant_id), x_user_id="owner-1", x_user_role="OWNER",
    )

    assert result.mode is DeploymentMode.SHADOW


@pytest.mark.asyncio
async def test_live_preflight_receives_the_proposed_channel_scope(monkeypatch):
    tenant_id = uuid4()
    captured = {}
    updated = DeploymentSettings(
        tenant_id=tenant_id,
        mode=DeploymentMode.SHADOW,
        channel_modes={"web-main": DeploymentMode.LIVE},
    )

    async def fake_gate(_tenant_id, _bot_id, proposed):
        captured["proposed"] = proposed
        return {"ready": True, "gates": []}
    async def fake_update(*_args, **_kwargs): return updated

    monkeypatch.setattr(deployment.release_preflight, "status", fake_gate)
    monkeypatch.setattr(deployment.deployment_control, "update_settings", fake_update)

    await deployment.update_deployment(
        UpdateDeploymentSettingsRequest(
            mode="SHADOW", channel_modes={"web-main": "LIVE"},
        ),
        x_tenant_id=str(tenant_id), x_user_id="owner-1", x_user_role="OWNER",
    )

    proposed = captured["proposed"]
    assert proposed.mode is DeploymentMode.SHADOW
    assert proposed.channel_modes == {"web-main": DeploymentMode.LIVE}
