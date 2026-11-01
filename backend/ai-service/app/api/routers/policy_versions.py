"""Owner/Admin-facing Policy Version API; gateway authentication supplies headers."""

from uuid import UUID

from fastapi import APIRouter, Header, HTTPException
from app.api.contracts.policy_versions import (
    CreatePolicyVersionRequest,
    PolicyVersionResponse,
    ReplacePolicyRulesRequest,
    PolicySimulationRequest,
    PolicySimulationResponse,
)
from app.api.dependencies import require_tenant_id
from app.bot_version import get_active_bot_version
from app.domain.policy import PolicyVersion
from app.infrastructure.persistence import policy_store
from app.infrastructure.persistence.versioning import DraftRevisionConflictError
from app.domain.pipeline import policy as policy_engine

router = APIRouter(prefix="/api/v1/fin-ai/policy-versions", tags=["fin-ai-policy"])


def _actor(raw_user_id: str | None) -> str:
    if not raw_user_id or not raw_user_id.strip():
        raise HTTPException(status_code=400, detail="Missing X-User-Id header")
    return raw_user_id.strip()


def _require_policy_editor(raw_role: str | None) -> None:
    if (raw_role or "").strip().upper() not in {"OWNER", "ADMIN"}:
        raise HTTPException(status_code=403, detail="Owner or Admin role is required")


async def _bot_id(tenant_id: UUID) -> UUID:
    return (await get_active_bot_version(tenant_id)).id


@router.get("", response_model=list[PolicyVersionResponse])
async def list_policy_versions(
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> list[PolicyVersion]:
    _require_policy_editor(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    versions = await policy_store.list_versions(tenant_id, await _bot_id(tenant_id))
    return versions


@router.post("", status_code=201, response_model=PolicyVersionResponse)
async def create_policy_draft(
    request: CreatePolicyVersionRequest,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> PolicyVersion:
    tenant_id = require_tenant_id(x_tenant_id)
    _require_policy_editor(x_user_role)
    draft = await policy_store.create_draft(
        tenant_id,
        await _bot_id(tenant_id),
        [rule.to_domain() for rule in request.rules],
        _actor(x_user_id),
        request.note,
    )
    return draft


@router.put("/{policy_version_id}", response_model=PolicyVersionResponse)
async def replace_policy_draft(
    policy_version_id: UUID, request: ReplacePolicyRulesRequest,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> PolicyVersion:
    tenant_id = require_tenant_id(x_tenant_id)
    _require_policy_editor(x_user_role)
    try:
        updated = await policy_store.replace_draft(
            tenant_id,
            await _bot_id(tenant_id),
            policy_version_id,
            [rule.to_domain() for rule in request.rules],
            request.note,
            _actor(x_user_id),
        )
    except DraftRevisionConflictError as exc:
        raise HTTPException(status_code=409, detail=str(exc)) from exc
    if updated is None:
        raise HTTPException(status_code=404, detail="Draft policy version not found")
    return updated


@router.post("/{policy_version_id}/publish", response_model=PolicyVersionResponse)
async def publish_policy_version(
    policy_version_id: UUID,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> PolicyVersion:
    tenant_id = require_tenant_id(x_tenant_id)
    _require_policy_editor(x_user_role)
    published = await policy_store.publish(tenant_id, await _bot_id(tenant_id), policy_version_id, _actor(x_user_id))
    if published is None:
        raise HTTPException(status_code=404, detail="Draft policy version not found")
    return published


@router.post("/{policy_version_id}/simulate", response_model=PolicySimulationResponse)
async def simulate_policy_version(
    policy_version_id: UUID,
    request: PolicySimulationRequest,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> PolicySimulationResponse:
    tenant_id = require_tenant_id(x_tenant_id)
    _require_policy_editor(x_user_role)
    version = await policy_store.get_version(
        tenant_id, await _bot_id(tenant_id), policy_version_id
    )
    if version is None:
        raise HTTPException(status_code=404, detail="Policy version not found")
    return PolicySimulationResponse.model_validate(
        policy_engine.simulate(request.stage, request.text, version.rules)
    )


@router.post("/{policy_version_id}/rollback", status_code=201, response_model=PolicyVersionResponse)
async def rollback_to_policy_version(
    policy_version_id: UUID,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> PolicyVersion:
    tenant_id = require_tenant_id(x_tenant_id)
    _require_policy_editor(x_user_role)
    bot_version_id = await _bot_id(tenant_id)
    source = await policy_store.get_version(tenant_id, bot_version_id, policy_version_id)
    if source is None:
        raise HTTPException(status_code=404, detail="Policy version not found")
    draft = await policy_store.create_draft(
        tenant_id, bot_version_id, source.rules, _actor(x_user_id),
        note=f"Rollback draft from v{source.version}", rollback_of=source.id,
    )
    return draft
