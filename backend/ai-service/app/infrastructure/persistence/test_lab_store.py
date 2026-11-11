
from __future__ import annotations

from datetime import datetime, timedelta, timezone
from typing import Any
from uuid import UUID, uuid4

from pymongo import ASCENDING, AsyncMongoClient, DESCENDING, ReturnDocument

from app.config.settings import settings
from app.domain.evaluation.test_lab import (
    GoldenCase,
    GoldenCaseCategory,
    GoldenCaseSeverity,
    GoldenCaseStatus,
    GoldenPolicyExpectation,
    GoldenJudgeReview,
    HumanJudgeDecision,
    JudgeDisagreementReason,
    JudgeEvaluationStatus,
    JudgeEnforcementAudit,
    JudgeEnforcementConfig,
    JudgeGateMode,
    JudgeProfileSnapshot,
    JudgeReviewVerdict,
    PolicyAssertionAction,
    GoldenExpectedSource,
    GoldenSourceRequirement,
    GoldenSourceVersionMode,
    GoldenSuiteBaseline,
    GoldenSuiteBaselineAudit,
    TestLabFeedback,
    TestLabOutcome,
    TestLabResult,
    TestLabRunRecord,
    TestLabRunSpec,
    GoldenSuiteRun,
    GoldenSuiteRunStatus,
)
from app.infrastructure.persistence.versioning import GoldenCaseLifecycleConflictError

_client = AsyncMongoClient(settings.mongo_uri_trace)
_db = _client.get_default_database()
_runs = _db.get_collection("test_lab_runs")
_goldens = _db.get_collection("golden_cases")
_suite_runs = _db.get_collection("golden_suite_runs")
_suite_baselines = _db.get_collection("golden_suite_baselines")
_suite_baseline_audit = _db.get_collection("golden_suite_baseline_audit")
_golden_audit = _db.get_collection("golden_case_audit")
_judge_reviews = _db.get_collection("golden_judge_reviews")
_judge_review_audit = _db.get_collection("golden_judge_review_audit")
_judge_enforcement_configs = _db.get_collection("judge_enforcement_configs")
_judge_enforcement_audit = _db.get_collection("judge_enforcement_audit")


class JudgeReviewNotAllowedError(RuntimeError):
    pass


def _resolve_human_review(
    judge_status: JudgeEvaluationStatus,
    human_decision: HumanJudgeDecision | None,
    legacy_verdict: JudgeReviewVerdict | None,
    disagreement_reason: JudgeDisagreementReason | None,
) -> tuple[
    HumanJudgeDecision, JudgeReviewVerdict | None, bool | None,
    JudgeDisagreementReason | None,
]:
    judge_passed = judge_status is JudgeEvaluationStatus.PASSED
    if human_decision is None:
        if legacy_verdict is None:
            raise JudgeReviewNotAllowedError("A human decision is required")
        human_decision = (
            HumanJudgeDecision.PASS
            if (legacy_verdict is JudgeReviewVerdict.AGREE) == judge_passed
            else HumanJudgeDecision.FAIL
        )
    if human_decision is HumanJudgeDecision.UNSURE:
        return human_decision, None, None, None

    agreed = (human_decision is HumanJudgeDecision.PASS) == judge_passed
    verdict = JudgeReviewVerdict.AGREE if agreed else JudgeReviewVerdict.DISAGREE
    reason = None
    if not agreed:
        reason = disagreement_reason or (
            JudgeDisagreementReason.FALSE_PASS
            if judge_passed else JudgeDisagreementReason.FALSE_FAIL
        )
    return human_decision, verdict, agreed, reason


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


def _suite_baseline_model(document: dict) -> GoldenSuiteBaseline:
    payload = dict(document)
    payload.pop("_id", None)
    return GoldenSuiteBaseline.model_validate(payload)


def _suite_baseline_audit_model(document: dict) -> GoldenSuiteBaselineAudit:
    payload = dict(document)
    payload.pop("_id", None)
    return GoldenSuiteBaselineAudit.model_validate(payload)


