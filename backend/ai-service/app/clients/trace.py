"""Trace span emission — schema-v0.1.md §7.1. Every pipeline module must
emit one of these; it is the only way to know later which module ran, how
long it took, and what it cost.

Stored in MongoDB Atlas per Milestone.md 1b (`MONGO_URI_AI_SERVICE`, roadmap-
status.md blocker #4 — resolved 2026-08-18, reuses the same Atlas user as
`MONGO_URI_MESSAGE` under a separate `ai_service_trace_db` database).

Uses pymongo's native async client (pymongo>=4.9), not Motor — Motor is
deprecated in favor of this as of 2025.

Moved here from app/trace.py (code-organization-refactor-v0.1.md D.3,
2026-08-18) — every other client (Qdrant, OpenSearch, LLM Gateway, reranker,
external services) already lives in app/clients/; this was the one
holdout. No caller existed yet to update (Trace wiring is build-plan task
4.3, not started) — cheapest possible time to move it.
"""

from pymongo import AsyncMongoClient

from app.config import settings
from app.schemas.entities import TraceSpan

_client = AsyncMongoClient(settings.mongo_uri_trace)
_collection = _client.get_default_database().get_collection("traces")


async def close() -> None:
    """Called from app.main's lifespan on shutdown (Giai đoạn B.2,
    phase4-orchestrator-plan-v0.1.md) — same reasoning as qdrant.py::close."""
    await _client.close()


async def emit(span: TraceSpan) -> None:
    await _collection.insert_one(span.model_dump(mode="json"))
