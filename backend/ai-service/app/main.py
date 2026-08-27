"""FastAPI app entrypoint. `lifespan` added in build-plan-v0.1.md task 4.1
(Giai đoạn B.1, phase4-orchestrator-plan-v0.1.md) — first real reason this
app needs a startup/shutdown hook: the Redis subscriber (task 4.1) must
start when the app starts and stop cleanly when it stops, and every client
that opens a real connection (Qdrant, OpenSearch, Mongo, the shared httpx
client) needs to close on shutdown instead of leaking.

Client *construction* stays where it already was (module level in each
app/clients/*.py — see qdrant.py/opensearch.py/trace.py's `close()`
docstrings) rather than moving into this function: those clients don't open
a connection until first use, so eager construction was never the actual
problem — only closing was missing.

Logging config (added 2026-08-18, found reviewing the Phase 4 E2E run):
without `basicConfig`, `logging.getLogger(__name__)` loggers across
`app/orchestrator.py`/`redis_subscriber.py` have no handler — every
`logger.info(...)` (escalation reasons, a real business signal) is silently
dropped, and even `logger.error`/`.exception` only surface by accident via
Python's handler-of-last-resort. Configured once here, at the actual process
entrypoint — not in individual modules.
"""

import sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import logging


# Must run before any other import in this file. `basicConfig()` is a no-op
# once `logging.root.handlers` is non-empty — found 2026-08-18: one of
# qdrant-client/opensearch-py/pymongo (imported transitively below) adds its
# own root handler as an import-time side effect, at the default WARNING
# level, before this module's own basicConfig() call used to run (it was
# below the `app.clients` imports) — every `logger.info(...)` across the
# codebase was silently dropped as a result, not because logging was never
# configured, but because it was configured *second*, which is a no-op.
logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s %(levelname)s %(name)s: %(message)s",
)

# httpx logs the full request URL at INFO — including query-string params.
# Gemini's API takes its key as `?key=...` (not a header), so turning on
# INFO globally leaked the key in plaintext into every log line until this
# was added (found immediately after enabling the basicConfig above,
# 2026-08-18 — verified live: raw key visible in `docker logs`). Only
# httpx's own request-log line needs silencing; every `app.*` logger stays
# at INFO from the root config above.
logging.getLogger("httpx").setLevel(logging.WARNING)

import asyncio
from contextlib import asynccontextmanager
from datetime import datetime, timezone
from uuid import UUID

from fastapi import FastAPI, Header, HTTPException
from fastapi.responses import JSONResponse
from pydantic import BaseModel

from app.analytics import gap_detection
from app.clients import analytics_store
from app.copilot import suggest as copilot_suggest
from app.clients import http as http_client
from app.clients import knowledge_service
from app.clients import opensearch as osc
from app.clients import qdrant as qc
from app.clients import rabbitmq_subscriber
from app.clients import redis_subscriber
from app.clients import trace
from app.ingestion.knowledge_sync import handle_content_changed, resync_tenant
from app.ingestion.seed import content_document_id
from app.orchestrator import handle_turn
from app.pipeline import retrieval
from app.clients import process_events as pe
from app.schemas.pipeline_io import RetrievalInput

logger = logging.getLogger(__name__)


def _now() -> datetime:
    return datetime.now(timezone.utc)


async def _on_flush(turn: redis_subscriber.CoalescedTurn) -> None:
    await handle_turn(turn.conversation_id, turn.inbound_message_id, turn.turn_raw_text, turn.tenant_id)


async def _cancel_and_await(task: asyncio.Task, *, name: str) -> None:
    task.cancel()
    try:
        await task
    except asyncio.CancelledError:
        pass
    except Exception:
        # Task may have already failed on its own before shutdown (broker
        # unreachable) rather than because of the cancel() above — either
        # way shutdown must still close the other clients, not crash here.
        logger.exception("%s task ended with an error", name)


@asynccontextmanager
async def lifespan(app: FastAPI):
    subscriber_task = asyncio.create_task(redis_subscriber.run(_on_flush))
    app.state.subscriber_task = subscriber_task
    # Epic 2 (knowledge-epic2-ai-sync-plan-v0.1.md §3.5) -- task nền thứ 2,
    # song song task Redis đã có, không thay thế. Cùng cấu trúc
    # cancel+await lúc shutdown.
    knowledge_sync_task = asyncio.create_task(rabbitmq_subscriber.run(handle_content_changed))
    app.state.knowledge_sync_task = knowledge_sync_task
    try:
        yield
    finally:
        await _cancel_and_await(subscriber_task, name="redis subscriber")
        await _cancel_and_await(knowledge_sync_task, name="rabbitmq subscriber")
        await http_client.close()
        await qc.close()
        await osc.close()
        await trace.close()
        await analytics_store.close()
        await pe.close()


