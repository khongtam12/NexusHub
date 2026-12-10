"""Owner/Admin API for tenant and channel runtime controls."""

from fastapi import APIRouter, Header, HTTPException

from app.api.dependencies import require_tenant_id
from app.application import deployment_control
from app.application import release_preflight
from app.config.settings import settings
from app.domain.deployment import DeploymentMode, DeploymentSettings
from app.application.ports.channel_directory import ChannelDirectoryUnavailableError, get_channel_directory
from app.api.contracts.deployment import DeploymentSettingsResponse, UpdateDeploymentSettingsRequest
from app.domain.channels import ChannelIdentity, ChannelType

router = APIRouter(prefix="/api/v1/fin-ai/deployment", tags=["fin-ai-deployment"])
internal_router = APIRouter(prefix="/internal/fin", include_in_schema=False)


@internal_router.get("/initial-routing")
async def read_initial_routing(
    channel_type: ChannelType,
    channel_id: str | None = None,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
) -> dict[str, bool]:
    """Private routing hint for Conversation Service; not routed through the gateway."""
    tenant_id = require_tenant_id(x_tenant_id)
    mode = await deployment_control.resolve_mode(tenant_id, None, channel_type, channel_id)
    return {"finLive": mode is DeploymentMode.LIVE}


def _require_editor(role: str | None) -> None:
    if (role or "").strip().upper() not in {"OWNER", "ADMIN", "AGENT", "CUSTOM"}:
        raise HTTPException(status_code=403, detail="Workspace member role is required")


def _actor(user_id: str | None) -> str:
    if not user_id or not user_id.strip():
        raise HTTPException(status_code=400, detail="Missing X-User-Id header")
    return user_id.strip()


@router.get("", response_model=DeploymentSettingsResponse)
async def read_deployment(
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> DeploymentSettingsResponse:
    _require_editor(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    current = await deployment_control.get_settings(tenant_id)
    return DeploymentSettingsResponse(**current.model_dump(), global_enabled=settings.fin_ai_global_enabled)


@router.get("/channels", response_model=list[ChannelIdentity])
async def read_deployment_channels(
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> list[ChannelIdentity]:
    _require_editor(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    try:
        return await get_channel_directory().list_channels(tenant_id)
    except ChannelDirectoryUnavailableError as exc:
        raise HTTPException(status_code=503, detail={"code": "CHANNEL_DIRECTORY_UNAVAILABLE"}) from exc


@router.put("", response_model=DeploymentSettingsResponse)
async def update_deployment(
    request: UpdateDeploymentSettingsRequest,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> DeploymentSettingsResponse:
    tenant_id = require_tenant_id(x_tenant_id)
    _require_editor(x_user_role)
    requests_live = (
        request.mode.value != "OFF"
        and (
            request.mode.value == "LIVE"
            or any(mode.value == "LIVE" for mode in request.channel_type_modes.values())
            or any(mode.value == "LIVE" for mode in request.channel_modes.values())
        )
    )
    if requests_live:
        proposed_deployment = DeploymentSettings(
            tenant_id=tenant_id,
            mode=request.mode,
            channel_type_modes=request.channel_type_modes,
            channel_modes=request.channel_modes,
        )
        preflight = await release_preflight.status(
            tenant_id, None, proposed_deployment
        )
        if not preflight["ready"]:
            raise HTTPException(
                status_code=409,
                detail={"code": "PREFLIGHT_FAILED", **preflight},
            )
    try:
        current = await deployment_control.update_settings(
            tenant_id,
            None,
            request.mode,
            request.channel_type_modes,
            request.channel_modes,
            _actor(x_user_id),
            request.reason,
        )
    except deployment_control.UnknownChannelIdsError as exc:
        raise HTTPException(
            status_code=422,
            detail={"code": "UNKNOWN_CHANNEL_IDS", "channel_ids": sorted(exc.channel_ids)},
        ) from exc
    except ChannelDirectoryUnavailableError as exc:
        raise HTTPException(
            status_code=503,
            detail={"code": "CHANNEL_DIRECTORY_UNAVAILABLE"},
        ) from exc
    return DeploymentSettingsResponse(**current.model_dump(), global_enabled=settings.fin_ai_global_enabled)
