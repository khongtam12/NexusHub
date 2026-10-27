"""Persistent test evidence and Golden Question drafts for the Admin Test Lab."""

from __future__ import annotations

from datetime import datetime, timezone
from uuid import UUID, uuid4

from pymongo import ASCENDING, AsyncMongoClient, DESCENDING, ReturnDocument

from app.config.settings import settings
from app.domain.evaluation.test_lab import (
    GoldenCase,
    GoldenCaseStatus,
    TestLabFeedback,
    TestLabResult,
    TestLabRunRecord,
    TestLabRunSpec,
    GoldenSuiteRun,
)

_client = AsyncMongoClient(settings.mongo_uri_trace)
_db = _client.get_default_database()
_runs = _db.get_collection("test_lab_runs")
_goldens = _db.get_collection("golden_cases")
_suite_runs = _db.get_collection("golden_suite_runs")


def _now() -> datetime:
    return datetime.now(timezone.utc)


def _run_model(document: dict) -> TestLabRunRecord:
    payload = dict(document)
    payload.pop("_id", None)
    return TestLabRunRecord.model_validate(payload)


def _golden_model(document: dict) -> GoldenCase:
    payload = dict(document)
    payload.pop("_id", None)
    return GoldenCase.model_validate(payload)


def _suite_run_model(document: dict) -> GoldenSuiteRun:
    payload = dict(document)
    payload.pop("_id", None)
    return GoldenSuiteRun.model_validate(payload)


async def close() -> None:
    await _client.close()


async def ensure_indexes() -> None:
    await _runs.create_index([("tenant_id", ASCENDING), ("created_at", DESCENDING)])
    await _goldens.create_index(
        [("tenant_id", ASCENDING), ("source_run_id", ASCENDING)],
        partialFilterExpression={"source_run_id": {"$type": "string"}},
    )
    await _suite_runs.create_index(
        [("tenant_id", ASCENDING), ("bot_version_id", ASCENDING), ("created_at", DESCENDING)]
    )
    await _goldens.create_index(
        [("tenant_id", ASCENDING), ("source_trace_id", ASCENDING)],
        unique=True,
        partialFilterExpression={"source_trace_id": {"$type": "string"}},
    )


async def create_run(tenant_id: UUID, bot_version_id: UUID, actor: str, request: TestLabRunSpec, result: TestLabResult) -> TestLabRunRecord:
    record = TestLabRunRecord(id=uuid4(), tenant_id=tenant_id, bot_version_id=bot_version_id, created_by=actor, created_at=_now(), request=request, result=result)
    await _runs.insert_one(record.model_dump(mode="json"))
    return record


async def get_run(tenant_id: UUID, bot_version_id: UUID, run_id: UUID) -> TestLabRunRecord | None:
    document = await _runs.find_one({"id": str(run_id), "tenant_id": str(tenant_id), "bot_version_id": str(bot_version_id)})
    return _run_model(document) if document else None


async def list_runs(tenant_id: UUID, bot_version_id: UUID, limit: int = 50) -> list[TestLabRunRecord]:
    cursor = _runs.find({"tenant_id": str(tenant_id), "bot_version_id": str(bot_version_id)}).sort("created_at", DESCENDING).limit(limit)
    return [_run_model(item) async for item in cursor]


async def set_feedback(tenant_id: UUID, bot_version_id: UUID, run_id: UUID, feedback: TestLabFeedback, note: str | None, actor: str) -> TestLabRunRecord | None:
    document = await _runs.find_one_and_update(
        {"id": str(run_id), "tenant_id": str(tenant_id), "bot_version_id": str(bot_version_id)},
        {"$set": {"feedback": feedback.value, "feedback_note": note, "feedback_by": actor, "feedback_at": _now()}},
        return_document=ReturnDocument.AFTER,
    )
    return _run_model(document) if document else None