app = FastAPI(title="ai-service", version="0.1.0", lifespan=lifespan)


@app.get("/health")
async def health() -> JSONResponse:
    """Reports `degraded` (HTTP 503) if either background subscriber task has
    died — added 2026-08-18 for the Redis subscriber; extended 2026-08-20
    (Epic 2) to cover the RabbitMQ subscriber the same way, same reasoning:
    without this, `/health` says `ok` even while knowledge-service publishes
    are silently not being synced. No auto-restart yet (Giai đoạn C,
    resilience — not done) — this only makes the failure visible."""
    subscriber_task: asyncio.Task | None = getattr(app.state, "subscriber_task", None)
    subscriber_alive = subscriber_task is not None and not subscriber_task.done()
    knowledge_sync_task: asyncio.Task | None = getattr(app.state, "knowledge_sync_task", None)
    knowledge_sync_alive = knowledge_sync_task is not None and not knowledge_sync_task.done()
    body = {
        "status": "ok" if subscriber_alive and knowledge_sync_alive else "degraded",
        "redis_subscriber_alive": subscriber_alive,
        "knowledge_sync_subscriber_alive": knowledge_sync_alive,
    }
    return JSONResponse(body, status_code=200 if subscriber_alive and knowledge_sync_alive else 503)


# Epic 3/4 -- knowledge-epic34-ai-persistence-plan-v0.1.md §3/§4. "Internal"
# = không lộ qua api-gateway (không có route nào trỏ tới đây, đúng cách
# storage-service/ai-service hiện tại không có gateway route riêng cho các
# việc nội bộ) -- gọi trực tiếp host:port ai-service, giống quy ước
# service-to-service đã dùng xuyên suốt hệ thống này (api-contract-v0.1.md §0.2).
@app.post("/internal/jobs/gap-detection")
async def trigger_gap_detection(tenantId: str) -> JSONResponse:
    """Trigger tay (không lập lịch tự động ở P1, quyết định #3 đã chốt)."""
    result = await gap_detection.run(UUID(tenantId))
    return JSONResponse(result)


# B0.5c (knowledge-b0-index-sync-fix-plan-v0.1.md §4) -- trigger tay, 2 việc
# dùng cùng job: (1) nạp lại chunk cũ đang thiếu fin_enabled/copilot_enabled
# sau khi B0.5a đổi payload (xoá sạch collection rồi gọi endpoint này); (2)
# công cụ chữa cháy thủ công cho B0-F (event mất khi RabbitMQ chết giữa lúc
# publish -- không có outbox, ngoài scope B0).
@app.post("/internal/jobs/knowledge-resync")
async def trigger_knowledge_resync(tenantId: str) -> JSONResponse:
    result = await resync_tenant(tenantId)
    return JSONResponse(result)



# Epic 4/5.1 -- knowledge-frontend-plan-v0.1.md §1.1: 2 endpoint LỘ RA cho
# browser (khác 2 cái /internal/** ở trên), nên đi qua api-gateway thật
# (route mới trong api-gateway/application.properties, path
# "/api/v1/knowledge/ai/**" -- rơi vào PATH_MODULE_MAP hiện có
# ("/api/v1/knowledge" -> module "knowledge"), tái dùng permission check đã
# có sẵn cho toàn bộ Knowledge Hub thay vì thêm module quyền mới).
#
# tenantId đọc từ header X-Tenant-Id (Required(...), KHÔNG phải query/body
# param client tự set tên field) -- đúng cùng ranh giới tin cậy mọi service
# khác trong hệ thống đang dùng (api-gateway forward header này qua, xem
# api-contract-v0.1.md §0.2), không phải kiểm chứng thêm gì mới, chỉ tránh
# thêm 1 field trùng lặp, dễ gây nhầm "field này có it's own trust" trong
# khi thực ra dùng chung 1 cơ chế X-Tenant-Id toàn hệ thống.
def _require_tenant_id(x_tenant_id: str | None) -> UUID:
    if not x_tenant_id:
        raise HTTPException(status_code=400, detail="Missing X-Tenant-Id header")
    try:
        return UUID(x_tenant_id)
    except ValueError:
        raise HTTPException(status_code=400, detail="Invalid X-Tenant-Id header") from None


