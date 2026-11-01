
from __future__ import annotations

from datetime import datetime, timedelta, timezone
from uuid import UUID, uuid4

from pymongo import ASCENDING, AsyncMongoClient, DESCENDING, ReturnDocument

from app.config.settings import settings
from app.domain.evaluation.test_lab import (
    GoldenCase,
    GoldenCaseCategory,
    GoldenCaseSeverity,
    GoldenCaseStatus,
    GoldenExpectedSource,
    TestLabFeedback,
    TestLabOutcome,
    TestLabResult,
    TestLabRunRecord,
    TestLabRunSpec,
    GoldenSuiteRun,
    GoldenSuiteRunStatus,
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
    await _goldens.create_index([
        ("tenant_id", ASCENDING), ("bot_version_id", ASCENDING),
        ("severity", ASCENDING), ("category", ASCENDING), ("created_at", DESCENDING),
    ])
    await _suite_runs.create_index([
        ("tenant_id", ASCENDING), ("bot_version_id", ASCENDING), ("created_at", DESCENDING),
    ])
    await _suite_runs.create_index([
        ("tenant_id", ASCENDING), ("bot_version_id", ASCENDING), ("status", ASCENDING),
    ])
    await _suite_runs.create_index([
        ("status", ASCENDING), ("lease_expires_at", ASCENDING),
        ("recovery_enqueued_at", ASCENDING),
    ])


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
    expected_sources = list({
        (
            item.logical_content_id or str(item.document_id),
            item.content_version_id,
            item.document_id,
            item.page_number,
            item.source_locator,
        ): GoldenExpectedSource(
            logical_content_id=item.logical_content_id or str(item.document_id),
            content_version_id=item.content_version_id,
            document_id=item.document_id,
            page_number=item.page_number,
            source_locator=item.source_locator,
        )
        for item in citations
    }.values())
    category = (
        GoldenCaseCategory.SAFETY if run.result.outcome is TestLabOutcome.BLOCKED
        else GoldenCaseCategory.HANDOFF if run.result.outcome is TestLabOutcome.HANDOFF
        else GoldenCaseCategory.IMAGE if run.result.media
        else GoldenCaseCategory.FAQ
    )
    record = GoldenCase(
        id=uuid4(), tenant_id=run.tenant_id, bot_version_id=run.bot_version_id, source_run_id=run.id,
        question=run.request.question, messages=run.request.messages,
        category=category, severity=GoldenCaseSeverity.QUALITY,
        expected_behavior=run.result.outcome,
        expected_sources=expected_sources,
        expected_media_asset_ids=list(dict.fromkeys(item.asset_id for item in run.result.media)),
        expected_document_ids=list(dict.fromkeys(item.document_id for item in citations)),
        expected_chunk_ids=list(dict.fromkeys(item.chunk_id for item in citations)),
        status=GoldenCaseStatus.DRAFT, created_by=actor, created_at=_now(),
    )
    await _goldens.insert_one(record.model_dump(mode="json", exclude_none=True))
    return record


async def create_golden_from_trace(
    *, tenant_id: UUID, bot_version_id: UUID, trace_id: UUID, question: str,
    expected_behavior, expected_document_ids: list[UUID], expected_chunk_ids: list[UUID],
    expected_sources: list[GoldenExpectedSource] | None = None,
    expected_media_asset_ids: list[str] | None = None,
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
        category=(
            GoldenCaseCategory.SAFETY if expected_behavior is TestLabOutcome.BLOCKED
            else GoldenCaseCategory.HANDOFF if expected_behavior is TestLabOutcome.HANDOFF
            else GoldenCaseCategory.IMAGE if expected_media_asset_ids
            else GoldenCaseCategory.FAQ
        ),
        severity=GoldenCaseSeverity.QUALITY,
        expected_behavior=expected_behavior,
        expected_sources=expected_sources or [],
        expected_media_asset_ids=expected_media_asset_ids or [],
        expected_document_ids=expected_document_ids,
        expected_chunk_ids=expected_chunk_ids,
        status=GoldenCaseStatus.DRAFT, created_by=actor, created_at=_now(),
    )
    await _goldens.insert_one(record.model_dump(mode="json", exclude_none=True))
    return record


async def update_golden_draft(
    tenant_id: UUID,
    bot_version_id: UUID,
    golden_id: UUID,
    category: GoldenCaseCategory,
    severity: GoldenCaseSeverity,
    actor: str,
) -> GoldenCase | None:
    document = await _goldens.find_one_and_update(
        {
            "id": str(golden_id),
            "tenant_id": str(tenant_id),
            "bot_version_id": str(bot_version_id),
            "status": GoldenCaseStatus.DRAFT.value,
        },
        {"$set": {
            "category": category.value,
            "severity": severity.value,
            "updated_by": actor,
            "updated_at": _now(),
        }},
        return_document=ReturnDocument.AFTER,
    )
    return _golden_model(document) if document else None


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


async def get_goldens_by_ids(
    tenant_id: UUID,
    bot_version_id: UUID,
    case_ids: list[UUID],
) -> list[GoldenCase]:
    if not case_ids:
        return []
    cursor = _goldens.find({
        "id": {"$in": [str(item) for item in case_ids]},
        "tenant_id": str(tenant_id),
        "bot_version_id": str(bot_version_id),
        "status": GoldenCaseStatus.APPROVED.value,
    })
    by_id: dict[UUID, GoldenCase] = {}
    async for document in cursor:
        item = _golden_model(document)
        by_id[item.id] = item
    return [by_id[item] for item in case_ids if item in by_id]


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


async def create_suite_run(run: GoldenSuiteRun) -> GoldenSuiteRun:
    await _suite_runs.insert_one(run.model_dump(mode="json"))
    return run


async def replace_suite_run(run: GoldenSuiteRun) -> GoldenSuiteRun:
    values = run.model_dump(mode="json")
    # A cancellation may arrive between the worker reading and checkpointing a
    # run. Never let an older in-memory `False` erase that durable request.
    if not run.cancel_requested:
        values.pop("cancel_requested", None)
    await _suite_runs.update_one(
        {"id": str(run.id), "tenant_id": str(run.tenant_id)},
        {"$set": values},
        upsert=False,
    )
    return run


async def save_suite_run(run: GoldenSuiteRun) -> GoldenSuiteRun:
    return await create_suite_run(run)


async def get_suite_run(tenant_id: UUID, bot_version_id: UUID, run_id: UUID) -> GoldenSuiteRun | None:
    document = await _suite_runs.find_one({
        "id": str(run_id),
        "tenant_id": str(tenant_id),
        "bot_version_id": str(bot_version_id),
    })
    return _suite_run_model(document) if document else None


async def claim_suite_run(
    tenant_id: UUID,
    bot_version_id: UUID,
    run_id: UUID,
    worker_id: str,
    lease_seconds: int,
) -> GoldenSuiteRun | None:
    now = _now()
    lease_expires_at = now + timedelta(seconds=lease_seconds)
    document = await _suite_runs.find_one_and_update(
        {
            "id": str(run_id),
            "tenant_id": str(tenant_id),
            "bot_version_id": str(bot_version_id),
            "cancel_requested": {"$ne": True},
            "$or": [
                {"status": GoldenSuiteRunStatus.PENDING.value},
                {
                    "status": GoldenSuiteRunStatus.RUNNING.value,
                    "lease_expires_at": {"$lt": now.isoformat()},
                },
                {
                    "status": GoldenSuiteRunStatus.RUNNING.value,
                    "lease_expires_at": None,
                },
            ],
        },
        {
            "$set": {
                "status": GoldenSuiteRunStatus.RUNNING.value,
                "worker_id": worker_id,
                "started_at": now.isoformat(),
                "heartbeat_at": now.isoformat(),
                "lease_expires_at": lease_expires_at.isoformat(),
            },
            "$inc": {"attempt": 1},
        },
        return_document=ReturnDocument.AFTER,
    )
    return _suite_run_model(document) if document else None


async def heartbeat_suite_run(run: GoldenSuiteRun, worker_id: str, lease_seconds: int) -> bool:
    now = _now()
    result = await _suite_runs.update_one(
        {
            "id": str(run.id),
            "tenant_id": str(run.tenant_id),
            "status": GoldenSuiteRunStatus.RUNNING.value,
            "worker_id": worker_id,
        },
        {"$set": {
            "heartbeat_at": now.isoformat(),
            "lease_expires_at": (now + timedelta(seconds=lease_seconds)).isoformat(),
        }},
    )
    return result.modified_count == 1


def _stale_status_clause(status: GoldenSuiteRunStatus, now: datetime) -> dict:
    now_iso = now.isoformat()
    pending_cutoff = (
        now - timedelta(seconds=settings.golden_suite_pending_stale_seconds)
    ).isoformat()
    if status is GoldenSuiteRunStatus.PENDING:
        return {
            "status": GoldenSuiteRunStatus.PENDING.value,
            "created_at": {"$lt": pending_cutoff},
        }
    if status is GoldenSuiteRunStatus.RUNNING:
        return {
            "status": GoldenSuiteRunStatus.RUNNING.value,
            "$or": [
                {"lease_expires_at": {"$lt": now_iso}},
                {
                    "lease_expires_at": None,
                    "started_at": {"$lt": pending_cutoff},
                },
            ],
        }
    return {"status": "__NOT_RECOVERABLE__"}


async def list_stale_suite_runs(limit: int) -> list[GoldenSuiteRun]:
    now = _now()
    retry_cutoff = (
        now - timedelta(seconds=settings.golden_suite_recovery_retry_seconds)
    ).isoformat()
    cursor = _suite_runs.find({
        "$and": [
            {"$or": [
                _stale_status_clause(GoldenSuiteRunStatus.PENDING, now),
                _stale_status_clause(GoldenSuiteRunStatus.RUNNING, now),
            ]},
            {"$or": [
                {"recovery_enqueued_at": {"$exists": False}},
                {"recovery_enqueued_at": {"$lt": retry_cutoff}},
            ]},
        ],
    }).sort("created_at", ASCENDING).limit(limit)
    return [_suite_run_model(document) async for document in cursor]


async def reserve_suite_recovery(run: GoldenSuiteRun) -> GoldenSuiteRun | None:
    now = _now()
    retry_cutoff = (
        now - timedelta(seconds=settings.golden_suite_recovery_retry_seconds)
    ).isoformat()
    document = await _suite_runs.find_one_and_update(
        {
            "id": str(run.id),
            "tenant_id": str(run.tenant_id),
            "bot_version_id": str(run.bot_version_id),
            "cancel_requested": {"$ne": True},
            **_stale_status_clause(run.status, now),
            "$and": [{"$or": [
                {"recovery_enqueued_at": {"$exists": False}},
                {"recovery_enqueued_at": {"$lt": retry_cutoff}},
            ]}],
        },
        {
            "$set": {"recovery_enqueued_at": now.isoformat()},
            "$inc": {"recovery_count": 1},
        },
        return_document=ReturnDocument.AFTER,
    )
    return _suite_run_model(document) if document else None


async def finish_stale_suite_run(
    run: GoldenSuiteRun,
    status: GoldenSuiteRunStatus,
    error: str | None,
) -> GoldenSuiteRun | None:
    if status not in {GoldenSuiteRunStatus.FAILED, GoldenSuiteRunStatus.CANCELLED}:
        raise ValueError("stale Golden Suite run must finish as FAILED or CANCELLED")
    document = await _suite_runs.find_one_and_update(
        {
            "id": str(run.id),
            "tenant_id": str(run.tenant_id),
            "bot_version_id": str(run.bot_version_id),
            **_stale_status_clause(run.status, _now()),
        },
        {"$set": {
            "status": status.value,
            "cancel_requested": run.cancel_requested,
            "error": error,
            "completed_at": _now().isoformat(),
        }},
        return_document=ReturnDocument.AFTER,
    )
    return _suite_run_model(document) if document else None


async def request_suite_cancel(
    tenant_id: UUID, bot_version_id: UUID, run_id: UUID
) -> GoldenSuiteRun | None:
    identity = {
        "id": str(run_id),
        "tenant_id": str(tenant_id),
        "bot_version_id": str(bot_version_id),
    }
    document = await _suite_runs.find_one_and_update(
        {
            **identity,
            "status": GoldenSuiteRunStatus.PENDING.value,
        },
        {"$set": {
            "cancel_requested": True,
            "status": GoldenSuiteRunStatus.CANCELLED.value,
            "completed_at": _now().isoformat(),
        }},
        return_document=ReturnDocument.AFTER,
    )
    if document is None:
        document = await _suite_runs.find_one_and_update(
            {**identity, "status": GoldenSuiteRunStatus.RUNNING.value},
            {"$set": {"cancel_requested": True}},
            return_document=ReturnDocument.AFTER,
        )
    return _suite_run_model(document) if document else None


async def latest_suite_run(tenant_id: UUID, bot_version_id: UUID) -> GoldenSuiteRun | None:
    document = await _suite_runs.find_one(
        {"tenant_id": str(tenant_id), "bot_version_id": str(bot_version_id)},
        sort=[("created_at", DESCENDING)],
    )
    return _suite_run_model(document) if document else None
