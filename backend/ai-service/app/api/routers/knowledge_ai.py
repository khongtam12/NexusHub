"""HTTP entry points for knowledge analytics, Copilot, and retrieval debug."""

from datetime import datetime, timezone
from uuid import UUID

from fastapi import APIRouter, Header, HTTPException, Query, Response
from app.api.contracts.knowledge_ai import (
    ContentCitationAnalyticsResponse,
    CopilotSuggestRequest,
    CopilotSuggestResponse,
    GapDetectionRunResponse,
    KnowledgeAnalyticsOverviewResponse,
    RetrievalDebugChunkResponse,
    RetrievalDebugRequest,
    RetrievalDebugResponse,
    UncitedContentResponse,
)
from app.api.dependencies import require_tenant_id
from app.application.analytics import gap_detection_jobs, knowledge_analytics
from app.application.knowledge import copilot
from app.application.knowledge.seed import content_document_id
from app.application.pipeline import retrieval
from app.infrastructure.http import knowledge_gateway
from app.domain.pipeline.contracts import RetrievalInput

router = APIRouter(prefix="/api/v1/knowledge/ai", tags=["knowledge-ai"])


def _now() -> datetime:
    return datetime.now(timezone.utc)


# days bỏ trống = toàn bộ thời gian.
_DAYS = Query(default=None, ge=1, le=365)


@router.get("/analytics/content-citations", response_model=list[ContentCitationAnalyticsResponse])
async def content_citations(
    days: int | None = _DAYS,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
) -> list[dict]:
    return await knowledge_analytics.content_citations(require_tenant_id(x_tenant_id), days)


@router.get("/analytics/uncited-contents", response_model=list[UncitedContentResponse])
async def uncited_contents(
    days: int | None = _DAYS,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
) -> list[dict]:
    return await knowledge_analytics.uncited_contents(require_tenant_id(x_tenant_id), days)


@router.get("/analytics/overview", response_model=KnowledgeAnalyticsOverviewResponse)
async def analytics_overview(
    days: int | None = _DAYS,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
) -> dict:
    return await knowledge_analytics.overview(require_tenant_id(x_tenant_id), days)


def _run_response(run) -> GapDetectionRunResponse:
    return GapDetectionRunResponse.model_validate(run.model_dump())


@router.post("/gap-detection/run", response_model=GapDetectionRunResponse, status_code=202)
async def start_gap_detection(
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
) -> GapDetectionRunResponse:
    tenant_id = require_tenant_id(x_tenant_id)
    try:
        run = await gap_detection_jobs.start_manual_run(tenant_id, x_user_id)
    except gap_detection_jobs.GapDetectionAlreadyRunning:
        raise HTTPException(status_code=409, detail="Gap detection is already running") from None
    return _run_response(run)


@router.get("/gap-detection/last-run", response_model=GapDetectionRunResponse)
async def last_gap_detection_run(
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
):
    run = await gap_detection_jobs.latest_run(require_tenant_id(x_tenant_id))
    if run is None:
        return Response(status_code=204)
    return _run_response(run)


@router.post("/copilot/suggest", response_model=CopilotSuggestResponse)
async def copilot_suggest_endpoint(
    request: CopilotSuggestRequest, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id")
) -> CopilotSuggestResponse:
    result = await copilot.suggest(request.query, require_tenant_id(x_tenant_id))
    return CopilotSuggestResponse.model_validate(result.model_dump())


@router.post("/debug/retrieval", response_model=RetrievalDebugResponse)
async def retrieval_debug_endpoint(
    request: RetrievalDebugRequest, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id")
) -> RetrievalDebugResponse:
    tenant_id = require_tenant_id(x_tenant_id)
    now = request.now or _now()
    output = await retrieval.run(
        RetrievalInput(
            query=request.query,
            tenant_id=tenant_id,
            visibility_allowed=request.visibility_allowed,
            owner_id=request.owner_id,
            now_ts=now.isoformat(),
            max_reformulate=0,
            audience=request.audience,
        )
    )
    contents = await knowledge_gateway.list_contents(str(tenant_id))
    by_document_id = {str(content_document_id(content["id"])): content for content in contents}
    chunks: list[RetrievalDebugChunkResponse] = []
    for chunk in output.chunks[: request.limit]:
        matched = by_document_id.get(str(chunk.document_id))
        chunks.append(RetrievalDebugChunkResponse(
            chunk_id=chunk.chunk_id,
            document_id=chunk.document_id,
            content_id=matched["id"] if matched else None,
            title=matched["title"] if matched else None,
            rerank_score=chunk.rerank_score,
            authority_level=chunk.authority_level,
            effective_from=chunk.effective_from,
            effective_to=chunk.effective_to,
            content_preview=chunk.content[:300],
        ))
    return RetrievalDebugResponse(
        query=request.query,
        tenant_id=tenant_id,
        now=now,
        count=len(chunks),
        chunks=chunks,
    )
