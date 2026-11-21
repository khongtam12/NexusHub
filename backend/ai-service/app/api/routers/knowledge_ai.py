"""HTTP entry points for knowledge analytics, Copilot, and retrieval debug."""

from datetime import datetime, timezone
from uuid import UUID

from fastapi import APIRouter, Header
from app.api.contracts.knowledge_ai import (
    ContentCitationAnalyticsResponse,
    CopilotSuggestRequest,
    CopilotSuggestResponse,
    RetrievalDebugChunkResponse,
    RetrievalDebugRequest,
    RetrievalDebugResponse,
)
from app.api.dependencies import require_tenant_id
from app.application.knowledge import copilot, copilot_router
from app.application.knowledge.seed import content_document_id
from app.application.pipeline import retrieval
from app.infrastructure.http import knowledge_gateway
from app.infrastructure.persistence import analytics_store
from app.domain.pipeline.contracts import RetrievalInput
from app.domain.channels import KnowledgeAudience
from app.domain.knowledge.access import KnowledgeScope

router = APIRouter(prefix="/api/v1/knowledge/ai", tags=["knowledge-ai"])


def _now() -> datetime:
    return datetime.now(timezone.utc)


@router.get("/analytics/content-citations", response_model=list[ContentCitationAnalyticsResponse])
async def content_citations(
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
) -> list[dict]:
    tenant_id = require_tenant_id(x_tenant_id)
    rows = await analytics_store.aggregate_citations_by_document(tenant_id)
    contents = await knowledge_gateway.list_contents(str(tenant_id))
    by_document_id = {str(content_document_id(content["id"])): content for content in contents}
    for row in rows:
        matched = by_document_id.get(str(row["documentId"]))
        row["contentId"] = matched["id"] if matched else None
        row["title"] = matched["title"] if matched else None
    return rows


@router.post("/copilot/suggest", response_model=CopilotSuggestResponse)
async def copilot_suggest_endpoint(
    request: CopilotSuggestRequest, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id")
) -> CopilotSuggestResponse:
    tenant = require_tenant_id(x_tenant_id)
    if request.conversation_id is not None:
        try:
            intent = await copilot_router.choose(request.query)
        except Exception:
            return CopilotSuggestResponse(confident=False, suggestion="Copilot chưa xác định được yêu cầu. Vui lòng thử lại.")
        if intent == copilot_router.Intent.DETAILS:
            # Only a routing decision; the inbox must read via the authenticated gateway.
            return CopilotSuggestResponse(confident=False, tool=intent.value)
        if intent == copilot_router.Intent.UNSUPPORTED:
            return CopilotSuggestResponse(confident=False, suggestion="Copilot chỉ tra được phiếu của cuộc trò chuyện đang mở hoặc hướng dẫn từ tài liệu.")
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