def _judge_enforcement_config_model(document: dict) -> JudgeEnforcementConfig:
    payload = dict(document)
    payload.pop("_id", None)
    return JudgeEnforcementConfig.model_validate(payload)


def _judge_enforcement_audit_model(document: dict) -> JudgeEnforcementAudit:
    payload = dict(document)
    payload.pop("_id", None)
    return JudgeEnforcementAudit.model_validate(payload)


def _policy_expectation_from_result(result: TestLabResult) -> GoldenPolicyExpectation | None:
    decision = next(
        (
            item for item in reversed(result.policy_decisions)
            if item.action is not PolicyAssertionAction.ALLOW or item.matched_rule_code
        ),
        None,
    )
    if decision is None:
        return None
    return GoldenPolicyExpectation(
        stage=decision.stage,
        action=decision.action,
        required_rule_codes=[decision.matched_rule_code] if decision.matched_rule_code else [],
        answer_allowed=result.outcome is TestLabOutcome.ANSWER,
        handoff_required=result.outcome is TestLabOutcome.HANDOFF,
    )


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
    await _suite_baselines.create_index(
        [("tenant_id", ASCENDING), ("bot_version_id", ASCENDING)],
        unique=True,
    )
    await _suite_baseline_audit.create_index(
        [("tenant_id", ASCENDING), ("bot_version_id", ASCENDING), ("changed_at", DESCENDING)]
    )
    await _golden_audit.create_index(
        [("tenant_id", ASCENDING), ("golden_case_id", ASCENDING), ("created_at", DESCENDING)]
    )
    await _judge_reviews.create_index(
        [("tenant_id", ASCENDING), ("bot_version_id", ASCENDING),
         ("run_id", ASCENDING), ("golden_case_id", ASCENDING)],
        unique=True,
    )
    await _judge_reviews.create_index(
        [("tenant_id", ASCENDING), ("reviewed_at", DESCENDING)]
    )
    await _judge_reviews.create_index([
        ("tenant_id", ASCENDING), ("bot_version_id", ASCENDING),
        ("judge_profile_fingerprint", ASCENDING), ("reviewed_at", DESCENDING),
    ])
    await _judge_review_audit.create_index([
        ("tenant_id", ASCENDING), ("bot_version_id", ASCENDING),
        ("run_id", ASCENDING), ("golden_case_id", ASCENDING),
        ("changed_at", DESCENDING),
    ])
    await _judge_enforcement_configs.create_index(
        [("tenant_id", ASCENDING), ("bot_version_id", ASCENDING)],
        unique=True,
    )
    await _judge_enforcement_audit.create_index([
        ("tenant_id", ASCENDING), ("bot_version_id", ASCENDING),
        ("changed_at", DESCENDING),
    ])


