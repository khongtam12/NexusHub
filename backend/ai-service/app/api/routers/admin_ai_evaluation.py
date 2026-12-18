

import re
from datetime import datetime
from typing import Any
from uuid import UUID

from fastapi import APIRouter, Header, HTTPException, Query
from pydantic import BaseModel, ConfigDict

from app.api.contracts.test_lab import (
    ChangeJudgeEnforcementRequest,
    JudgeCalibrationResponse,
    JudgeEnforcementAuditResponse,
    JudgeEnforcementReadinessResponse,
)
from app.application import independent_judge, judge_enforcement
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
        None,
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
    state = await judge_enforcement.readiness(tenant_id, None)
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
        tenant_id, None, limit=limit,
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
            None,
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
            None,
            actor=_actor(x_user_id),
            reason=request.reason.strip(),
        )
    except judge_enforcement.JudgePromotionError as exc:
        raise HTTPException(status_code=409, detail=str(exc)) from exc
    return JudgeEnforcementReadinessResponse.model_validate(state.model_dump())


_STANDARD_ERROR_CODE_RE = re.compile(r"^[A-Z][A-Z0-9_]{1,63}$")


class AdminTraceSpanSummary(BaseModel):

    model_config = ConfigDict(extra="ignore")

    id: str
    trace_id: str | None = None
    turn_id: str
    task_id: str | None = None
    tenant_id: str
    bot_version_id: str
    span_type: str
    provider_used: str | None = None
    model_used: str | None = None
    input_tokens: int | None = None
    output_tokens: int | None = None
    cost_estimate: float | None = None
    prompt_hash: str | None = None
    latency_ms: int
    started_at: datetime | str
    error_code: str | None = None


class AdminTraceLookupItem(BaseModel):

    model_config = ConfigDict(extra="ignore")

    turn_id: str | None = None
    trace_id: str | None = None
    tenant_id: str | None = None
    conversation_id: str | None = None
    inbound_message_id: str | None = None
    outbound_message_id: str | None = None
    status: str = "UNKNOWN"
    coverage_status: str | None = None
    started_at: str | None = None
    duration_ms: int | None = None


def _extract_standard_error_code(output_summary: Any) -> str | None:
    """Extract only a normalized machine error code; never expose raw exception text or provider payloads."""
    if not isinstance(output_summary, dict):
        return None
    for key in ("error_code", "errorCode", "code"):
        raw = output_summary.get(key)
        if isinstance(raw, str):
            normalized = raw.strip().upper()
            if _STANDARD_ERROR_CODE_RE.fullmatch(normalized):
                return normalized
    return None


@router.post("/knowledge-resync")
async def trigger_knowledge_resync_admin(
    tenant_id: UUID = Query(alias="tenantId"),
    x_system_role: str | None = Header(default=None, alias="X-System-Role"),
):
    _require_system_admin(x_system_role, write=True)
    from app.application.knowledge.knowledge_sync import resync_tenant
    result = await resync_tenant(str(tenant_id))
    return {"status": "ok", "result": result}


def _try_parse_uuid(value: str | None) -> UUID | None:
    if not value:
        return None
    try:
        return UUID(value)
    except ValueError:
        return None


@router.get("/trace/{trace_id}", response_model=list[AdminTraceSpanSummary])
async def get_trace_details(
    trace_id: UUID,
    tenant_id: str | None = Query(default=None, alias="tenantId"),
    x_system_role: str | None = Header(default=None, alias="X-System-Role"),
):
    _require_system_admin(x_system_role)
    from app.infrastructure.observability import trace_store
    spans = await trace_store.list_trace_spans(_try_parse_uuid(tenant_id), trace_id)
    return [
        AdminTraceSpanSummary(
            id=str(span.id),
            trace_id=str(span.trace_id) if span.trace_id is not None else None,
            turn_id=str(span.turn_id),
            task_id=str(span.task_id) if span.task_id is not None else None,
            tenant_id=str(span.tenant_id),
            bot_version_id=str(span.bot_version_id),
            span_type=span.span_type.value if hasattr(span.span_type, "value") else str(span.span_type),
            provider_used=span.provider_used,
            model_used=span.model_used,
            input_tokens=span.input_tokens,
            output_tokens=span.output_tokens,
            cost_estimate=span.cost_estimate,
            prompt_hash=span.prompt_hash,
            latency_ms=span.latency_ms,
            started_at=span.started_at,
            error_code=_extract_standard_error_code(span.output_summary),
        )
        for span in spans
    ]


@router.get("/traces/lookup", response_model=list[AdminTraceLookupItem])
async def lookup_traces(
    conversation_id: str | None = Query(default=None, alias="conversationId"),
    message_id: str | None = Query(default=None, alias="messageId"),
    tenant_id: UUID | None = Query(default=None, alias="tenantId"),
    limit: int = Query(default=20, ge=1, le=50),
    x_system_role: str | None = Header(default=None, alias="X-System-Role"),
):
    _require_system_admin(x_system_role)
    from app.infrastructure.observability import trace_store
    items = await trace_store.lookup_turns_and_traces(
        tenant_id=tenant_id,
        conversation_id=conversation_id,
        message_id=message_id,
        limit=limit,
    )
    return [
        AdminTraceLookupItem(
            turn_id=item.get("turn_id"),
            trace_id=item.get("trace_id"),
            tenant_id=item.get("tenant_id"),
            conversation_id=item.get("conversation_id"),
            inbound_message_id=item.get("inbound_message_id"),
            outbound_message_id=item.get("outbound_message_id"),
            status=item.get("status") or "UNKNOWN",
            coverage_status=item.get("coverage_status"),
            started_at=item.get("started_at"),
            duration_ms=item.get("duration_ms"),
        )
        for item in items
    ]


@router.get("/usage/reconciliation")
async def get_usage_reconciliation(
    tenant_id: UUID | None = Query(default=None, alias="tenantId"),
    billing_period_id: str | None = Query(default=None, alias="billingPeriodId"),
    stale_started_seconds: int = Query(default=120, ge=10, le=86400, alias="staleStartedSeconds"),
    x_system_role: str | None = Header(default=None, alias="X-System-Role"),
):
    _require_system_admin(x_system_role)
    from app.infrastructure.observability import usage_store

    return await usage_store.get_reconciliation_report(
        tenant_id=str(tenant_id) if tenant_id is not None else None,
        billing_period_id=billing_period_id,
        stale_started_seconds=stale_started_seconds,
    )


