"""Durable multi-turn state for Fin AI turns and routed tasks."""

from __future__ import annotations

from datetime import datetime, timezone
from uuid import UUID

from pymongo import ASCENDING, DESCENDING, AsyncMongoClient, ReturnDocument

from app.config.settings import settings
from app.domain.conversation.models import Task, TaskStatus, Turn, TurnStatus
from app.infrastructure.persistence.mappers.conversation import (
    task_from_document,
    task_to_document,
    turn_from_document,
    turn_to_document,
)
from app.infrastructure.persistence.patches import TaskPatch, TurnPatch

_client = AsyncMongoClient(settings.mongo_uri_trace)
_database = _client.get_default_database()
_turns = _database.get_collection("ai_turns")
_tasks = _database.get_collection("ai_tasks")

_TERMINAL_TASK_STATUSES = {
    TaskStatus.DONE.value,
    TaskStatus.FAILED.value,
    TaskStatus.CANCELLED.value,
    TaskStatus.ESCALATED.value,
}


def _now() -> datetime:
    return datetime.now(timezone.utc)


async def ensure_indexes() -> None:
    await _turns.create_index([("tenant_id", ASCENDING), ("id", ASCENDING)], unique=True)
    await _turns.create_index(
        [("tenant_id", ASCENDING), ("conversation_id", ASCENDING), ("started_at", DESCENDING)]
    )
    await _turns.create_index(
        [("tenant_id", ASCENDING), ("started_at", DESCENDING), ("id", DESCENDING)]
    )
    await _turns.create_index(
        [("tenant_id", ASCENDING), ("status", ASCENDING), ("started_at", DESCENDING)]
    )
    await _turns.create_index(
        [("tenant_id", ASCENDING), ("deployment_mode", ASCENDING), ("started_at", DESCENDING)]
    )
    await _turns.create_index(
        [("tenant_id", ASCENDING), ("channel_type", ASCENDING), ("started_at", DESCENDING)]
    )
    await _tasks.create_index([("tenant_id", ASCENDING), ("id", ASCENDING)], unique=True)
    await _tasks.create_index(
        [("tenant_id", ASCENDING), ("conversation_id", ASCENDING), ("updated_at", DESCENDING)]
    )


async def create_turn(turn: Turn) -> Turn:
    await _turns.insert_one(turn_to_document(turn).model_dump(mode="python"))
    return turn


async def get_turn(tenant_id: UUID, turn_id: UUID) -> Turn | None:
    document = await _turns.find_one({"tenant_id": str(tenant_id), "id": str(turn_id)})
    return turn_from_document(document) if document else None


async def list_turns(
    tenant_id: UUID, conversation_id: str, limit: int = 50
) -> list[Turn]:
    cursor = _turns.find(
        {"tenant_id": str(tenant_id), "conversation_id": conversation_id}
    ).sort("started_at", DESCENDING).limit(limit)
    return [turn_from_document(document) async for document in cursor]


async def list_tenant_turns(
    tenant_id: UUID,
    *,
    limit: int = 50,
    before: tuple[datetime, UUID] | None = None,
    status: str | None = None,
    conversation_id: str | None = None,
    deployment_mode: str | None = None,
    channel_type: str | None = None,
    started_from: datetime | None = None,
    started_to: datetime | None = None,
) -> list[Turn]:
    """List runtime turns for tenant-scoped operational review."""
    query: dict[str, object] = {"tenant_id": str(tenant_id)}
    time_filter: dict[str, datetime] = {}
    if started_from is not None:
        time_filter["$gte"] = started_from
    if started_to is not None:
        time_filter["$lte"] = started_to
    if time_filter:
        query["started_at"] = time_filter
    if before is not None:
        before_at, before_id = before
        query["$or"] = [
            {"started_at": {"$lt": before_at}},
            {"started_at": before_at, "id": {"$lt": str(before_id)}},
        ]
    if status:
        query["status"] = status
    if conversation_id:
        query["conversation_id"] = conversation_id
    if deployment_mode:
        query["deployment_mode"] = deployment_mode
    if channel_type:
        query["channel_type"] = channel_type
    cursor = _turns.find(query).sort(
        [("started_at", DESCENDING), ("id", DESCENDING)]
    ).limit(limit)
    return [turn_from_document(document) async for document in cursor]


