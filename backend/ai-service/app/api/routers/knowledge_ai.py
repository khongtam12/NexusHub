"""HTTP entry points for knowledge analytics, Copilot, and retrieval debug."""

from datetime import datetime, timezone
from uuid import UUID
import asyncio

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
from app.application.knowledge import copilot, copilot_context, copilot_router
from app.application.tools import ToolContext, copilot_tool_registry
from app.application.knowledge.seed import content_document_id
from app.application.pipeline import retrieval
from app.infrastructure.http import knowledge_gateway
from app.domain.pipeline.contracts import RetrievalInput
from app.domain.channels import KnowledgeAudience
from app.domain.knowledge.access import KnowledgeScope
from app.domain.observability.usage_models import UsageSurface
from app.infrastructure.llm.errors import LLMProviderUnavailable
from app.infrastructure.observability.usage_context import usage_scope

router = APIRouter(prefix="/api/v1/knowledge/ai", tags=["knowledge-ai"])


def _now() -> datetime:
    return datetime.now(timezone.utc)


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
    request: CopilotSuggestRequest,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
) -> CopilotSuggestResponse:
    tenant = require_tenant_id(x_tenant_id)
    from app.application import quota_guard

    quota_decision = await quota_guard.check_quota(str(tenant), UsageSurface.COPILOT)
    if quota_decision.status is quota_guard.QuotaStatus.AI_QUOTA_EXCEEDED:
        raise HTTPException(
            status_code=429,
            detail="AI_QUOTA_EXCEEDED: AI credits quota has been exceeded for the current billing period.",
        )
    if quota_decision.status is quota_guard.QuotaStatus.AI_QUOTA_UNAVAILABLE:
        raise HTTPException(
            status_code=503,
            detail="AI_QUOTA_UNAVAILABLE: Unable to verify AI credits quota right now.",
        )
    with usage_scope(
        tenant_id=tenant,
        surface=UsageSurface.COPILOT,
        billing_period_id=quota_decision.billing_period_id,
    ):
        return await _copilot_suggest_inner(request, tenant, x_user_id)


async def _copilot_suggest_inner(
    request: CopilotSuggestRequest,
    tenant: UUID,
    x_user_id: str | None,
) -> CopilotSuggestResponse:
    if request.inbox or request.conversation_id is not None:
        try:
            route = await copilot_router.choose(request.query)
        except (asyncio.TimeoutError, LLMProviderUnavailable):
            return CopilotSuggestResponse(
                confident=False,
                suggestion="Hệ thống AI đang tạm thời quá tải hoặc phản hồi chậm, vui lòng thử lại sau giây lát.",
            )
        except Exception:
            return CopilotSuggestResponse(confident=False, suggestion="Copilot chưa xác định được yêu cầu. Vui lòng thử lại.")
        intent = route.intent
        intent_name = intent.value if isinstance(intent, copilot_router.Intent) else str(intent)
        if intent_name in copilot_router.CONVERSATION_INTENTS or intent_name in copilot_router.CONVERSATION_ACTIONS:
            if not x_user_id or not x_user_id.strip():
                raise HTTPException(status_code=403, detail="Conversation unavailable")
            if request.conversation_id is None:
                return CopilotSuggestResponse(
                    confident=False, suggestion="Hãy mở hội thoại bạn muốn Copilot hỗ trợ rồi hỏi lại."
                )
            try:
                result = await copilot_context.run(intent_name, tenant, x_user_id, request.conversation_id)
            except copilot_context.ConversationDenied:
                raise HTTPException(status_code=403, detail="Conversation unavailable") from None
            except copilot_context.ContextUnavailable:
                raise HTTPException(status_code=503, detail="Conversation context unavailable") from None
            except (asyncio.TimeoutError, LLMProviderUnavailable):
                raise HTTPException(status_code=503, detail="Copilot temporarily unavailable") from None
            return CopilotSuggestResponse.model_validate(result)
        if copilot_tool_registry.has(intent_name):
            # Execute READ/ACTION tools centrally inside Backend using gateway-verified identity headers.
            tool_result = await copilot_tool_registry.execute(
                intent_name,
                ToolContext(
                    tenant_id=tenant,
                    user_id=x_user_id,
                    conversation_id=request.conversation_id,
                    value=route.value,
                ),
            )
            return CopilotSuggestResponse(
                tool=tool_result.tool,
                confident=tool_result.confident,
                suggestion=tool_result.suggestion,
                tool_data=tool_result.data,
            )
        if intent_name == copilot_router.Intent.UNSUPPORTED.value:
            return CopilotSuggestResponse(
                confident=False,
                suggestion="Hãy nói rõ bạn muốn Copilot tóm tắt, tìm thông tin còn thiếu, soạn bản nháp, tra cứu, "
                           "đổi mức ưu tiên hoặc trạng thái phiếu, ghi tóm tắt vào ghi chú nội bộ hay tạo phiếu "
                           "cho hội thoại đang mở. Copilot không tự gửi tin cho khách và mọi thay đổi đều cần bạn xác nhận.",
            )
    result = await copilot.suggest(request.query, tenant)
    return CopilotSuggestResponse.model_validate(result.model_dump())


@router.post("/debug/retrieval", response_model=RetrievalDebugResponse)
async def retrieval_debug_endpoint(
    request: RetrievalDebugRequest, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id")
) -> RetrievalDebugResponse:
    tenant_id = require_tenant_id(x_tenant_id)
    now = request.now or _now()
    # Simulate the selected surface, even when an employee inspects FIN.
    # Request filters may narrow that surface, never extend it.
    scope = KnowledgeScope.STAFF_COPILOT if request.audience == KnowledgeAudience.COPILOT else KnowledgeScope.CUSTOMER_FIN
    output = await retrieval.run(
        RetrievalInput(
            query=request.query,
            tenant_id=tenant_id,
            visibility_allowed=[value for value in scope.visibility if value.value in request.visibility_allowed],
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
