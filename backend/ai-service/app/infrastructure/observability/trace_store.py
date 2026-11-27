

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


async def list_trace_spans(tenant_id: UUID | None, trace_id: UUID) -> list[TraceSpan]:
    query: dict = {"trace_id": str(trace_id)}
    if tenant_id:
        query["tenant_id"] = str(tenant_id)
    cursor = _collection.find(query).sort("started_at", ASCENDING)
    spans: list[TraceSpan] = []
    async for document in cursor:
        document.pop("_id", None)
        spans.append(TraceSpan.model_validate(document))

    # Fallback: if not found under specified tenant_id, search globally by trace_id
    if not spans and tenant_id:
        cursor = _collection.find({"trace_id": str(trace_id)}).sort("started_at", ASCENDING)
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


async def lookup_turns_and_traces(
    tenant_id: UUID | None = None,
    conversation_id: str | None = None,
    message_id: str | None = None,
    limit: int = 20,
) -> list[dict]:
    """Look up turns and their trace_ids by conversation_id or message_id."""
    query: dict = {}
    if tenant_id:
        query["tenant_id"] = str(tenant_id)
    if conversation_id and conversation_id.strip():
        query["conversation_id"] = conversation_id.strip()
    if message_id and message_id.strip():
        m_id = message_id.strip()
        query["$or"] = [
            {"inbound_message_id": m_id},
            {"outbound_message_id": m_id},
            {"id": m_id},
            {"turn_id": m_id},
        ]

    if not query:
        return []

    turns_collection = _client.get_default_database().get_collection("ai_turns")
    cursor = turns_collection.find(query).sort("started_at", DESCENDING).limit(min(max(limit, 1), 50))
    results = []
    async for doc in cursor:
        doc.pop("_id", None)
        turn_id = doc.get("id")
        results.append({
            "turn_id": str(turn_id) if turn_id else None,
            "trace_id": str(turn_id) if turn_id else None,
            "tenant_id": str(doc.get("tenant_id")) if doc.get("tenant_id") else None,
            "conversation_id": doc.get("conversation_id"),
            "inbound_message_id": doc.get("inbound_message_id"),
            "outbound_message_id": doc.get("outbound_message_id"),
            "input_text": doc.get("input_text", ""),
            "status": doc.get("status", "UNKNOWN"),
            "coverage_status": doc.get("coverage_status"),
            "started_at": doc.get("started_at").isoformat() if isinstance(doc.get("started_at"), datetime) else doc.get("started_at"),
            "duration_ms": doc.get("duration_ms"),
        })

    # Fallback: If no results found under specific tenant_id, search cross-tenant
    if not results and tenant_id:
        fallback_query = dict(query)
        fallback_query.pop("tenant_id", None)
        if fallback_query:
            cursor = turns_collection.find(fallback_query).sort("started_at", DESCENDING).limit(min(max(limit, 1), 50))
            async for doc in cursor:
                doc.pop("_id", None)
                turn_id = doc.get("id")
                results.append({
                    "turn_id": str(turn_id) if turn_id else None,
                    "trace_id": str(turn_id) if turn_id else None,
                    "tenant_id": str(doc.get("tenant_id")) if doc.get("tenant_id") else None,
                    "conversation_id": doc.get("conversation_id"),
                    "inbound_message_id": doc.get("inbound_message_id"),
                    "outbound_message_id": doc.get("outbound_message_id"),
                    "input_text": doc.get("input_text", ""),
                    "status": doc.get("status", "UNKNOWN"),
                    "coverage_status": doc.get("coverage_status"),
                    "started_at": doc.get("started_at").isoformat() if isinstance(doc.get("started_at"), datetime) else doc.get("started_at"),
                    "duration_ms": doc.get("duration_ms"),
                })

    return results
