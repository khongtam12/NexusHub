"""Persistence tối thiểu cho Epic 3/4 của Knowledge Hub —
knowledge-epic34-ai-persistence-plan-v0.1.md §2. KHÔNG phải persistence đầy
đủ Turn/Task (đó là M3.2 của chính ai-service, tách biệt — xem §1 tài liệu
trên). Chỉ 2 collection append-only, ghi 1 lần lúc xảy ra sự kiện, cùng
MongoDB đã kết nối sẵn cho Trace (app/clients/trace.py) — không thêm hạ
tầng mới, đúng tinh thần đã áp dụng ở Epic 2 (không thêm DB cho KBDocument).

Dùng chung `_client`/database với trace.py nhưng client riêng (module riêng,
không import trace.py) để không tạo phụ thuộc chéo giữa 2 khái niệm không
liên quan (Trace = observability pipeline, đây = dữ liệu nghiệp vụ cho
Knowledge Hub) — cùng lý do trace.py tách khỏi các client khác.
"""

from __future__ import annotations

from datetime import datetime
from uuid import UUID

from pydantic import TypeAdapter
from pymongo import AsyncMongoClient

from app.config.settings import settings
from app.domain.analytics import CitationRecord, HandoffRecord

_client = AsyncMongoClient(settings.mongo_uri_trace)
_db = _client.get_default_database()
_handoffs = _db.get_collection("handoffs")
_citations = _db.get_collection("citations")
_DATETIME_JSON = TypeAdapter(datetime)


async def close() -> None:
    await _client.close()


async def record_handoff(record: HandoffRecord) -> None:
    await _handoffs.insert_one(record.model_dump(mode="json"))


async def record_citation(record: CitationRecord) -> None:
    await _citations.insert_one(record.model_dump(mode="json"))


async def list_unprocessed_handoffs(
    tenant_id: UUID, created_before: datetime | None = None, limit: int = 200
) -> list[HandoffRecord]:
    """Handoff chưa xử lý, cũ nhất trước. `created_before` lọc ngay ở Mongo
    để handoff vừa tạo (chưa kịp có nhân viên trả lời) không chiếm chỗ `limit`.
    `created_at` lưu dạng chuỗi ISO (model_dump mode="json") nên ngưỡng cũng
    được serialize bằng đúng adapter đó để so sánh chuỗi cho khớp định dạng."""
    query: dict = {"tenant_id": str(tenant_id), "processed": False}
    if created_before is not None:
        query["created_at"] = {"$lte": _DATETIME_JSON.dump_python(created_before, mode="json")}
    cursor = _handoffs.find(query).sort("created_at", 1).limit(limit)
    return [HandoffRecord.model_validate(doc) async for doc in cursor]


async def list_tenants_with_pending_handoffs(created_before: datetime) -> list[UUID]:
    tenant_ids = await _handoffs.distinct(
        "tenant_id",
        {"processed": False, "created_at": {"$lte": _DATETIME_JSON.dump_python(created_before, mode="json")}},
    )
    return [UUID(value) for value in tenant_ids]


async def mark_handoff_processed(handoff_id: UUID, gap_outcome: str) -> None:
    await _handoffs.update_one(
        {"id": str(handoff_id)}, {"$set": {"processed": True, "gap_outcome": gap_outcome}}
    )


async def record_handoff_failure(handoff_id: UUID, error: str, give_up: bool) -> None:
    fields: dict = {"last_error": error}
    if give_up:
        fields.update(processed=True, gap_outcome="FAILED")
    await _handoffs.update_one({"id": str(handoff_id)}, {"$inc": {"attempts": 1}, "$set": fields})


def _since_filter(since: datetime | None) -> dict:
    """`created_at` lưu dạng chuỗi ISO (model_dump mode="json") nên ngưỡng
    được serialize bằng cùng adapter để so sánh chuỗi khớp định dạng."""
    if since is None:
        return {}
    return {"created_at": {"$gte": _DATETIME_JSON.dump_python(since, mode="json")}}


# Bản ghi trước khi có trường `source` đều là của Fin.
_IS_COPILOT = {"$eq": ["$source", "COPILOT"]}
_FIN_ONLY = {"source": {"$ne": "COPILOT"}}


async def aggregate_citations_by_document(tenant_id: UUID, since: datetime | None = None) -> list[dict]:
    pipeline = [
        {"$match": {"tenant_id": str(tenant_id), **_since_filter(since)}},
        {
            "$group": {
                "_id": "$document_id",
                "totalCitations": {"$sum": 1},
                "supportedCount": {
                    "$sum": {"$cond": [{"$eq": ["$verifier_verdict", "SUPPORTED"]}, 1, 0]}
                },
                "unsupportedCount": {
                    "$sum": {"$cond": [{"$eq": ["$verifier_verdict", "UNSUPPORTED"]}, 1, 0]}
                },
                "conflictingCount": {
                    "$sum": {"$cond": [{"$eq": ["$verifier_verdict", "CONFLICTING"]}, 1, 0]}
                },
                "copilotCount": {"$sum": {"$cond": [_IS_COPILOT, 1, 0]}},
            }
        },
    ]
    results = []
    cursor = await _citations.aggregate(pipeline)
    async for row in cursor:
        total = row["totalCitations"]
        results.append(
            {
                "documentId": row["_id"],
                "totalCitations": total,
                "finCitations": total - row["copilotCount"],
                "copilotCitations": row["copilotCount"],
                "supportedRatio": (row["supportedCount"] / total) if total else 0.0,
                "unsupportedCount": row["unsupportedCount"],
                "conflictingCount": row["conflictingCount"],
            }
        )
    return results


async def count_handoffs(tenant_id: UUID, since: datetime | None = None) -> int:
    return await _handoffs.count_documents({"tenant_id": str(tenant_id), **_since_filter(since)})


async def _count_distinct(match: dict, field: str) -> int:
    cursor = await _citations.aggregate([
        {"$match": match},
        {"$group": {"_id": f"${field}"}},
        {"$count": "n"},
    ])
    async for row in cursor:
        return row["n"]
    return 0


async def count_fin_answered_turns(tenant_id: UUID, since: datetime | None = None) -> int:
    """Số turn Fin trả lời xong (task DONE) có trích dẫn kho tri thức."""
    return await _count_distinct(
        {"tenant_id": str(tenant_id), "task_status": "DONE", **_FIN_ONLY, **_since_filter(since)},
        "turn_id",
    )


async def count_copilot_suggestions(tenant_id: UUID, since: datetime | None = None) -> int:
    return await _count_distinct(
        {"tenant_id": str(tenant_id), "source": "COPILOT", **_since_filter(since)},
        "task_id",
    )
