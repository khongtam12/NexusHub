"""Trace span emission — schema-v0.1.md §7.1. Every pipeline module must
emit one of these; it is the only way to know later which module ran, how
long it took, and what it cost.

Stored in MongoDB Atlas per Milestone.md 1b — writes will fail until the
TLS handshake issue there is resolved (docs/ops/gap-remediation-plan-v0.1.md).

Uses pymongo's native async client (pymongo>=4.9), not Motor — Motor is
deprecated in favor of this as of 2025.
"""

from pymongo import AsyncMongoClient

from app.config import settings
from app.schemas.entities import TraceSpan

_client = AsyncMongoClient(settings.mongo_uri_trace)
_collection = _client.get_default_database().get_collection("traces")


async def emit(span: TraceSpan) -> None:
    await _collection.insert_one(span.model_dump(mode="json"))
