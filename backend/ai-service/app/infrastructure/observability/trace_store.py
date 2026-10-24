

from pymongo import AsyncMongoClient

from app.config.settings import settings
from app.domain.observability.models import TraceSpan

_client = AsyncMongoClient(settings.mongo_uri_trace)
_collection = _client.get_default_database().get_collection("traces")


async def close() -> None:
    """Called from app.main's lifespan on shutdown (Giai đoạn B.2,
    phase4-orchestrator-plan-v0.1.md) — same reasoning as qdrant.py::close."""
    await _client.close()


async def emit(span: TraceSpan) -> None:
    await _collection.insert_one(span.model_dump(mode="json"))