@app.get("/api/v1/knowledge/ai/analytics/content-citations")
async def content_citations(x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id")) -> JSONResponse:
    tenant_id = _require_tenant_id(x_tenant_id)
    rows = await analytics_store.aggregate_citations_by_document(tenant_id)

    # documentId là hash 1 chiều (content_document_id, xem seed.py) -- không
    # có cách nào suy ngược ra content_id/title thật. Liệt kê toàn bộ content
    # của tenant (không phân trang, xem knowledge_service.list_contents) rồi
    # băm lại từng cái để dựng map ngược, đúng đề xuất đã ghi ở
    # knowledge-frontend-plan-v0.1.md §3.4 ("BE trả kèm title luôn để đỡ
    # phải join phía FE"). Không tìm thấy -> giữ nguyên documentId thô, FE tự
    # hiện fallback (nội dung đã bị xoá, hoặc tài liệu demo cũ không phải
    # knowledge-content thật).
    contents = await knowledge_service.list_contents(str(tenant_id))
    by_document_id = {str(content_document_id(c["id"])): c for c in contents}
    for row in rows:
        matched = by_document_id.get(str(row["documentId"]))
        row["contentId"] = matched["id"] if matched else None
        row["title"] = matched["title"] if matched else None

    return JSONResponse(rows)


# Epic 5.1 -- app/copilot/suggest.py (đọc docstring ở đó trước khi sửa) --
# lối vào HTTP đồng bộ thứ 2 cho pipeline, riêng biệt hoàn toàn với
# orchestrator.py (không đụng luồng khách hàng qua Redis event).
class CopilotSuggestRequest(BaseModel):
    query: str


@app.post("/api/v1/knowledge/ai/copilot/suggest")
async def copilot_suggest_endpoint(
    request: CopilotSuggestRequest, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id")
) -> JSONResponse:
    tenant_id = _require_tenant_id(x_tenant_id)
    result = await copilot_suggest.suggest(request.query, tenant_id)
    return JSONResponse(result.model_dump(mode="json"))


class RetrievalDebugRequest(BaseModel):
    query: str
    visibility_allowed: list[str] = ["PUBLIC", "INTERNAL"]
    channel: str | None = None
    owner_id: str | None = None
    limit: int = 5
    now_ts: str | None = None


@app.post("/api/v1/knowledge/ai/debug/retrieval")
async def retrieval_debug_endpoint(
    request: RetrievalDebugRequest, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id")
) -> JSONResponse:
    """Debug retrieval trực tiếp để xem query đang kéo ra chunk nào.

    Endpoint này không đi qua generation / verification, nên rất hợp để
    xác nhận nhanh retrieval có lấy đúng tài liệu upload hay không.
    """
    tenant_id = _require_tenant_id(x_tenant_id)
    now_ts = request.now_ts or _now().isoformat()

    retrieval_output = await retrieval.run(
        RetrievalInput(
            query=request.query,
            tenant_id=tenant_id,
            visibility_allowed=request.visibility_allowed,
            owner_id=UUID(request.owner_id) if request.owner_id else None,
            now_ts=now_ts,
            max_reformulate=0,
            channel=request.channel,
        )
    )

    contents = await knowledge_service.list_contents(str(tenant_id))
    by_document_id = {str(content_document_id(c["id"])): c for c in contents}

    chunks: list[dict[str, object]] = []
    for chunk in retrieval_output.chunks[: request.limit]:
        matched = by_document_id.get(str(chunk.document_id))
        chunks.append(
            {
                "chunkId": str(chunk.chunk_id),
                "documentId": str(chunk.document_id),
                "contentId": matched["id"] if matched else None,
                "title": matched["title"] if matched else None,
                "rerankScore": chunk.rerank_score,
                "authorityLevel": chunk.authority_level,
                "effectiveFrom": chunk.effective_from,
                "effectiveTo": chunk.effective_to,
                "contentPreview": chunk.content[:300],
            }
        )

    return JSONResponse(
        {
            "query": request.query,
            "tenantId": str(tenant_id),
            "nowTs": now_ts,
            "count": len(chunks),
            "chunks": chunks,
        }
    )


if __name__ == "__main__":
    import uvicorn
    from app.config import settings
    uvicorn.run("app.main:app", host="0.0.0.0", port=settings.port, reload=True)

