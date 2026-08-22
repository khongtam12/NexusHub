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

from pymongo import AsyncMongoClient
from pydantic import BaseModel

from app.config import settings

_client = AsyncMongoClient(settings.mongo_uri_trace)
_db = _client.get_default_database()
_handoffs = _db.get_collection("handoffs")
_citations = _db.get_collection("citations")


async def close() -> None:
    """Called from app.main's lifespan on shutdown, same reasoning as
    trace.py::close — client riêng, phải đóng riêng."""
    await _client.close()


class HandoffRecord(BaseModel):
    id: UUID
    turn_id: UUID
    conversation_id: str
    tenant_id: UUID
    query: str
    reason: str
    handoff_message_id: str | None = None
    created_at: datetime
    # Epic 3 (§3 tài liệu trên) -- job gap-detection đánh dấu true sau khi
    # xử lý (dù có sinh gợi ý hay không), tránh xử lý lại cùng 1 handoff mỗi
    # lần job chạy tay.
    processed: bool = False


class CitationRecord(BaseModel):
    id: UUID
    turn_id: UUID
    task_id: UUID
    tenant_id: UUID
    query: str
    chunk_id: UUID
    document_id: UUID
    verifier_verdict: str  # SUPPORTED | UNSUPPORTED | CONFLICTING | NOT_CHECKED
    task_status: str  # DONE | ESCALATED
    created_at: datetime


async def record_handoff(record: HandoffRecord) -> None:
    await _handoffs.insert_one(record.model_dump(mode="json"))


async def record_citation(record: CitationRecord) -> None:
    await _citations.insert_one(record.model_dump(mode="json"))


async def list_unprocessed_handoffs(tenant_id: UUID, limit: int = 200) -> list[HandoffRecord]:
    cursor = _handoffs.find({"tenant_id": str(tenant_id), "processed": False}).limit(limit)
    return [HandoffRecord.model_validate(doc) async for doc in cursor]


async def mark_handoff_processed(handoff_id: UUID) -> None:
    await _handoffs.update_one({"id": str(handoff_id)}, {"$set": {"processed": True}})


async def aggregate_citations_by_document(tenant_id: UUID) -> list[dict]:
    """Epic 4 (§4 tài liệu trên) -- gộp theo document_id, đếm theo verdict.
    Tính trực tiếp lúc gọi (aggregation pipeline), không cache/đồng bộ ngược
    sang knowledge-service."""
    pipeline = [
        {"$match": {"tenant_id": str(tenant_id)}},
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
                "supportedRatio": (row["supportedCount"] / total) if total else 0.0,
                "unsupportedCount": row["unsupportedCount"],
                "conflictingCount": row["conflictingCount"],
            }
        )
    return results
