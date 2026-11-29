from datetime import datetime
from uuid import UUID

from fastapi import APIRouter, Header, HTTPException, Query

from app.api.contracts.quality import QualityOverviewResponse, QualityResponseDetail, QualityResponsePage, QualityReviewRequest, QualityReviewResponse
from app.api.contracts.test_lab import GoldenCaseResponse
from app.api.dependencies import require_tenant_id
from app.application.observability import quality

router = APIRouter(prefix="/api/v1/fin-ai/quality", tags=["fin-ai-quality"])


def _require_reviewer(role: str | None) -> None:
    if (role or "").strip().upper() not in {"OWNER", "ADMIN", "AGENT", "CUSTOM"}:
        raise HTTPException(status_code=403, detail="Workspace member role is required")


def _actor(user_id: str | None) -> str:
    if not user_id or not user_id.strip():
        raise HTTPException(status_code=400, detail="Missing X-User-Id header")
    return user_id.strip()


@router.get("/overview", response_model=QualityOverviewResponse)
async def get_overview(
    window_days: int = Query(default=7, ge=1, le=30, alias="windowDays"),
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
):
    _require_reviewer(x_user_role)
    return await quality.overview(require_tenant_id(x_tenant_id), window_days)


@router.get("/responses", response_model=QualityResponsePage)
async def get_responses(
    limit: int = Query(default=20, ge=1, le=100),
    cursor: str | None = None,
    status: str | None = None,
    conversation_id: str | None = Query(default=None, alias="conversationId"),
    deployment_mode: str | None = Query(default=None, alias="deploymentMode"),
    channel_type: str | None = Query(default=None, alias="channelType"),
    date_from: datetime | None = Query(default=None, alias="dateFrom"),
    date_to: datetime | None = Query(default=None, alias="dateTo"),
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
):
    _require_reviewer(x_user_role)
    try:
        return await quality.list_responses(
            require_tenant_id(x_tenant_id), limit=limit, cursor=cursor,
            status=status, conversation_id=conversation_id,
            deployment_mode=deployment_mode, channel_type=channel_type,
            started_from=date_from, started_to=date_to,
        )
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc


@router.get("/responses/{trace_id}", response_model=QualityResponseDetail)
async def get_response_detail(
    trace_id: UUID,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
):
    _require_reviewer(x_user_role)
    result = await quality.detail(require_tenant_id(x_tenant_id), trace_id)
    if result is None:
        raise HTTPException(status_code=404, detail="Trace not found")
    return result


@router.put("/responses/{trace_id}/review", response_model=QualityReviewResponse)
async def review_response(
    trace_id: UUID,
    request: QualityReviewRequest,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
):
    _require_reviewer(x_user_role)
    result = await quality.review_response(
        require_tenant_id(x_tenant_id), trace_id, request.verdict, request.note, _actor(x_user_id)
    )
    if result is None:
        raise HTTPException(status_code=404, detail="Trace not found")
    return result


@router.post("/responses/{trace_id}/golden-case", status_code=201, response_model=GoldenCaseResponse)
async def create_golden_case(
    trace_id: UUID,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
):
    _require_reviewer(x_user_role)
    try:
        result = await quality.create_golden_draft(
            require_tenant_id(x_tenant_id), trace_id, _actor(x_user_id)
        )
    except ValueError as exc:
        raise HTTPException(status_code=409, detail=str(exc)) from exc
    if result is None:
        raise HTTPException(status_code=404, detail="Trace not found")
    return result
