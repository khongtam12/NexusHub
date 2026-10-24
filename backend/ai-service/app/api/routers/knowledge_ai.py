"""HTTP entry points for knowledge analytics, Copilot, and retrieval debug."""

from datetime import datetime, timezone
from uuid import UUID

from fastapi import APIRouter, Header
from fastapi.responses import JSONResponse
from pydantic import BaseModel, Field

from app.api.dependencies import require_tenant_id
from app.application.knowledge import copilot
from app.application.knowledge.seed import content_document_id
from app.domain.channels import KnowledgeAudience
from app.domain.pipeline import retrieval
from app.infrastructure.http import knowledge_gateway
from app.infrastructure.persistence import analytics_store
from app.schemas.pipeline import RetrievalInput

router = APIRouter(prefix="/api/v1/knowledge/ai", tags=["knowledge-ai"])


def _now() -> datetime:
    return datetime.now(timezone.utc)


@router.get("/analytics/content-citations")
async def content_citations(x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id")) -> JSONResponse:
    tenant_id = require_tenant_id(x_tenant_id)
    rows = await analytics_store.aggregate_citations_by_document(tenant_id)
    contents = await knowledge_gateway.list_contents(str(tenant_id))
    by_document_id = {str(content_document_id(content["id"])): content for content in contents}
    for row in rows:
        matched = by_document_id.get(str(row["documentId"]))
        row["contentId"] = matched["id"] if matched else None
        row["title"] = matched["title"] if matched else None
    return JSONResponse(rows)


class CopilotSuggestRequest(BaseModel):
    query: str


@router.post("/copilot/suggest")
async def copilot_suggest_endpoint(
    request: CopilotSuggestRequest, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id")
) -> JSONResponse:
    result = await copilot.suggest(request.query, require_tenant_id(x_tenant_id))
    return JSONResponse(result.model_dump(mode="json"))


class RetrievalDebugRequest(BaseModel):
    query: str
    visibility_allowed: list[str] = Field(default_factory=lambda: ["PUBLIC", "INTERNAL"])
    audience: KnowledgeAudience = KnowledgeAudience.FIN
    owner_id: str | None = None
    limit: int = 5
    now_ts: str | None = None


@router.post("/debug/retrieval")
async def retrieval_debug_endpoint(
    request: RetrievalDebugRequest, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id")
) -> JSONResponse:
    tenant_id = require_tenant_id(x_tenant_id)
    now_ts = request.now_ts or _now().isoformat()
    output = await retrieval.run(
        RetrievalInput(
            query=request.query,
            tenant_id=tenant_id,
            visibility_allowed=request.visibility_allowed,
            owner_id=UUID(request.owner_id) if request.owner_id else None,
            now_ts=now_ts,
            max_reformulate=0,
            audience=request.audience,
        )
    )
    contents = await knowledge_gateway.list_contents(str(tenant_id))
    by_document_id = {str(content_document_id(content["id"])): content for content in contents}
    chunks: list[dict[str, object]] = []
    for chunk in output.chunks[: request.limit]:
        matched = by_document_id.get(str(chunk.document_id))
        chunks.append({
            "chunkId": str(chunk.chunk_id), "documentId": str(chunk.document_id),
            "contentId": matched["id"] if matched else None,
            "title": matched["title"] if matched else None,
            "rerankScore": chunk.rerank_score, "authorityLevel": chunk.authority_level,
            "effectiveFrom": chunk.effective_from, "effectiveTo": chunk.effective_to,
            "contentPreview": chunk.content[:300],
        })
    return JSONResponse({"query": request.query, "tenantId": str(tenant_id), "nowTs": now_ts, "count": len(chunks), "chunks": chunks})
