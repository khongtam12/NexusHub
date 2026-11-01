

from uuid import UUID

from datetime import datetime

from pymongo import ASCENDING, DESCENDING, AsyncMongoClient

from app.config.settings import settings
from app.domain.observability.models import TraceSpan

_client = AsyncMongoClient(settings.mongo_uri_trace)
_collection = _client.get_default_database().get_collection("traces")


async def close() -> None:
  await _client.close()


async def ensure_indexes() -> None:
    await _collection.create_index(
        [("tenant_id", ASCENDING), ("trace_id", ASCENDING), ("span_type", ASCENDING)]
    )
    await _collection.create_index(
        [("tenant_id", ASCENDING), ("span_type", ASCENDING), ("started_at", DESCENDING)]
    )


async def emit(span: TraceSpan) -> None:
    await _collection.insert_one(span.model_dump(mode="json"))


async def get_generation_span(tenant_id: UUID, trace_id: UUID) -> TraceSpan | None:
    document = await _collection.find_one({
        "tenant_id": str(tenant_id),
        "trace_id": str(trace_id),
        "span_type": "GENERATE",
    })
    if not document:
        return None
    document.pop("_id", None)
    return TraceSpan.model_validate(document)


async def list_trace_spans(tenant_id: UUID, trace_id: UUID) -> list[TraceSpan]:
    cursor = _collection.find({
        "tenant_id": str(tenant_id),
        "trace_id": str(trace_id),
    }).sort("started_at", ASCENDING)
    spans: list[TraceSpan] = []
    async for document in cursor:
        document.pop("_id", None)
        spans.append(TraceSpan.model_validate(document))
    return spans


async def summarize_traces(
    tenant_id: UUID, trace_ids: list[UUID]
) -> dict[UUID, dict[str, int]]:
    """Return latency and citation counts for many traces in one Mongo query."""
    if not trace_ids:
        return {}
    pipeline = [
        {"$match": {
            "tenant_id": str(tenant_id),
            "trace_id": {"$in": [str(value) for value in trace_ids]},
        }},
        {"$group": {
            "_id": "$trace_id",
            "latency_ms": {"$sum": {"$ifNull": ["$latency_ms", 0]}},
            "citation_count": {"$max": {
                "$cond": [
                    {"$eq": ["$span_type", "GENERATE"]},
                    {"$size": {"$ifNull": ["$output_summary.citedChunkIds", []]}},
                    0,
                ]
            }},
        }},
    ]
    result: dict[UUID, dict[str, int]] = {}
    cursor = await _collection.aggregate(pipeline)
    async for row in cursor:
        result[UUID(row["_id"])] = {
            "latency_ms": int(row.get("latency_ms", 0)),
            "citation_count": int(row.get("citation_count", 0)),
        }
    return result


async def count_grounded_done_turns(tenant_id: UUID, cutoff: datetime) -> int:
    """Count completed turns whose generation cited at least one knowledge chunk."""
    pipeline = [
        {"$match": {
            "tenant_id": str(tenant_id),
            "span_type": "GENERATE",
            "started_at": {"$gte": cutoff},
            "output_summary.citedChunkIds.0": {"$exists": True},
        }},
        {"$lookup": {
            "from": "ai_turns",
            "let": {"trace_id": "$trace_id", "tenant_id": "$tenant_id"},
            "pipeline": [
                {"$match": {"$expr": {"$and": [
                    {"$eq": ["$id", "$$trace_id"]},
                    {"$eq": ["$tenant_id", "$$tenant_id"]},
                    {"$eq": ["$status", "DONE"]},
                    {"$gte": ["$started_at", cutoff]},
                ]}}},
                {"$limit": 1},
            ],
            "as": "turn",
        }},
        {"$match": {"turn.0": {"$exists": True}}},
        {"$group": {"_id": "$trace_id"}},
        {"$count": "value"},
    ]
    cursor = await _collection.aggregate(pipeline)
    rows = [row async for row in cursor]
    return int(rows[0]["value"]) if rows else 0