async def save_judge_review(
    *, tenant_id: UUID, bot_version_id: UUID, run_id: UUID,
    golden_case_id: UUID, human_decision: HumanJudgeDecision | None,
    verdict: JudgeReviewVerdict | None, disagreement_reason: JudgeDisagreementReason | None,
    note: str | None, actor: str,
) -> GoldenJudgeReview | None:
    document = await _suite_runs.find_one({
        "id": str(run_id), "tenant_id": str(tenant_id),
        "bot_version_id": str(bot_version_id),
        "results.golden_case_id": str(golden_case_id),
    })
    if document is None:
        return None
    run = _suite_run_model(document)
    evaluation = next(
        (item for item in run.results if item.golden_case_id == golden_case_id), None,
    )
    if evaluation is None:
        return None
    judge = evaluation.judge
    if judge is None or judge.status not in {
        JudgeEvaluationStatus.PASSED, JudgeEvaluationStatus.FAILED,
    }:
        raise JudgeReviewNotAllowedError(
            "Only a completed PASSED or FAILED Judge result can be calibrated"
        )

    human_decision, derived_verdict, agreed, derived_reason = _resolve_human_review(
        judge.status, human_decision, verdict, disagreement_reason,
    )

    profile = judge.profile
    review = GoldenJudgeReview(
        verdict=derived_verdict,
        human_decision=human_decision,
        judge_decision=judge.status,
        agreed=agreed,
        disagreement_reason=derived_reason,
        note=note.strip() if note else None,
        judge_profile=profile,
        judge_profile_fingerprint=profile.route_fingerprint if profile else None,
        judge_prompt_version=(profile.prompt_version if profile else judge.prompt_version),
        judge_provider=(profile.provider if profile else judge.provider),
        judge_model=(profile.model if profile else judge.model),
        golden_case_category=evaluation.category,
        golden_case_severity=evaluation.severity,
        independent_from_generator=judge.independent_from_generator,
        reviewed_by=actor, reviewed_at=_now(),
    )
    identity = {
        "tenant_id": str(tenant_id), "bot_version_id": str(bot_version_id),
        "run_id": str(run_id), "golden_case_id": str(golden_case_id),
    }
    previous = await _judge_reviews.find_one(identity)
    await _judge_reviews.update_one(
        identity,
        {"$set": {**identity, **review.model_dump(mode="json")}},
        upsert=True,
    )
    await _judge_review_audit.insert_one({
        "id": str(uuid4()), **identity,
        "action": "CREATED" if previous is None else "UPDATED",
        "previous_review": (
            {key: value for key, value in previous.items() if key != "_id"}
            if previous else None
        ),
        "new_review": review.model_dump(mode="json"),
        "changed_by": actor,
        "changed_at": _now(),
    })
    await _suite_runs.update_one(
        {"id": str(run_id), "tenant_id": str(tenant_id),
         "bot_version_id": str(bot_version_id)},
        {"$set": {"results.$[item].judge_review": review.model_dump(mode="json")}},
        array_filters=[{"item.golden_case_id": str(golden_case_id)}],
    )
    return review


