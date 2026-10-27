
from uuid import UUID

from fastapi import APIRouter, Header, HTTPException

from app.api.contracts.handoff import HandoffSettingsResponse, UpdateHandoffSettingsRequest
from app.api.dependencies import require_tenant_id
from app.bot_version import get_active_bot_version
from app.infrastructure.persistence import handoff_store

router = APIRouter(prefix="/api/v1/fin-ai/handoff", tags=["fin-ai-handoff"])


def _require_editor(role: str | None) -> None:
    if (role or "").strip().upper() not in {"OWNER", "ADMIN"}:
        raise HTTPException(status_code=403, detail="Owner or Admin role is required")


def _actor(user_id: str | None) -> str:
    if not user_id or not user_id.strip():
        raise HTTPException(status_code=400, detail="Missing X-User-Id header")
    return user_id.strip()


async def _ids(raw_tenant_id: str | None) -> tuple[UUID, UUID]:
    tenant_id = require_tenant_id(raw_tenant_id)
    return tenant_id, (await get_active_bot_version(tenant_id)).id


@router.get("", response_model=HandoffSettingsResponse)
async def read_handoff_settings(
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
):
    _require_editor(x_user_role)
    tenant_id, bot_version_id = await _ids(x_tenant_id)
    return await handoff_store.get(tenant_id, bot_version_id)


@router.put("", response_model=HandoffSettingsResponse)
async def update_handoff_settings(
    request: UpdateHandoffSettingsRequest,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
):
    _require_editor(x_user_role)
    tenant_id, bot_version_id = await _ids(x_tenant_id)
    return await handoff_store.update(
        tenant_id,
        bot_version_id,
        request.max_clarification_attempts,
        request.attach_conversation_summary,
        _actor(x_user_id),
        customer_message_enabled=request.customer_message_enabled,
        customer_message=request.customer_message,
    )
