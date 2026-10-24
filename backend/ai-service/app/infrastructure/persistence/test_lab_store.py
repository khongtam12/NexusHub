"""Persistent test evidence and Golden Question drafts for the Admin Test Lab."""

from __future__ import annotations

from datetime import datetime, timezone
from uuid import UUID, uuid4

from pymongo import AsyncMongoClient, DESCENDING, ReturnDocument

from app.config.settings import settings
from app.domain.evaluation.test_lab import (
    GoldenCase,
    GoldenCaseStatus,
    TestLabFeedback,
    TestLabResult,
    TestLabRunRecord,
    TestLabRunSpec,
)

_client = AsyncMongoClient(settings.mongo_uri_trace)
_db = _client.get_default_database()
_runs = _db.get_collection("test_lab_runs")
_goldens = _db.get_collection("golden_cases")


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


async def close() -> None:
    await _client.close()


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
    citations = run.result.citations
    record = GoldenCase(
        id=uuid4(), tenant_id=run.tenant_id, bot_version_id=run.bot_version_id, source_run_id=run.id,
        question=run.request.question, expected_behavior=run.result.outcome,
        expected_document_ids=list(dict.fromkeys(item.document_id for item in citations)),
        expected_chunk_ids=list(dict.fromkeys(item.chunk_id for item in citations)),
        status=GoldenCaseStatus.DRAFT, created_by=actor, created_at=_now(),
    )
    await _goldens.insert_one(record.model_dump(mode="json"))
    return record


async def approve_golden(tenant_id: UUID, bot_version_id: UUID, golden_id: UUID, actor: str) -> GoldenCase | None:
    document = await _goldens.find_one_and_update(
        {"id": str(golden_id), "tenant_id": str(tenant_id), "bot_version_id": str(bot_version_id), "status": "DRAFT"},
        {"$set": {"status": "APPROVED", "approved_by": actor, "approved_at": _now()}},
        return_document=ReturnDocument.AFTER,
    )
    return _golden_model(document) if document else None