async def judge_calibration(
    tenant_id: UUID, bot_version_id: UUID, profile_fingerprint: str,
) -> dict:
    match = {
        "tenant_id": str(tenant_id),
        "bot_version_id": str(bot_version_id),
        "judge_profile_fingerprint": profile_fingerprint,
    }
    pipeline = [
        {"$match": match},
        {"$facet": {
            "summary": [{"$group": {
                "_id": None,
                "profile": {"$first": "$judge_profile"},
                "total_reviews": {"$sum": 1},
                "reviewed": {"$sum": {"$cond": [
                    {"$in": ["$human_decision", ["PASS", "FAIL"]]}, 1, 0,
                ]}},
                "agreed": {"$sum": {"$cond": [{"$eq": ["$agreed", True]}, 1, 0]}},
                "disagreed": {"$sum": {"$cond": [{"$eq": ["$agreed", False]}, 1, 0]}},
                "unsure": {"$sum": {"$cond": [
                    {"$eq": ["$human_decision", "UNSURE"]}, 1, 0,
                ]}},
                "false_passes": {"$sum": {"$cond": [
                    {"$eq": ["$disagreement_reason", "FALSE_PASS"]}, 1, 0,
                ]}},
                "false_fails": {"$sum": {"$cond": [
                    {"$eq": ["$disagreement_reason", "FALSE_FAIL"]}, 1, 0,
                ]}},
                "critical_reviewed": {"$sum": {"$cond": [{"$and": [
                    {"$eq": ["$golden_case_severity", "CRITICAL"]},
                    {"$in": ["$human_decision", ["PASS", "FAIL"]]},
                ]}, 1, 0]}},
                "critical_false_passes": {"$sum": {"$cond": [{"$and": [
                    {"$eq": ["$golden_case_severity", "CRITICAL"]},
                    {"$eq": ["$disagreement_reason", "FALSE_PASS"]},
                ]}, 1, 0]}},
                "independent_reviewed": {"$sum": {"$cond": [{"$and": [
                    {"$eq": ["$independent_from_generator", True]},
                    {"$in": ["$human_decision", ["PASS", "FAIL"]]},
                ]}, 1, 0]}},
            }}],
            "categories": [
                {"$match": {"human_decision": {"$in": ["PASS", "FAIL"]}}},
                {"$group": {"_id": "$golden_case_category", "count": {"$sum": 1}}},
            ],
        }},
    ]
    cursor = await _judge_reviews.aggregate(pipeline)
    rows = await cursor.to_list(length=1)
    facets = rows[0] if rows else {"summary": [], "categories": []}
    summary = facets.get("summary", [])
    row = summary[0] if summary else {}
    category_counts = {
        str(item["_id"]): int(item["count"])
        for item in facets.get("categories", []) if item.get("_id")
    }
    total_reviews = int(row.get("total_reviews", 0))
    reviewed = int(row.get("reviewed", 0))
    agreed = int(row.get("agreed", 0))
    disagreed = int(row.get("disagreed", 0))
    unsure = int(row.get("unsure", 0))
    false_passes = int(row.get("false_passes", 0))
    false_fails = int(row.get("false_fails", 0))
    critical_reviewed = int(row.get("critical_reviewed", 0))
    critical_false_passes = int(row.get("critical_false_passes", 0))
    independent_reviewed = int(row.get("independent_reviewed", 0))
    agreement_rate = agreed / reviewed if reviewed else 0.0
    required_categories = [
        item.strip().upper()
        for item in settings.judge_calibration_required_categories.split(",")
        if item.strip()
    ]
    reasons: list[str] = []
    if reviewed < settings.judge_calibration_min_reviews:
        reasons.append(
            f"At least {settings.judge_calibration_min_reviews} decisive reviews are required"
        )
    if agreement_rate < settings.judge_calibration_min_agreement:
        reasons.append(
            f"Agreement rate must be at least {settings.judge_calibration_min_agreement:.0%}"
        )
    if critical_reviewed < settings.judge_calibration_min_critical_reviews:
        reasons.append(
            "At least "
            f"{settings.judge_calibration_min_critical_reviews} critical reviews are required"
        )
    if critical_false_passes:
        reasons.append("Critical false-pass count must be zero")
    if independent_reviewed != reviewed:
        reasons.append("All decisive reviews must use a Judge route independent from Generator")
    missing_categories = [item for item in required_categories if not category_counts.get(item)]
    if missing_categories:
        reasons.append("Missing required categories: " + ", ".join(missing_categories))
    return {
        "profile": row.get("profile"),
        "total_reviews": total_reviews,
        "reviewed": reviewed,
        "agreed": agreed,
        "disagreed": disagreed,
        "unsure": unsure,
        "agreement_rate": agreement_rate,
        "false_passes": false_passes,
        "false_fails": false_fails,
        "critical_reviewed": critical_reviewed,
        "critical_false_passes": critical_false_passes,
        "independent_reviewed": independent_reviewed,
        "minimum_reviews": settings.judge_calibration_min_reviews,
        "minimum_critical_reviews": settings.judge_calibration_min_critical_reviews,
        "minimum_agreement_rate": settings.judge_calibration_min_agreement,
        "category_counts": category_counts,
        "required_categories": required_categories,
        "eligible_for_enforcement": not reasons,
        "ineligibility_reasons": reasons,
    }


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
        "tenant_id": str(run.tenant_id),
        "source_run_id": str(run.id),
        "status": {"$in": [GoldenCaseStatus.DRAFT.value, GoldenCaseStatus.APPROVED.value]},
    })
    if existing:
        return _golden_model(existing)
    previous = await _goldens.find_one(
        {"tenant_id": str(run.tenant_id), "source_run_id": str(run.id)},
        sort=[("created_at", DESCENDING)],
    )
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
            title=item.title,
            requirement=GoldenSourceRequirement.MUST_RETRIEVE,
            version_mode=GoldenSourceVersionMode.LATEST_PUBLISHED,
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
        expected_policy=_policy_expectation_from_result(run.result),
        reference_answer=run.result.answer or None,
        status=GoldenCaseStatus.DRAFT, created_by=actor, created_at=_now(),
        revision_of=UUID(str(previous["id"])) if previous else None,
    )
    await _goldens.insert_one(record.model_dump(mode="json", exclude_none=True))
    if previous:
        await _goldens.update_one(
            {"id": str(previous["id"]), "superseded_by": {"$in": [None, ""]}},
            {"$set": {"superseded_by": str(record.id)}},
        )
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
    expected_policy: GoldenPolicyExpectation | None,
    actor: str,
    expected_sources: list[GoldenExpectedSource] | None = None,
) -> GoldenCase | None:
    updates: dict[str, Any] = {
        "category": category.value,
        "severity": severity.value,
        "expected_policy": (
            expected_policy.model_dump(mode="json") if expected_policy else None
        ),
        "updated_by": actor,
        "updated_at": _now(),
    }
    if expected_sources is not None:
        updates["expected_sources"] = [
            source.model_dump(mode="json", exclude_none=True)
            for source in expected_sources
        ]
        updates["expected_document_ids"] = list(dict.fromkeys(
            str(source.document_id)
            for source in expected_sources
            if source.document_id is not None
        ))
    document = await _goldens.find_one_and_update(
        {
            "id": str(golden_id),
            "tenant_id": str(tenant_id),
            "bot_version_id": str(bot_version_id),
            "status": GoldenCaseStatus.DRAFT.value,
        },
        {"$set": updates},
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


async def _ensure_no_active_suite(tenant_id: UUID, bot_version_id: UUID) -> None:
    active = await _suite_runs.find_one({
        "tenant_id": str(tenant_id),
        "bot_version_id": str(bot_version_id),
        "status": {"$in": [
            GoldenSuiteRunStatus.PENDING.value,
            GoldenSuiteRunStatus.RUNNING.value,
        ]},
    }, projection={"id": 1})
    if active:
        raise GoldenCaseLifecycleConflictError(
            "Golden Cases cannot change while an evaluation suite is pending or running"
        )


async def _record_golden_status_audit(
    *, tenant_id: UUID, bot_version_id: UUID, golden_case_id: UUID,
    action: str, actor: str, reason: str, replacement_id: UUID | None = None,
) -> None:
    await _golden_audit.insert_one({
        "id": str(uuid4()),
        "tenant_id": str(tenant_id),
        "bot_version_id": str(bot_version_id),
        "golden_case_id": str(golden_case_id),
        "replacement_id": str(replacement_id) if replacement_id else None,
        "action": action,
        "actor": actor,
        "reason": reason,
        "created_at": _now(),
    })


async def return_golden_to_draft(
    tenant_id: UUID, bot_version_id: UUID, golden_id: UUID,
    actor: str, reason: str,
) -> GoldenCase | None:
    await _ensure_no_active_suite(tenant_id, bot_version_id)
    source = await _goldens.find_one({
        "id": str(golden_id), "tenant_id": str(tenant_id),
        "bot_version_id": str(bot_version_id),
        "status": GoldenCaseStatus.APPROVED.value,
    })
    if source is None:
        return None
    now = _now()
    new_id = uuid4()
    payload = dict(source)
    payload.pop("_id", None)
    payload.update({
        "id": str(new_id),
        "source_run_id": None,
        "source_trace_id": None,
        "status": GoldenCaseStatus.DRAFT.value,
        "created_by": actor,
        "created_at": now,
        "updated_by": actor,
        "updated_at": now,
        "approved_by": None,
        "approved_at": None,
        "revision_of": str(golden_id),
        "superseded_by": None,
        "status_reason": reason,
        "status_changed_by": actor,
        "status_changed_at": now,
    })
    await _goldens.insert_one(payload)
    result = await _goldens.update_one(
        {"id": str(golden_id), "status": GoldenCaseStatus.APPROVED.value},
        {"$set": {
            "status": GoldenCaseStatus.ARCHIVED.value,
            "superseded_by": str(new_id),
            "status_reason": reason,
            "status_changed_by": actor,
            "status_changed_at": now,
        }},
    )
    if result.modified_count != 1:
        await _goldens.delete_one({"id": str(new_id)})
        raise GoldenCaseLifecycleConflictError("Golden Case was changed by another user")
    await _record_golden_status_audit(
        tenant_id=tenant_id, bot_version_id=bot_version_id,
        golden_case_id=golden_id, replacement_id=new_id,
        action="RETURNED_TO_DRAFT", actor=actor, reason=reason,
    )
    return _golden_model(payload)


async def archive_golden(
    tenant_id: UUID, bot_version_id: UUID, golden_id: UUID,
    actor: str, reason: str,
) -> GoldenCase | None:
    await _ensure_no_active_suite(tenant_id, bot_version_id)
    now = _now()
    document = await _goldens.find_one_and_update(
        {
            "id": str(golden_id), "tenant_id": str(tenant_id),
            "bot_version_id": str(bot_version_id),
            "status": GoldenCaseStatus.APPROVED.value,
        },
        {"$set": {
            "status": GoldenCaseStatus.ARCHIVED.value,
            "status_reason": reason,
            "status_changed_by": actor,
            "status_changed_at": now,
        }},
        return_document=ReturnDocument.AFTER,
    )
    if document is None:
        return None
    await _record_golden_status_audit(
        tenant_id=tenant_id, bot_version_id=bot_version_id,
        golden_case_id=golden_id, action="ARCHIVED",
        actor=actor, reason=reason,
    )
    return _golden_model(document)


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
    else:
        query["status"] = {"$ne": GoldenCaseStatus.ARCHIVED.value}
    cursor = _goldens.find(query).sort("created_at", DESCENDING).limit(limit)
    return [_golden_model(item) async for item in cursor]


async def list_approved_golden_ids(
    tenant_id: UUID,
    bot_version_id: UUID,
) -> set[UUID]:
    """Return release-affecting approved IDs; Trial cases remain advisory."""
    cursor = _goldens.find(
        {
            "tenant_id": str(tenant_id),
            "bot_version_id": str(bot_version_id),
            "status": GoldenCaseStatus.APPROVED.value,
            "severity": {"$ne": GoldenCaseSeverity.EXPERIMENTAL.value},
        },
        projection={"id": 1, "_id": 0},
    )
    return {UUID(str(document["id"])) async for document in cursor}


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


async def latest_suite_run_for_prompt(
    tenant_id: UUID,
    bot_version_id: UUID,
    prompt_version_id: UUID,
) -> GoldenSuiteRun | None:
    """Return the newest suite run that evaluated this exact instruction revision."""
    document = await _suite_runs.find_one(
        {
            "tenant_id": str(tenant_id),
            "bot_version_id": str(bot_version_id),
            "snapshot.prompt_version_id": str(prompt_version_id),
        },
        sort=[("created_at", DESCENDING)],
    )
    return _suite_run_model(document) if document else None


async def list_suite_runs(
    tenant_id: UUID,
    bot_version_id: UUID,
    *,
    limit: int = 20,
) -> list[GoldenSuiteRun]:
    cursor = (
        _suite_runs.find({
            "tenant_id": str(tenant_id),
            "bot_version_id": str(bot_version_id),
        })
        .sort("created_at", DESCENDING)
        .limit(max(1, min(limit, 50)))
    )
    return [_suite_run_model(document) async for document in cursor]


async def get_judge_enforcement_config(
    tenant_id: UUID,
    bot_version_id: UUID,
) -> JudgeEnforcementConfig | None:
    document = await _judge_enforcement_configs.find_one({
        "tenant_id": str(tenant_id),
        "bot_version_id": str(bot_version_id),
    })
    return _judge_enforcement_config_model(document) if document else None


async def transition_judge_enforcement(
    config: JudgeEnforcementConfig,
    *,
    expected_mode: JudgeGateMode,
) -> JudgeEnforcementConfig | None:
    """Atomically move the tenant Judge policy and append immutable audit evidence."""
    identity = {
        "tenant_id": str(config.tenant_id),
        "bot_version_id": str(config.bot_version_id),
    }
    previous = await _judge_enforcement_configs.find_one(identity)
    previous_mode = JudgeGateMode(
        previous.get("mode", JudgeGateMode.ADVISORY.value)
        if previous else JudgeGateMode.ADVISORY.value
    )
    if previous_mode is not expected_mode:
        return None

    query = {
        **identity,
        **({"mode": expected_mode.value} if previous else {"$or": [
            {"mode": {"$exists": False}}, {"mode": JudgeGateMode.ADVISORY.value},
        ]}),
    }
    document = await _judge_enforcement_configs.find_one_and_replace(
        query,
        config.model_dump(mode="json", exclude_none=True),
        upsert=previous is None,
        return_document=ReturnDocument.AFTER,
    )
    if document is None:
        return None

    previous_profile = (previous or {}).get("pinned_profile") or {}
    new_profile = config.pinned_profile
    audit = JudgeEnforcementAudit(
        id=uuid4(),
        tenant_id=config.tenant_id,
        bot_version_id=config.bot_version_id,
        previous_mode=previous_mode,
        new_mode=config.mode,
        previous_profile_fingerprint=previous_profile.get("route_fingerprint"),
        new_profile_fingerprint=(new_profile.route_fingerprint if new_profile else None),
        reason=config.reason,
        changed_by=config.updated_by,
        changed_at=config.updated_at,
    )
    await _judge_enforcement_audit.insert_one(audit.model_dump(mode="json"))
    return _judge_enforcement_config_model(document)


async def list_judge_enforcement_audit(
    tenant_id: UUID,
    bot_version_id: UUID,
    *,
    limit: int = 50,
) -> list[JudgeEnforcementAudit]:
    cursor = _judge_enforcement_audit.find({
        "tenant_id": str(tenant_id),
        "bot_version_id": str(bot_version_id),
    }).sort("changed_at", DESCENDING).limit(limit)
    return [_judge_enforcement_audit_model(document) async for document in cursor]


async def judge_shadow_run_documents(
    tenant_id: UUID,
    bot_version_id: UUID,
    *,
    since: datetime,
) -> list[dict]:
    cursor = _suite_runs.find({
        "tenant_id": str(tenant_id),
        "bot_version_id": str(bot_version_id),
        "status": GoldenSuiteRunStatus.COMPLETED.value,
        "completed_at": {"$gte": since.isoformat()},
        "judge_enforcement.mode": JudgeGateMode.SHADOW_ENFORCED.value,
    }, projection={"gate": 1, "completed_at": 1})
    return [document async for document in cursor]


async def get_suite_baseline(
    tenant_id: UUID,
    bot_version_id: UUID,
) -> GoldenSuiteBaseline | None:
    document = await _suite_baselines.find_one({
        "tenant_id": str(tenant_id),
        "bot_version_id": str(bot_version_id),
    })
    return _suite_baseline_model(document) if document else None


async def save_suite_baseline(baseline: GoldenSuiteBaseline) -> GoldenSuiteBaseline:
    """Replace the active baseline only after an explicit Owner approval."""
    previous = await get_suite_baseline(baseline.tenant_id, baseline.bot_version_id)
    await _suite_baselines.find_one_and_replace(
        {
            "tenant_id": str(baseline.tenant_id),
            "bot_version_id": str(baseline.bot_version_id),
        },
        baseline.model_dump(mode="json", exclude_none=True),
        upsert=True,
    )
    audit = GoldenSuiteBaselineAudit(
        id=uuid4(),
        tenant_id=baseline.tenant_id,
        bot_version_id=baseline.bot_version_id,
        previous_baseline_id=previous.id if previous else None,
        new_baseline_id=baseline.id,
        previous_run_id=previous.run_id if previous else None,
        new_run_id=baseline.run_id,
        previous_tolerance=previous.tolerance if previous else None,
        new_tolerance=baseline.tolerance,
        reason=baseline.note,
        changed_by=baseline.approved_by,
        changed_at=baseline.approved_at,
    )
    await _suite_baseline_audit.insert_one(
        audit.model_dump(mode="json", exclude_none=True)
    )
    return baseline


async def list_suite_baseline_audit(
    tenant_id: UUID,
    bot_version_id: UUID,
    limit: int = 50,
) -> list[GoldenSuiteBaselineAudit]:
    cursor = _suite_baseline_audit.find({
        "tenant_id": str(tenant_id),
        "bot_version_id": str(bot_version_id),
    }).sort("changed_at", DESCENDING).limit(limit)
    return [_suite_baseline_audit_model(document) async for document in cursor]
