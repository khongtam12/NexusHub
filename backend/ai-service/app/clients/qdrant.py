"""Qdrant client — api-contract-v0.1.md §4.4, vector leg of hybrid retrieval.

Filtering by tenant_id/visibility/owner_id/effective_to must be a payload
pre-filter on the search call itself (§6.1) — never fetch-then-filter.

Embedding model: whichever provider `app.clients.llm_gateway.ROLE_CONFIG
[Role.EMBEDDING]` names (currently OpenAI `text-embedding-3-small` — moved
off Gemini `gemini-embedding-001` 2026-08-29, see the comment there for why).
768 dims either way (`EMBEDDING_DIM`, llm_gateway.py) via each provider's
native truncation support, plenty for a demo-scale KB and keeps the
collection small. Distance: cosine -- correct for both providers' embeddings,
not Gemini-specific.

Signature note (extends the Phase 0 stub, kept in sync with api-contract
§4.4/§6.1 by this comment): `search()` originally only took `tenant_id` —
insufficient for the mandatory pre-filter, which also needs
`visibility_allowed` and `now_ts` (effective_to check) and optionally
`owner_id`. Same class of fix as build-plan tasks 1.2/1.3.
"""

from __future__ import annotations

from qdrant_client import AsyncQdrantClient, models

from app.clients.llm_gateway import EMBEDDING_DIM
from app.config import settings

DISTANCE = models.Distance.COSINE

client = AsyncQdrantClient(url=settings.qdrant_url)


async def close() -> None:
    """Called from app.main's lifespan on shutdown (Giai đoạn B.2,
    phase4-orchestrator-plan-v0.1.md). Construction stays at module level
    (unchanged from Phase 0/2) — qdrant-client opens no connection until the
    first real call, so eager construction costs nothing; only *closing* on
    shutdown was actually missing."""
    await client.close()


async def ensure_collection(collection_name: str) -> None:
    """Create the collection if missing (idempotent) — used by the seed
    script, task 2.4."""
    if not await client.collection_exists(collection_name):
        await client.create_collection(
            collection_name=collection_name,
            vectors_config=models.VectorParams(size=EMBEDDING_DIM, distance=DISTANCE),
        )


async def upsert_chunks(collection_name: str, points: list[models.PointStruct]) -> None:
    await client.upsert(collection_name=collection_name, points=points, wait=True)


async def delete_by_document(collection_name: str, document_id: str) -> None:
    """Epic 2 (knowledge-epic2-ai-sync-plan-v0.1.md §3.4) -- xoá mọi chunk
    của 1 document. Idempotent: xoá filter rỗng kết quả không lỗi nếu
    document chưa từng được index."""
    await client.delete(
        collection_name=collection_name,
        points_selector=models.FilterSelector(
            filter=models.Filter(
                must=[models.FieldCondition(key="document_id", match=models.MatchValue(value=document_id))]
            )
        ),
        wait=True,
    )


def _visibility_filter(
    tenant_id: str,
    visibility_allowed: list[str],
    now_ts: str,
    owner_id: str | None,
    channel: str | None,
) -> models.Filter:
    must: list[models.FieldCondition] = [
        models.FieldCondition(key="tenant_id", match=models.MatchValue(value=tenant_id)),
        models.FieldCondition(key="visibility", match=models.MatchAny(any=visibility_allowed)),
    ]
    if owner_id is not None:
        must.append(
            models.FieldCondition(key="owner_id", match=models.MatchValue(value=owner_id))
        )
    # B0.5 (knowledge-b0-index-sync-fix-plan-v0.1.md §4) -- channel=None
    # (gap_detection.py's oracle test, cố ý bỏ qua ACL VÀ cờ kênh) giữ
    # nguyên hành vi trước B0: không lọc theo kênh.
    if channel is not None:
        must.append(models.FieldCondition(key=f"{channel}_enabled", match=models.MatchValue(value=True)))
    # B1.4 (knowledge-b1-backend-prep-plan-v0.1.md §5) -- nửa còn lại của
    # Scheduling cấp nội dung: effective_from luôn có mặt trong payload
    # (app/ingestion/chunker.py::build_chunks, không nullable), nên khác
    # effective_to phía dưới, đây là điều kiện range đơn giản, không cần
    # nhánh "hoặc chưa có field".
    must.append(models.FieldCondition(key="effective_from", range=models.DatetimeRange(lte=now_ts)))
    return models.Filter(
        must=must,
        # effective_to IS NULL (still in force) OR effective_to >= now
        # (§6.3: resolved at query time, never from a stale snapshot).
        should=[
            models.IsNullCondition(is_null=models.PayloadField(key="effective_to")),
            models.FieldCondition(key="effective_to", range=models.DatetimeRange(gte=now_ts)),
        ],
    )


async def search(
    collection_name: str,
    query_vector: list[float],
    tenant_id: str,
    visibility_allowed: list[str],
    now_ts: str,
    owner_id: str | None = None,
    limit: int = 10,
    channel: str | None = None,
) -> list[dict]:
    result = await client.query_points(
        collection_name=collection_name,
        query=query_vector,
        query_filter=_visibility_filter(tenant_id, visibility_allowed, now_ts, owner_id, channel),
        limit=limit,
        with_payload=True,
    )
    return [
        {"id": str(point.id), "score": point.score, **(point.payload or {})}
        for point in result.points
    ]
