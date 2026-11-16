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
# Centroid embedding của từng gợi ý (id phía knowledge-service) để so trùng
# mà không phải embed lại câu hỏi mẫu mỗi lần chạy.
_vectors = _db.get_collection("gap_suggestion_vectors")


async def ensure_indexes() -> None:
    await _runs.create_index([("tenant_id", ASCENDING), ("started_at", DESCENDING)])
    await _vectors.create_index([("tenant_id", ASCENDING)])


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


async def get_suggestion_vectors(tenant_id: UUID, suggestion_ids: list[str]) -> dict[str, dict]:
    """{suggestion_id: {"vector": [...], "question_count": n}} cho các id có sẵn."""
    cursor = _vectors.find({"tenant_id": str(tenant_id), "_id": {"$in": suggestion_ids}})
    return {
        document["_id"]: {"vector": document["vector"], "question_count": document["question_count"]}
        async for document in cursor
    }


async def save_suggestion_vector(
    tenant_id: UUID, suggestion_id: str, vector: list[float], question_count: int
) -> None:
    await _vectors.replace_one(
        {"_id": suggestion_id},
        {"_id": suggestion_id, "tenant_id": str(tenant_id), "vector": vector, "question_count": question_count},
        upsert=True,
    )


def _document(run: GapDetectionRun) -> dict:
    # mode="python" giữ datetime là BSON date để sort/so sánh đúng.
    document = run.model_dump(mode="python")
    document["id"] = str(run.id)
    document["tenant_id"] = str(run.tenant_id)
    document["_id"] = document["id"]
    return document
