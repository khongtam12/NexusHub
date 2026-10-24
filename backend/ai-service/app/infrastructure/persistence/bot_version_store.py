"""Mongo registry for stable, tenant-scoped Fin AI bot versions."""

from __future__ import annotations

from datetime import datetime, timezone
from uuid import NAMESPACE_URL, UUID, uuid5

from pymongo import ASCENDING, AsyncMongoClient, ReturnDocument

from app.config.settings import settings
from app.domain.bot_versions import BotVersionRecord, BotVersionStatus

_client = AsyncMongoClient(settings.mongo_uri_trace)
_collection = _client.get_default_database().get_collection("bot_versions")


def _now() -> datetime:
    return datetime.now(timezone.utc)


def default_bot_version_id(tenant_id: UUID) -> UUID:
    """Return a deterministic initial version ID unique to the tenant."""
    return uuid5(NAMESPACE_URL, f"nexushub:fin-ai:{tenant_id}:version:1")


def _model(document: dict) -> BotVersionRecord:
    payload = dict(document)
    payload.pop("_id", None)
    return BotVersionRecord.model_validate(payload)


async def ensure_indexes() -> None:
    await _collection.create_index(
        [("tenant_id", ASCENDING), ("version", ASCENDING)], unique=True
    )
    await _collection.create_index(
        [("tenant_id", ASCENDING), ("status", ASCENDING)]
    )


async def get_or_create_active(tenant_id: UUID) -> BotVersionRecord:
    now = _now()
    document = await _collection.find_one_and_update(
        {"tenant_id": str(tenant_id), "status": BotVersionStatus.ACTIVE.value},
        {
            "$setOnInsert": {
                "id": str(default_bot_version_id(tenant_id)),
                "tenant_id": str(tenant_id),
                "version": 1,
                "status": BotVersionStatus.ACTIVE.value,
                "created_at": now,
                "updated_at": now,
            }
        },
        upsert=True,
        return_document=ReturnDocument.AFTER,
    )
    return _model(document)


async def close() -> None:
    await _client.close()
