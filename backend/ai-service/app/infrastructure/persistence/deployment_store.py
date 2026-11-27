"""Mongo persistence and immutable audit history for deployment controls."""

from __future__ import annotations

from datetime import datetime, timezone
from uuid import UUID, uuid4

from pymongo import ASCENDING, AsyncMongoClient, DESCENDING

from app.config.settings import settings
from app.domain.channels import ChannelType
from app.domain.deployment import DeploymentMode, DeploymentSettings

_client = AsyncMongoClient(settings.mongo_uri_trace)
_database = _client.get_default_database()
_collection = _database.get_collection("deployment_settings")
_audit_collection = _database.get_collection("deployment_audit")


def _now() -> datetime:
    return datetime.now(timezone.utc)


def _model(document: dict) -> DeploymentSettings:
    value = dict(document)
    value.pop("_id", None)
    if "channel_type_modes" not in value:
        legacy_modes = value.get("channel_modes") or {}
        type_modes: dict[str, DeploymentMode] = {}
        channel_modes: dict[str, DeploymentMode] = {}
        for key, mode in legacy_modes.items():
            try:
                type_modes[ChannelType.parse(key).value] = mode
            except ValueError:
                channel_modes[str(key)] = mode
        value["channel_type_modes"] = type_modes
        value["channel_modes"] = channel_modes
    return DeploymentSettings.model_validate(value)


async def ensure_indexes() -> None:
    await _collection.create_index(
        [("tenant_id", ASCENDING), ("updated_at", DESCENDING)]
    )
    await _audit_collection.create_index(
        [("tenant_id", ASCENDING), ("created_at", DESCENDING)]
    )


async def close() -> None:
    await _client.close()


async def get(tenant_id: UUID, bot_version_id: UUID | None = None) -> DeploymentSettings:
    document = await _collection.find_one(
        {"tenant_id": str(tenant_id)},
        sort=[("updated_at", DESCENDING)],
    )
    if document:
        return _model(document)
    # Fail-safe default: an unconfigured tenant must never answer customers.
    return DeploymentSettings(tenant_id=tenant_id)


async def update(
    tenant_id: UUID,
    bot_version_id: UUID | None,
    mode: DeploymentMode,
    channel_type_modes: dict[ChannelType, DeploymentMode],
    channel_modes: dict[str, DeploymentMode],
    actor: str,
    reason: str | None,
) -> DeploymentSettings:
    previous = await get(tenant_id)
    now = _now()
    record = DeploymentSettings(
        tenant_id=tenant_id,
        mode=mode,
        channel_type_modes=channel_type_modes,
        channel_modes=channel_modes,
        updated_by=actor,
        updated_at=now,
        reason=reason,
    )
    serialized = record.model_dump(mode="json")
    await _collection.replace_one(
        {"tenant_id": str(tenant_id)},
        serialized,
        upsert=True,
    )
    await _audit_collection.insert_one(
        {
            "id": str(uuid4()),
            "tenant_id": str(tenant_id),
            "previous": previous.model_dump(mode="json"),
            "current": serialized,
            "actor": actor,
            "reason": reason,
            "created_at": now,
        }
    )
    return record
