"""System-admin controls for the independent Judge evaluation profile.

Tenant users receive business-facing Test Lab results. Provider calibration,
profile pinning, and enforcement promotion are intentionally exposed only
through this system administration route.
"""

from uuid import UUID

from fastapi import APIRouter, Header, HTTPException, Query

from app.api.contracts.test_lab import (
    ChangeJudgeEnforcementRequest,
    JudgeCalibrationResponse,
    JudgeEnforcementAuditResponse,
    JudgeEnforcementReadinessResponse,
)
from app.application import independent_judge, judge_enforcement
from app.bot_version import get_active_bot_version
from app.infrastructure.persistence import test_lab_store


router = APIRouter(
    prefix="/api/v1/admin/fin-ai/evaluation",
    tags=["admin-fin-ai-evaluation"],
)


def _require_system_admin(role: str | None, *, write: bool = False) -> None:
    normalized = (role or "").strip().upper()
    allowed = {"SUPER_ADMIN"} if write else {"SUPER_ADMIN", "SUPPORT_ADMIN"}
    if normalized not in allowed:
        requirement = "Super Admin" if write else "System Admin"
        raise HTTPException(status_code=403, detail=f"{requirement} role is required")


def _actor(user_id: str | None) -> str:
    if not user_id or not user_id.strip():
        raise HTTPException(status_code=400, detail="Missing trusted actor identity")
    return user_id.strip()


async def _bot_id(tenant_id: UUID) -> UUID:
    return (await get_active_bot_version(tenant_id)).id


@router.get("/judge-calibration", response_model=JudgeCalibrationResponse)
async def get_judge_calibration(
    tenant_id: UUID = Query(alias="tenantId"),
    profile_fingerprint: str | None = Query(default=None, alias="profileFingerprint"),
    x_system_role: str | None = Header(default=None, alias="X-System-Role"),
):
    _require_system_admin(x_system_role)
    current_profile = independent_judge.configured_profile()
    result = await test_lab_store.judge_calibration(
        tenant_id,
        await _bot_id(tenant_id),
        profile_fingerprint or current_profile.route_fingerprint,
    )
    if result.get("profile") is None and profile_fingerprint is None:
        result["profile"] = current_profile.model_dump(mode="json")
    return JudgeCalibrationResponse.model_validate(result)


@router.get("/judge-enforcement", response_model=JudgeEnforcementReadinessResponse)
async def get_judge_enforcement(
    tenant_id: UUID = Query(alias="tenantId"),
    x_system_role: str | None = Header(default=None, alias="X-System-Role"),
):
    _require_system_admin(x_system_role)
    state = await judge_enforcement.readiness(tenant_id, await _bot_id(tenant_id))
    return JudgeEnforcementReadinessResponse.model_validate(state.model_dump())


@router.get(
    "/judge-enforcement/audit",
    response_model=list[JudgeEnforcementAuditResponse],
)
async def list_judge_enforcement_audit(
    tenant_id: UUID = Query(alias="tenantId"),
    limit: int = Query(default=30, ge=1, le=100),
    x_system_role: str | None = Header(default=None, alias="X-System-Role"),
):
    _require_system_admin(x_system_role)
    items = await test_lab_store.list_judge_enforcement_audit(
        tenant_id, await _bot_id(tenant_id), limit=limit,
    )
    return [
        JudgeEnforcementAuditResponse.model_validate(item.model_dump())
        for item in items
    ]


@router.post("/judge-enforcement/promote", response_model=JudgeEnforcementReadinessResponse)
async def promote_judge_enforcement(
    request: ChangeJudgeEnforcementRequest,
    tenant_id: UUID = Query(alias="tenantId"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_system_role: str | None = Header(default=None, alias="X-System-Role"),
):
    _require_system_admin(x_system_role, write=True)
    if request.target_mode is None:
        raise HTTPException(status_code=422, detail="targetMode is required")
    try:
        state = await judge_enforcement.promote(
            tenant_id,
            await _bot_id(tenant_id),
            target_mode=request.target_mode,
            actor=_actor(x_user_id),
            reason=request.reason.strip(),
        )
    except judge_enforcement.JudgePromotionError as exc:
        raise HTTPException(status_code=409, detail=str(exc)) from exc
    return JudgeEnforcementReadinessResponse.model_validate(state.model_dump())



@router.post("/judge-enforcement/rollback", response_model=JudgeEnforcementReadinessResponse)
async def rollback_judge_enforcement(
    request: ChangeJudgeEnforcementRequest,
    tenant_id: UUID = Query(alias="tenantId"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_system_role: str | None = Header(default=None, alias="X-System-Role"),
):
    _require_system_admin(x_system_role, write=True)
    try:
        state = await judge_enforcement.rollback(
            tenant_id,
            await _bot_id(tenant_id),
            actor=_actor(x_user_id),
            reason=request.reason.strip(),
        )
    except judge_enforcement.JudgePromotionError as exc:
        raise HTTPException(status_code=409, detail=str(exc)) from exc
    return JudgeEnforcementReadinessResponse.model_validate(state.model_dump())


@router.post("/knowledge-resync")
async def trigger_knowledge_resync_admin(
    tenant_id: UUID = Query(alias="tenantId"),
    x_system_role: str | None = Header(default=None, alias="X-System-Role"),
):
    _require_system_admin(x_system_role)
    from app.application.knowledge.knowledge_sync import resync_tenant
    result = await resync_tenant(str(tenant_id))
    return {"status": "ok", "result": result}


@router.get("/trace/{trace_id}")
async def get_trace_details(
    trace_id: UUID,
    tenant_id: UUID | None = Query(default=None, alias="tenantId"),
    x_system_role: str | None = Header(default=None, alias="X-System-Role"),
):
    _require_system_admin(x_system_role)
    from app.infrastructure.observability import trace_store
    spans = await trace_store.list_trace_spans(tenant_id, trace_id)
    return [span.model_dump(mode="json") for span in spans]


@router.get("/traces/lookup")
async def lookup_traces(
    conversation_id: str | None = Query(default=None, alias="conversationId"),
    message_id: str | None = Query(default=None, alias="messageId"),
    tenant_id: UUID | None = Query(default=None, alias="tenantId"),
    limit: int = Query(default=20, ge=1, le=50),
    x_system_role: str | None = Header(default=None, alias="X-System-Role"),
):
    _require_system_admin(x_system_role)
    from app.infrastructure.observability import trace_store
    return await trace_store.lookup_turns_and_traces(
        tenant_id=tenant_id,
        conversation_id=conversation_id,
        message_id=message_id,
        limit=limit,
    )

