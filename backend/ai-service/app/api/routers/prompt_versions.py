"""Owner/Admin APIs for versioned AI response guidance."""

from uuid import UUID

from fastapi import APIRouter, Header, HTTPException
from fastapi.responses import JSONResponse

from app.api.dependencies import require_tenant_id
from app.bot_version import get_active_bot_version
from app.infrastructure.persistence import prompt_store
from app.schemas.prompt_versions import CreatePromptVersionRequest, ReplacePromptGuidanceRequest

router = APIRouter(prefix="/api/v1/fin-ai/prompt-versions", tags=["fin-ai-prompt"])


def _actor(raw: str | None) -> str:
    if not raw or not raw.strip():
        raise HTTPException(status_code=400, detail="Missing X-User-Id header")
    return raw.strip()


def _require_editor(raw: str | None) -> None:
    if (raw or "").strip().upper() not in {"OWNER", "ADMIN"}:
        raise HTTPException(status_code=403, detail="Owner or Admin role is required")


async def _bot_id(tenant_id: UUID) -> UUID:
    return (await get_active_bot_version(tenant_id)).id


def _response(value: object, status_code: int = 200) -> JSONResponse:
    return JSONResponse(value.model_dump(mode="json") if hasattr(value, "model_dump") else value, status_code=status_code)


@router.get("")
async def list_prompt_versions(x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id")) -> JSONResponse:
    tenant_id = require_tenant_id(x_tenant_id)
    versions = await prompt_store.list_versions(tenant_id, await _bot_id(tenant_id))
    return _response([item.model_dump(mode="json") for item in versions])


@router.post("", status_code=201)
async def create_prompt_draft(request: CreatePromptVersionRequest, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_id: str | None = Header(default=None, alias="X-User-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")) -> JSONResponse:
    tenant_id = require_tenant_id(x_tenant_id)
    _require_editor(x_user_role)
    draft = await prompt_store.create_draft(tenant_id, await _bot_id(tenant_id), request.persona, request.instructions, _actor(x_user_id), request.note)
    return _response(draft, 201)


@router.put("/{prompt_version_id}")
async def replace_prompt_draft(prompt_version_id: UUID, request: ReplacePromptGuidanceRequest, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_id: str | None = Header(default=None, alias="X-User-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")) -> JSONResponse:
    tenant_id = require_tenant_id(x_tenant_id)
    _require_editor(x_user_role)
    updated = await prompt_store.replace_draft(tenant_id, await _bot_id(tenant_id), prompt_version_id, request.persona, request.instructions, request.note, _actor(x_user_id))
    if updated is None:
        raise HTTPException(status_code=404, detail="Draft prompt version not found")
    return _response(updated)


@router.post("/{prompt_version_id}/publish")
async def publish_prompt_version(prompt_version_id: UUID, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_id: str | None = Header(default=None, alias="X-User-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")) -> JSONResponse:
    tenant_id = require_tenant_id(x_tenant_id)
    _require_editor(x_user_role)
    published = await prompt_store.publish(tenant_id, await _bot_id(tenant_id), prompt_version_id, _actor(x_user_id))
    if published is None:
        raise HTTPException(status_code=404, detail="Draft prompt version not found")
    return _response(published)


@router.post("/{prompt_version_id}/rollback", status_code=201)
async def rollback_to_prompt_version(prompt_version_id: UUID, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_id: str | None = Header(default=None, alias="X-User-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")) -> JSONResponse:
    tenant_id = require_tenant_id(x_tenant_id)
    _require_editor(x_user_role)
    bot_version_id = await _bot_id(tenant_id)
    source = await prompt_store.get_version(tenant_id, bot_version_id, prompt_version_id)
    if source is None:
        raise HTTPException(status_code=404, detail="Prompt version not found")
    draft = await prompt_store.create_draft(tenant_id, bot_version_id, source.persona, source.instructions, _actor(x_user_id), f"Rollback draft from v{source.version}", source.id)
    return _response(draft, 201)
