from __future__ import annotations

from datetime import datetime, timezone
from uuid import UUID

from datetime import datetime

from pymongo import ASCENDING, DESCENDING, AsyncMongoClient, ReturnDocument

from app.config.settings import settings
from app.domain.observability.quality import QualityReview, QualityReviewVerdict

_client = AsyncMongoClient(settings.mongo_uri_trace)
_collection = _client.get_default_database().get_collection("quality_reviews")


async def ensure_indexes() -> None:
    await _collection.create_index(
        [("tenant_id", ASCENDING), ("trace_id", ASCENDING)], unique=True
    )
    await _collection.create_index(
        [("tenant_id", ASCENDING), ("verdict", ASCENDING), ("reviewed_at", DESCENDING)]
    )


async def close() -> None:
    await _client.close()


def _model(document: dict | None) -> QualityReview | None:
    if not document:
        return None
    payload = dict(document)
    payload.pop("_id", None)
    return QualityReview.model_validate(payload)


async def get(tenant_id: UUID, trace_id: UUID) -> QualityReview | None:
    return _model(await _collection.find_one({
        "tenant_id": str(tenant_id), "trace_id": str(trace_id)
    }))


async def count_flagged(tenant_id: UUID, reviewed_from: datetime | None = None) -> int:
    query: dict[str, object] = {
        "tenant_id": str(tenant_id),
        "verdict": {"$in": [
            QualityReviewVerdict.INCORRECT.value,
            QualityReviewVerdict.NEEDS_REVIEW.value,
        ]},
    }
    if reviewed_from is not None:
        query["reviewed_at"] = {"$gte": reviewed_from}
    return await _collection.count_documents(query)


async def upsert(
    tenant_id: UUID,
    trace_id: UUID,
    verdict: QualityReviewVerdict,
    note: str | None,
    actor: str,
) -> QualityReview:
    document = await _collection.find_one_and_update(
        {"tenant_id": str(tenant_id), "trace_id": str(trace_id)},
        {"$set": {
            "tenant_id": str(tenant_id), "trace_id": str(trace_id),
            "verdict": verdict.value, "note": note, "reviewed_by": actor,
            "reviewed_at": datetime.now(timezone.utc),
        }},
        upsert=True,
        return_document=ReturnDocument.AFTER,
    )
    review = _model(document)
    assert review is not None
    return review


async def attach_golden_case(
    tenant_id: UUID, trace_id: UUID, golden_case_id: UUID
) -> QualityReview | None:
    return _model(await _collection.find_one_and_update(
        {"tenant_id": str(tenant_id), "trace_id": str(trace_id)},
        {"$set": {"golden_case_id": str(golden_case_id)}},
        return_document=ReturnDocument.AFTER,
    ))
