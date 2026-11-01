
from __future__ import annotations

from qdrant_client import AsyncQdrantClient, models

from app.config.settings import settings
from app.domain.channels import KnowledgeAudience
from app.infrastructure.llm.routing import EMBEDDING_PROFILE

DISTANCE = models.Distance.COSINE
EMBEDDING_DIM = EMBEDDING_PROFILE.dimension

client = AsyncQdrantClient(url=settings.qdrant_url)


async def close() -> None:
    await client.close()


async def ensure_collection(collection_name: str, vector_size: int | None = None) -> None:
    expected_size = vector_size or EMBEDDING_PROFILE.dimension
    if await client.collection_exists(collection_name):
        collection = await client.get_collection(collection_name)
        vectors = collection.config.params.vectors
        actual_size = vectors.size if isinstance(vectors, models.VectorParams) else None
        if actual_size != expected_size:
            raise ValueError(
                f"Qdrant collection={collection_name} has vector size={actual_size}, "
                f"but embedding profile={EMBEDDING_PROFILE.profile_id} requires {expected_size}"
            )
        return
    await client.create_collection(
        collection_name=collection_name,
        vectors_config=models.VectorParams(size=expected_size, distance=DISTANCE),
    )


async def upsert_chunks(collection_name: str, points: list[models.PointStruct]) -> None:
    await client.upsert(collection_name=collection_name, points=points, wait=True)


async def get_by_ids(collection_name: str, point_ids: list[str]) -> list[dict]:
    """Fetch known chunk IDs for local context expansion after filtered search."""
    if not point_ids:
        return []
    points = await client.retrieve(
        collection_name=collection_name,
        ids=point_ids,
        with_payload=True,
    )
    return [{"id": str(point.id), **(point.payload or {})} for point in points]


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


def _document_version_filter(document_id: str, index_version: str) -> models.Filter:
    return models.Filter(
        must=[
            models.FieldCondition(key="document_id", match=models.MatchValue(value=document_id)),
            models.FieldCondition(key="index_version", match=models.MatchValue(value=index_version)),
        ]
    )


async def count_by_document_version(
    collection_name: str, document_id: str, index_version: str
) -> int:
    result = await client.count(
        collection_name=collection_name,
        count_filter=_document_version_filter(document_id, index_version),
        exact=True,
    )
    return result.count


async def set_version_active(
    collection_name: str, document_id: str, index_version: str, active: bool
) -> None:
    await client.set_payload(
        collection_name=collection_name,
        payload={"is_active": active},
        points=models.FilterSelector(filter=_document_version_filter(document_id, index_version)),
        wait=True,
    )


async def set_other_versions_inactive(
    collection_name: str, document_id: str, active_version: str
) -> None:
    selector = models.FilterSelector(
        filter=models.Filter(
            must=[models.FieldCondition(key="document_id", match=models.MatchValue(value=document_id))],
            must_not=[
                models.FieldCondition(key="index_version", match=models.MatchValue(value=active_version))
            ],
        )
    )
    await client.set_payload(
        collection_name=collection_name, payload={"is_active": False}, points=selector, wait=True
    )


async def set_all_versions_inactive(collection_name: str, document_id: str) -> None:
    await client.set_payload(
        collection_name=collection_name,
        payload={"is_active": False},
        points=models.FilterSelector(
            filter=models.Filter(
                must=[models.FieldCondition(
                    key="document_id", match=models.MatchValue(value=document_id)
                )]
            )
        ),
        wait=True,
    )


async def delete_inactive_by_document(collection_name: str, document_id: str) -> None:
    await client.delete(
        collection_name=collection_name,
        points_selector=models.FilterSelector(
            filter=models.Filter(
                must=[
                    models.FieldCondition(key="document_id", match=models.MatchValue(value=document_id)),
                    models.FieldCondition(key="is_active", match=models.MatchValue(value=False)),
                ]
            )
        ),
        wait=True,
    )


def _visibility_filter(
    tenant_id: str,
    visibility_allowed: list[str],
    now_ts: str,
    owner_id: str | None,
    audience: KnowledgeAudience | None,
    embedding_profile_id: str | None,
    document_versions: dict[str, str] | None,
) -> models.Filter:
    must: list[models.Condition] = [
        models.FieldCondition(key="tenant_id", match=models.MatchValue(value=tenant_id)),
        models.FieldCondition(key="visibility", match=models.MatchAny(any=visibility_allowed)),
    ]
    if owner_id is not None:
        must.append(
            models.FieldCondition(key="owner_id", match=models.MatchValue(value=owner_id))
        )
    if audience is not None:
        must.append(
            models.FieldCondition(
                key=f"{audience.value}_enabled",
                match=models.MatchValue(value=True),
            )
        )
    if embedding_profile_id is not None:
        must.append(
            models.FieldCondition(
                key="embedding_profile_id",
                match=models.MatchValue(value=embedding_profile_id),
            )
        )
    if document_versions is not None:
        must.append(models.Filter(
            should=[
                models.Filter(must=[
                    models.FieldCondition(
                        key="document_id", match=models.MatchValue(value=document_id)
                    ),
                    models.FieldCondition(
                        key="index_version", match=models.MatchValue(value=index_version)
                    ),
                ])
                for document_id, index_version in document_versions.items()
            ]
        ))
    # Exclusion filters preserve backwards compatibility with legacy points:
    # a missing activation/date field is treated as active and unbounded.
    must_not: list[models.Condition] = [
        models.FieldCondition(
            key="effective_from", range=models.DatetimeRange(gt=now_ts)
        ),
        models.FieldCondition(
            key="effective_to", range=models.DatetimeRange(lt=now_ts)
        ),
    ]
    if document_versions is None:
        must_not.insert(
            0, models.FieldCondition(key="is_active", match=models.MatchValue(value=False))
        )
    return models.Filter(must=must, must_not=must_not)


async def search(
    collection_name: str,
    query_vector: list[float],
    tenant_id: str,
    visibility_allowed: list[str],
    now_ts: str,
    owner_id: str | None = None,
    limit: int = 10,
    audience: KnowledgeAudience | None = None,
    embedding_profile_id: str | None = None,
    document_versions: dict[str, str] | None = None,
) -> list[dict]:
    if document_versions == {}:
        return []
    result = await client.query_points(
        collection_name=collection_name,
        query=query_vector,
        query_filter=_visibility_filter(
            tenant_id,
            visibility_allowed,
            now_ts,
            owner_id,
            audience,
            embedding_profile_id,
            document_versions,
        ),
        limit=limit,
        with_payload=True,
    )
    return [
        {"id": str(point.id), "score": point.score, **(point.payload or {})}
        for point in result.points
    ]
