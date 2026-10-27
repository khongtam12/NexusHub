from uuid import uuid4

import pytest
from fastapi import HTTPException

from app.api.contracts.deployment import UpdateDeploymentSettingsRequest
from app.api.routers import deployment
from app.domain.deployment import DeploymentMode, DeploymentSettings


@pytest.mark.asyncio
async def test_live_promotion_is_blocked_without_passing_golden_suite(monkeypatch):
    tenant_id, bot_id = uuid4(), uuid4()

    async def fake_bot_id(_tenant_id): return bot_id
    async def fake_gate(*_args):
        return {"ready": False, "gates": [{"code": "EVALUATION_PASSED", "passed": False}]}
    async def should_not_update(*_args, **_kwargs):
        raise AssertionError("deployment must not update when the release gate fails")

    monkeypatch.setattr(deployment, "_bot_id", fake_bot_id)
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
    tenant_id, bot_id = uuid4(), uuid4()
    updated = DeploymentSettings(
        tenant_id=tenant_id,
        bot_version_id=bot_id,
        mode=DeploymentMode.SHADOW,
    )

    async def fake_bot_id(_tenant_id): return bot_id
    async def fake_update(*_args, **_kwargs): return updated
    async def must_not_check(*_args):
        raise AssertionError("preflight must only block customer-visible LIVE traffic")

    monkeypatch.setattr(deployment, "_bot_id", fake_bot_id)
    monkeypatch.setattr(deployment.release_preflight, "status", must_not_check)
    monkeypatch.setattr(deployment.deployment_control, "update_settings", fake_update)

    result = await deployment.update_deployment(
        UpdateDeploymentSettingsRequest(mode="SHADOW"),
        x_tenant_id=str(tenant_id), x_user_id="owner-1", x_user_role="OWNER",
    )

    assert result.mode is DeploymentMode.SHADOW


@pytest.mark.asyncio
async def test_live_preflight_receives_the_proposed_channel_scope(monkeypatch):
    tenant_id, bot_id = uuid4(), uuid4()
    captured = {}
    updated = DeploymentSettings(
        tenant_id=tenant_id,
        bot_version_id=bot_id,
        mode=DeploymentMode.SHADOW,
        channel_modes={"web-main": DeploymentMode.LIVE},
    )

    async def fake_bot_id(_tenant_id): return bot_id
    async def fake_gate(_tenant_id, _bot_id, proposed):
        captured["proposed"] = proposed
        return {"ready": True, "gates": []}
    async def fake_update(*_args, **_kwargs): return updated

    monkeypatch.setattr(deployment, "_bot_id", fake_bot_id)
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
