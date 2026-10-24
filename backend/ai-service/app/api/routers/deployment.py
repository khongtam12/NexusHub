"""Owner/Admin API for tenant and channel runtime controls."""

from uuid import UUID

from fastapi import APIRouter, Header, HTTPException

from app.api.dependencies import require_tenant_id
from app.application import deployment_control
from app.bot_version import get_active_bot_version
from app.config.settings import settings
from app.infrastructure.persistence import deployment_store
from app.api.contracts.deployment import DeploymentSettingsResponse, UpdateDeploymentSettingsRequest

router = APIRouter(prefix="/api/v1/fin-ai/deployment", tags=["fin-ai-deployment"])


def _require_editor(role: str | None) -> None:
    if (role or "").strip().upper() not in {"OWNER", "ADMIN"}:
        raise HTTPException(status_code=403, detail="Owner or Admin role is required")


def _actor(user_id: str | None) -> str:
    if not user_id or not user_id.strip():
        raise HTTPException(status_code=400, detail="Missing X-User-Id header")
    return user_id.strip()


async def _bot_id(tenant_id: UUID) -> UUID:
    return (await get_active_bot_version(tenant_id)).id


@router.get("", response_model=DeploymentSettingsResponse)
async def read_deployment(
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
) -> DeploymentSettingsResponse:
    tenant_id = require_tenant_id(x_tenant_id)
    current = await deployment_control.get_settings(tenant_id, await _bot_id(tenant_id))
    return DeploymentSettingsResponse(**current.model_dump(), global_enabled=settings.fin_ai_global_enabled)


@router.put("", response_model=DeploymentSettingsResponse)
async def update_deployment(
    request: UpdateDeploymentSettingsRequest,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> DeploymentSettingsResponse:
    tenant_id = require_tenant_id(x_tenant_id)
    _require_editor(x_user_role)
    current = await deployment_store.update(
        tenant_id,
        await _bot_id(tenant_id),
        request.mode,
        request.channel_modes,
        _actor(x_user_id),
        request.reason,
    )
    return DeploymentSettingsResponse(**current.model_dump(), global_enabled=settings.fin_ai_global_enabled)
