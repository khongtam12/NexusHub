"""Durable multi-turn state for Fin AI turns and routed tasks."""

from __future__ import annotations

from datetime import datetime, timezone
from uuid import UUID

from pymongo import ASCENDING, DESCENDING, AsyncMongoClient, ReturnDocument

from app.config.settings import settings
from app.domain.models.entities import Task, TaskStatus, Turn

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


def _model(model_type, document: dict | None):
    if document is None:
        return None
    payload = dict(document)
    payload.pop("_id", None)
    return model_type.model_validate(payload)


async def ensure_indexes() -> None:
    await _turns.create_index([("tenant_id", ASCENDING), ("id", ASCENDING)], unique=True)
    await _turns.create_index(
        [("tenant_id", ASCENDING), ("conversation_id", ASCENDING), ("started_at", DESCENDING)]
    )
    await _tasks.create_index([("tenant_id", ASCENDING), ("id", ASCENDING)], unique=True)
    await _tasks.create_index(
        [("tenant_id", ASCENDING), ("conversation_id", ASCENDING), ("updated_at", DESCENDING)]
    )


async def create_turn(turn: Turn) -> Turn:
    await _turns.insert_one(turn.model_dump(mode="json"))
    return turn


async def get_turn(tenant_id: UUID, turn_id: UUID) -> Turn | None:
    return _model(
        Turn,
        await _turns.find_one({"tenant_id": str(tenant_id), "id": str(turn_id)}),
    )


async def list_turns(
    tenant_id: UUID, conversation_id: str, limit: int = 50
) -> list[Turn]:
    cursor = _turns.find(
        {"tenant_id": str(tenant_id), "conversation_id": conversation_id}
    ).sort("started_at", DESCENDING).limit(limit)
    return [_model(Turn, document) async for document in cursor]


async def update_turn(turn_id: UUID, tenant_id: UUID, **changes) -> Turn | None:
    changes["updated_at"] = _now()
    document = await _turns.find_one_and_update(
        {"id": str(turn_id), "tenant_id": str(tenant_id)},
        {"$set": changes},
        return_document=ReturnDocument.AFTER,
    )
    return _model(Turn, document)


async def create_task(task: Task) -> Task:
    await _tasks.insert_one(task.model_dump(mode="json"))
    return task


async def get_task(tenant_id: UUID, task_id: UUID) -> Task | None:
    return _model(
        Task,
        await _tasks.find_one({"tenant_id": str(tenant_id), "id": str(task_id)}),
    )


async def list_tasks(
    tenant_id: UUID, conversation_id: str, limit: int = 100
) -> list[Task]:
    cursor = _tasks.find(
        {"tenant_id": str(tenant_id), "conversation_id": conversation_id}
    ).sort("created_at", ASCENDING).limit(limit)
    return [_model(Task, document) async for document in cursor]


async def update_task(task_id: UUID, tenant_id: UUID, **changes) -> Task | None:
    changes["updated_at"] = _now()
    document = await _tasks.find_one_and_update(
        {"id": str(task_id), "tenant_id": str(tenant_id)},
        {"$set": changes},
        return_document=ReturnDocument.AFTER,
    )
    return _model(Task, document)


async def list_open_tasks(tenant_id: UUID, conversation_id: str, limit: int = 50) -> list[Task]:
    cursor = _tasks.find(
        {
            "tenant_id": str(tenant_id),
            "conversation_id": conversation_id,
            "status": {"$nin": sorted(_TERMINAL_TASK_STATUSES)},
        }
    ).sort("updated_at", DESCENDING).limit(limit)
    return [_model(Task, document) async for document in cursor]


async def close() -> None:
    await _client.close()
