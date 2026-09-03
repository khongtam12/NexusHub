
from __future__ import annotations

from qdrant_client import AsyncQdrantClient, models

from app.clients.llm_gateway import EMBEDDING_DIM
from app.config import settings

DISTANCE = models.Distance.COSINE

client = AsyncQdrantClient(url=settings.qdrant_url)


async def close() -> None:
    await client.close()


async def ensure_collection(collection_name: str) -> None:
    if not await client.collection_exists(collection_name):
        await client.create_collection(
            collection_name=collection_name,
            vectors_config=models.VectorParams(size=EMBEDDING_DIM, distance=DISTANCE),
        )


async def upsert_chunks(collection_name: str, points: list[models.PointStruct]) -> None:
    await client.upsert(collection_name=collection_name, points=points, wait=True)


async def delete_by_document(collection_name: str, document_id: str) -> None:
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
    if channel is not None:
        must.append(models.FieldCondition(key=f"{channel}_enabled", match=models.MatchValue(value=True)))
    must.append(models.FieldCondition(key="effective_from", range=models.DatetimeRange(lte=now_ts)))
    return models.Filter(
        must=must,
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
