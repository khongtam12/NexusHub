"""Tenant-scoped handoff safeguards with immutable audit records."""

from __future__ import annotations

from datetime import datetime, timezone
from uuid import UUID, uuid4

from pymongo import ASCENDING, AsyncMongoClient

from app.config.settings import settings
from app.domain.handoff import HandoffSettings

_client = AsyncMongoClient(settings.mongo_uri_trace)
_database = _client.get_default_database()
_collection = _database.get_collection("handoff_settings")
_audit = _database.get_collection("handoff_settings_audit")


async def ensure_indexes() -> None:
    await _collection.create_index(
        [("tenant_id", ASCENDING), ("bot_version_id", ASCENDING)], unique=True
    )
    await _audit.create_index(
        [("tenant_id", ASCENDING), ("created_at", ASCENDING)]
    )


async def close() -> None:
    await _client.close()


def _model(document: dict) -> HandoffSettings:
    value = dict(document)
    value.pop("_id", None)
    return HandoffSettings.model_validate(value)


async def get(tenant_id: UUID, bot_version_id: UUID) -> HandoffSettings:
    document = await _collection.find_one({
        "tenant_id": str(tenant_id), "bot_version_id": str(bot_version_id),
    })
    return _model(document) if document else HandoffSettings(
        tenant_id=tenant_id, bot_version_id=bot_version_id
    )


async def update(
    tenant_id: UUID,
    bot_version_id: UUID,
    max_clarification_attempts: int,
    attach_conversation_summary: bool,
    actor: str,
    *,
    customer_message_enabled: bool = True,
    customer_message: str = "Tôi đang chuyển bạn tới nhân viên hỗ trợ. Vui lòng chờ trong giây lát.",
) -> HandoffSettings:
    previous = await get(tenant_id, bot_version_id)
    now = datetime.now(timezone.utc)
    current = HandoffSettings(
        tenant_id=tenant_id,
        bot_version_id=bot_version_id,
        configured=True,
        max_clarification_attempts=max_clarification_attempts,
        attach_conversation_summary=attach_conversation_summary,
        customer_message_enabled=customer_message_enabled,
        customer_message=customer_message.strip(),
        updated_by=actor,
        updated_at=now,
    )
    serialized = current.model_dump(mode="json")
    await _collection.replace_one(
        {"tenant_id": str(tenant_id), "bot_version_id": str(bot_version_id)},
        serialized,
        upsert=True,
    )
    await _audit.insert_one({
        "id": str(uuid4()),
        "tenant_id": str(tenant_id),
        "bot_version_id": str(bot_version_id),
        "previous": previous.model_dump(mode="json"),
        "current": serialized,
        "actor": actor,
        "created_at": now,
    })
    return current