async def aggregate_quality_overview(tenant_id: UUID, cutoff: datetime) -> dict[str, int]:
    pipeline = [
        {"$match": {"tenant_id": str(tenant_id), "started_at": {"$gte": cutoff}}},
        {"$group": {
            "_id": None,
            "total": {"$sum": 1},
            "answered": {"$sum": {"$cond": [{"$eq": ["$status", TurnStatus.DONE.value]}, 1, 0]}},
            "handoff": {"$sum": {"$cond": [{"$eq": ["$status", TurnStatus.HANDOFF_PENDING.value]}, 1, 0]}},
            "clarification": {"$sum": {"$cond": [{"$eq": ["$status", TurnStatus.AWAITING_INFO.value]}, 1, 0]}},
            "failed": {"$sum": {"$cond": [{"$eq": ["$status", TurnStatus.FAILED.value]}, 1, 0]}},
        }},
    ]
    cursor = await _turns.aggregate(pipeline)
    rows = [row async for row in cursor]
    if not rows:
        return {"total": 0, "answered": 0, "handoff": 0, "clarification": 0, "failed": 0}
    return {key: int(rows[0].get(key, 0)) for key in (
        "total", "answered", "handoff", "clarification", "failed"
    )}


async def update_turn(turn_id: UUID, tenant_id: UUID, patch: TurnPatch) -> Turn | None:
    changes = patch.model_dump(exclude_unset=True, mode="json")
    changes["updated_at"] = _now()
    document = await _turns.find_one_and_update(
        {"id": str(turn_id), "tenant_id": str(tenant_id)},
        {"$set": changes},
        return_document=ReturnDocument.AFTER,
    )
    return turn_from_document(document) if document else None


async def create_task(task: Task) -> Task:
    await _tasks.insert_one(task_to_document(task).model_dump(mode="python"))
    return task


async def get_task(tenant_id: UUID, task_id: UUID) -> Task | None:
    document = await _tasks.find_one({"tenant_id": str(tenant_id), "id": str(task_id)})
    return task_from_document(document) if document else None


async def list_tasks(
    tenant_id: UUID, conversation_id: str, limit: int = 100
) -> list[Task]:
    cursor = _tasks.find(
        {"tenant_id": str(tenant_id), "conversation_id": conversation_id}
    ).sort("created_at", ASCENDING).limit(limit)
    return [task_from_document(document) async for document in cursor]


async def update_task(task_id: UUID, tenant_id: UUID, patch: TaskPatch) -> Task | None:
    changes = patch.model_dump(exclude_unset=True, mode="json")
    changes["updated_at"] = _now()
    document = await _tasks.find_one_and_update(
        {"id": str(task_id), "tenant_id": str(tenant_id)},
        {"$set": changes},
        return_document=ReturnDocument.AFTER,
    )
    return task_from_document(document) if document else None


async def list_open_tasks(tenant_id: UUID, conversation_id: str, limit: int = 50) -> list[Task]:
    cursor = _tasks.find(
        {
            "tenant_id": str(tenant_id),
            "conversation_id": conversation_id,
            "status": {"$nin": sorted(_TERMINAL_TASK_STATUSES)},
        }
    ).sort("updated_at", DESCENDING).limit(limit)
    return [task_from_document(document) async for document in cursor]


async def list_recent_entity_refs(
    tenant_id: UUID | str,
    conversation_id: str,
    limit: int = 25,
) -> list[dict[str, str]]:
    if not conversation_id:
        return []
    cursor = _tasks.find(
        {
            "tenant_id": str(tenant_id),
            "conversation_id": conversation_id,
            "result.entity_refs": {"$exists": True, "$ne": []},
        },
        {"result.entity_refs": 1},
    ).sort("updated_at", DESCENDING).limit(10)
    docs = [doc async for doc in cursor]
    by_id: dict[str, dict[str, str]] = {}
    # Iterate oldest-to-newest among recent tasks so newer labels win.
    for doc in reversed(docs):
        raw_refs = ((doc.get("result") or {}).get("entity_refs")) if isinstance(doc, dict) else None
        if not isinstance(raw_refs, list):
            continue
        for item in raw_refs:
            if isinstance(item, dict) and item.get("id") and item.get("label"):
                item_id = str(item["id"]).strip()[:128]
                item_label = str(item["label"]).strip()[:140]
                if item_id and item_label:
                    by_id[item_id] = {"label": item_label, "id": item_id}
    return list(by_id.values())[-limit:]


async def close() -> None:
    await _client.close()
