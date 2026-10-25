

from uuid import UUID

from pymongo import ASCENDING, AsyncMongoClient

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