async def create_golden_from_run(run: TestLabRunRecord, actor: str) -> GoldenCase:
    existing = await _goldens.find_one({
        "tenant_id": str(run.tenant_id), "source_run_id": str(run.id)
    })
    if existing:
        return _golden_model(existing)
    citations = run.result.citations
    record = GoldenCase(
        id=uuid4(), tenant_id=run.tenant_id, bot_version_id=run.bot_version_id, source_run_id=run.id,
        question=run.request.question, expected_behavior=run.result.outcome,
        expected_document_ids=list(dict.fromkeys(item.document_id for item in citations)),
        expected_chunk_ids=list(dict.fromkeys(item.chunk_id for item in citations)),
        status=GoldenCaseStatus.DRAFT, created_by=actor, created_at=_now(),
    )
    await _goldens.insert_one(record.model_dump(mode="json", exclude_none=True))
    return record


async def create_golden_from_trace(
    *, tenant_id: UUID, bot_version_id: UUID, trace_id: UUID, question: str,
    expected_behavior, expected_document_ids: list[UUID], expected_chunk_ids: list[UUID],
    actor: str,
) -> GoldenCase:
    existing = await _goldens.find_one({
        "tenant_id": str(tenant_id), "source_trace_id": str(trace_id)
    })
    if existing:
        return _golden_model(existing)
    record = GoldenCase(
        id=uuid4(), tenant_id=tenant_id, bot_version_id=bot_version_id,
        source_trace_id=trace_id, question=question,
        expected_behavior=expected_behavior,
        expected_document_ids=expected_document_ids,
        expected_chunk_ids=expected_chunk_ids,
        status=GoldenCaseStatus.DRAFT, created_by=actor, created_at=_now(),
    )
    await _goldens.insert_one(record.model_dump(mode="json", exclude_none=True))
    return record


async def approve_golden(tenant_id: UUID, bot_version_id: UUID, golden_id: UUID, actor: str) -> GoldenCase | None:
    document = await _goldens.find_one_and_update(
        {"id": str(golden_id), "tenant_id": str(tenant_id), "bot_version_id": str(bot_version_id), "status": "DRAFT"},
        {"$set": {"status": "APPROVED", "approved_by": actor, "approved_at": _now()}},
        return_document=ReturnDocument.AFTER,
    )
    return _golden_model(document) if document else None


async def list_goldens(
    tenant_id: UUID,
    bot_version_id: UUID,
    *,
    limit: int = 25,
    before: datetime | None = None,
    status: GoldenCaseStatus | None = None,
) -> list[GoldenCase]:
    query: dict[str, object] = {
        "tenant_id": str(tenant_id), "bot_version_id": str(bot_version_id)
    }
    if before is not None:
        query["created_at"] = {"$lt": before}
    if status is not None:
        query["status"] = status.value
    cursor = _goldens.find(query).sort("created_at", DESCENDING).limit(limit)
    return [_golden_model(item) async for item in cursor]


async def golden_summary(tenant_id: UUID, bot_version_id: UUID) -> dict[str, int]:
    cursor = await _goldens.aggregate([
        {"$match": {"tenant_id": str(tenant_id), "bot_version_id": str(bot_version_id)}},
        {"$group": {"_id": "$status", "count": {"$sum": 1}}},
    ])
    rows = await cursor.to_list(length=10)
    counts = {str(row["_id"]): int(row["count"]) for row in rows}
    return {
        "draft": counts.get(GoldenCaseStatus.DRAFT.value, 0),
        "approved": counts.get(GoldenCaseStatus.APPROVED.value, 0),
    }


async def save_suite_run(run: GoldenSuiteRun) -> GoldenSuiteRun:
    await _suite_runs.insert_one(run.model_dump(mode="json"))
    return run


async def latest_suite_run(tenant_id: UUID, bot_version_id: UUID) -> GoldenSuiteRun | None:
    document = await _suite_runs.find_one(
        {"tenant_id": str(tenant_id), "bot_version_id": str(bot_version_id)},
        sort=[("created_at", DESCENDING)],
    )
    return _suite_run_model(document) if document else None
