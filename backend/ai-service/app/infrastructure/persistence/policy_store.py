"""Mongo persistence for tenant policy versions.

Policies are configuration, not traces: every edit creates or changes a DRAFT;
only one PUBLISHED version per tenant/bot is used by the live pipeline.
"""

from __future__ import annotations

from datetime import datetime, timezone
from uuid import UUID, uuid4

from pymongo import ASCENDING, AsyncMongoClient, DESCENDING
from pymongo.errors import PyMongoError

from app.config.settings import settings
from app.domain.policy import PolicyRule
from app.domain.policy import PolicyVersion, PolicyVersionStatus
from app.infrastructure.persistence.versioning import DraftRevisionConflictError

_client = AsyncMongoClient(settings.mongo_uri_trace)
_collection = _client.get_default_database().get_collection("policy_versions")
_audit = _client.get_default_database().get_collection("policy_version_audit")


def _now() -> datetime:
    return datetime.now(timezone.utc)


def _model(document: dict) -> PolicyVersion:
    document = dict(document)
    document.pop("_id", None)
    return PolicyVersion.model_validate(document)


async def close() -> None:
    await _client.close()


async def ensure_indexes() -> None:
    await _collection.create_index(
        [("tenant_id", ASCENDING), ("bot_version_id", ASCENDING), ("version", DESCENDING)],
        unique=True,
    )
    await _audit.create_index(
        [("tenant_id", ASCENDING), ("created_at", DESCENDING)]
    )


async def _record_audit(
    *, tenant_id: UUID, bot_version_id: UUID, action: str,
    resource_id: UUID, actor: str, reason: str | None = None,
    previous_id: str | None = None,
) -> None:
    await _audit.insert_one({
        "id": str(uuid4()), "tenant_id": str(tenant_id),
        "bot_version_id": str(bot_version_id), "action": action,
        "resource_id": str(resource_id), "previous_id": previous_id,
        "actor": actor, "reason": reason, "created_at": _now(),
    })


async def list_versions(tenant_id: UUID, bot_version_id: UUID) -> list[PolicyVersion]:
    cursor = _collection.find(
        {"tenant_id": str(tenant_id), "bot_version_id": str(bot_version_id)}
    ).sort("version", DESCENDING)
    return [_model(document) async for document in cursor]


async def get_version(tenant_id: UUID, bot_version_id: UUID, policy_version_id: UUID) -> PolicyVersion | None:
    document = await _collection.find_one(
        {"id": str(policy_version_id), "tenant_id": str(tenant_id), "bot_version_id": str(bot_version_id)}
    )
    return _model(document) if document else None


async def create_draft(
    tenant_id: UUID,
    bot_version_id: UUID,
    rules: list[PolicyRule],
    created_by: str,
    note: str | None = None,
    rollback_of: UUID | None = None,
    revision_of: UUID | None = None,
) -> PolicyVersion:
    latest = await _collection.find_one(
        {"tenant_id": str(tenant_id), "bot_version_id": str(bot_version_id)}, sort=[("version", DESCENDING)]
    )
    now = _now()
    record = PolicyVersion(
        id=uuid4(), tenant_id=tenant_id, bot_version_id=bot_version_id,
        version=(int(latest["version"]) + 1) if latest else 1,
        status=PolicyVersionStatus.DRAFT, rules=rules, note=note,
        created_by=created_by, updated_by=created_by, created_at=now, updated_at=now,
        rollback_of=rollback_of, revision_of=revision_of,
    )
    await _collection.insert_one(record.model_dump(mode="json"))
    await _record_audit(
        tenant_id=tenant_id, bot_version_id=bot_version_id,
        action=(
            "ROLLBACK_DRAFT_CREATED" if rollback_of
            else "DRAFT_REVISED" if revision_of
            else "DRAFT_CREATED"
        ),
        resource_id=record.id, actor=created_by, reason=note,
        previous_id=str(rollback_of or revision_of) if (rollback_of or revision_of) else None,
    )
    return record


async def replace_draft(
    tenant_id: UUID, bot_version_id: UUID, policy_version_id: UUID, rules: list[PolicyRule], note: str | None, updated_by: str,
) -> PolicyVersion | None:
    source = await _collection.find_one({
        "id": str(policy_version_id), "tenant_id": str(tenant_id),
        "bot_version_id": str(bot_version_id), "status": "DRAFT",
    })
    if source is None:
        return None
    revision = await create_draft(
        tenant_id, bot_version_id, rules, updated_by, note,
        revision_of=policy_version_id,
    )
    result = await _collection.update_one(
        {
            "id": str(policy_version_id), "tenant_id": str(tenant_id),
            "bot_version_id": str(bot_version_id), "status": "DRAFT",
        },
        {"$set": {
            "status": PolicyVersionStatus.ARCHIVED.value,
            "superseded_by": str(revision.id),
            "updated_by": updated_by,
            "updated_at": _now(),
        }},
    )
    if result.modified_count != 1:
        await _collection.update_one(
            {"id": str(revision.id)},
            {"$set": {"status": PolicyVersionStatus.ARCHIVED.value}},
        )
        raise DraftRevisionConflictError("Policy draft was already revised by another user")
    return revision


async def publish(tenant_id: UUID, bot_version_id: UUID, policy_version_id: UUID, actor: str) -> PolicyVersion | None:
    draft = await _collection.find_one(
        {"id": str(policy_version_id), "tenant_id": str(tenant_id), "bot_version_id": str(bot_version_id), "status": "DRAFT"}
    )
    if not draft:
        return None
    now = _now()
    previous = await _collection.find_one(
        {"tenant_id": str(tenant_id), "bot_version_id": str(bot_version_id), "status": "PUBLISHED"},
        projection={"id": 1},
    )
    await _collection.update_many(
        {"tenant_id": str(tenant_id), "bot_version_id": str(bot_version_id), "status": "PUBLISHED"},
        {"$set": {"status": "ARCHIVED", "updated_at": now}},
    )
    await _collection.update_one(
        {"id": str(policy_version_id)},
        {"$set": {"status": "PUBLISHED", "published_at": now, "published_by": actor, "updated_by": actor, "updated_at": now}},
    )
    await _record_audit(
        tenant_id=tenant_id, bot_version_id=bot_version_id, action="PUBLISHED",
        resource_id=policy_version_id, actor=actor,
        previous_id=previous.get("id") if previous else None,
    )
    return await get_version(tenant_id, bot_version_id, policy_version_id)


async def published(tenant_id: UUID, bot_version_id: UUID) -> PolicyVersion | None:
    document = await _collection.find_one(
        {"tenant_id": str(tenant_id), "bot_version_id": str(bot_version_id), "status": "PUBLISHED"},
        sort=[("version", DESCENDING)],
    )
    return _model(document) if document else None


async def published_rules(tenant_id: UUID, bot_version_id: UUID) -> list[PolicyRule] | None:
    """Return None when no published policy exists; callers may safely fallback."""
    try:
        version = await published(tenant_id, bot_version_id)
        return version.rules if version else None
    except PyMongoError:
        return None
