"""Khoá theo tenant và lịch sử chạy của job phát hiện gap
(docs/knowledge-completion-plan.md, giai đoạn 2).

Khoá nằm trong Mongo (không phải asyncio.Lock) để nhiều replica ai-service
không quét cùng một tenant song song. Khoá có hạn (`locked_until`) nên một
replica chết giữa chừng không giữ khoá mãi.
"""

from __future__ import annotations

from datetime import datetime, timedelta
from uuid import UUID

from pymongo import ASCENDING, DESCENDING, AsyncMongoClient
from pymongo.errors import DuplicateKeyError

from app.config.settings import settings
from app.domain.analytics import GapDetectionRun

_client = AsyncMongoClient(settings.mongo_uri_trace, tz_aware=True)
_db = _client.get_default_database()
_locks = _db.get_collection("gap_detection_locks")
_runs = _db.get_collection("gap_detection_runs")


async def ensure_indexes() -> None:
    await _runs.create_index([("tenant_id", ASCENDING), ("started_at", DESCENDING)])


async def close() -> None:
    await _client.close()


async def try_acquire_lock(tenant_id: UUID, owner: str, now: datetime, ttl: timedelta) -> bool:
    """Lấy khoá nếu chưa ai giữ hoặc khoá cũ đã hết hạn. Khi khoá còn hiệu
    lực, filter không khớp nên upsert cố insert `_id` trùng → DuplicateKeyError."""
    try:
        await _locks.update_one(
            {"_id": str(tenant_id), "locked_until": {"$lt": now}},
            {"$set": {"owner": owner, "locked_until": now + ttl}},
            upsert=True,
        )
        return True
    except DuplicateKeyError:
        return False


async def release_lock(tenant_id: UUID, owner: str) -> None:
    await _locks.delete_one({"_id": str(tenant_id), "owner": owner})


async def insert_run(run: GapDetectionRun) -> None:
    await _runs.insert_one(_document(run))


async def save_run(run: GapDetectionRun) -> None:
    await _runs.replace_one({"_id": str(run.id)}, _document(run))


async def latest_run(tenant_id: UUID) -> GapDetectionRun | None:
    document = await _runs.find_one({"tenant_id": str(tenant_id)}, sort=[("started_at", DESCENDING)])
    if not document:
        return None
    document.pop("_id", None)
    return GapDetectionRun.model_validate(document)


def _document(run: GapDetectionRun) -> dict:
    # mode="python" giữ datetime là BSON date để sort/so sánh đúng.
    document = run.model_dump(mode="python")
    document["id"] = str(run.id)
    document["tenant_id"] = str(run.tenant_id)
    document["_id"] = document["id"]
    return document
