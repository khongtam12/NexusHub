
import base64
from datetime import datetime, timezone
from uuid import UUID

from fastapi import APIRouter, Header, HTTPException, Query

from app.api.contracts.test_lab import (
    ApproveGoldenSuiteBaselineRequest,
    ChangeGoldenCaseStatusRequest,
    GoldenCaseResponse,
    GoldenCasePageResponse,
    GoldenSuiteSummaryResponse,
    GoldenSuiteRunResponse,
    GoldenSuiteBaselineResponse,
    GoldenSuiteBaselineAuditResponse,
    RunGoldenSuiteRequest,
    SubmitTestLabFeedbackRequest,
    SubmitJudgeReviewRequest,
    TestLabRunCreatedResponse,
    TestLabRunRecordResponse,
    TestLabRunRequest,
    UpdateGoldenCaseRequest,
)
from app.api.dependencies import require_tenant_id
from app.application import (
    baseline_regression,
    golden_suite,
    test_lab,
)
from app.application import evaluation_release_gate
from app.infrastructure.persistence import test_lab_store
from app.infrastructure.persistence.test_lab_store import JudgeReviewNotAllowedError
from app.infrastructure.persistence.versioning import GoldenCaseLifecycleConflictError
from app.domain.evaluation.test_lab import (
    GoldenCaseStatus,
    GoldenSuiteRunStatus,
    TestLabFeedback,
    GoldenJudgeReview,
)
from app.workers import golden_suite_worker

router = APIRouter(prefix="/api/v1/fin-ai/test-lab", tags=["fin-ai-test-lab"])


def _require_tester(role: str | None) -> None:
    if (role or "").strip().upper() not in {"OWNER", "ADMIN", "AGENT", "CUSTOM"}:
        raise HTTPException(status_code=403, detail="Workspace member role is required")


def _require_approver(role: str | None) -> None:
    if (role or "").strip().upper() not in {"OWNER", "ADMIN", "AGENT", "CUSTOM"}:
        raise HTTPException(status_code=403, detail="Workspace member role is required")


def _require_owner(role: str | None) -> None:
    if (role or "").strip().upper() not in {"OWNER", "ADMIN", "AGENT", "CUSTOM"}:
        raise HTTPException(status_code=403, detail="Workspace member role is required")


def _actor(user_id: str | None) -> str:
    if not user_id or not user_id.strip():
        raise HTTPException(status_code=400, detail="Missing X-User-Id header")
    return user_id.strip()


async def _with_current_regression(run):
    if run.status is not GoldenSuiteRunStatus.COMPLETED:
        return run
    comparison = await baseline_regression.compare_with_active_baseline(run)
    return run.model_copy(update={"regression": comparison})


def _decode_cursor(value: str | None) -> datetime | None:
    if not value:
        return None
    try:
        padded = value + "=" * (-len(value) % 4)
        return datetime.fromisoformat(base64.urlsafe_b64decode(padded).decode())
    except (ValueError, UnicodeDecodeError):
        raise HTTPException(status_code=400, detail="Invalid Golden Case cursor") from None


def _encode_cursor(value: datetime) -> str:
    return base64.urlsafe_b64encode(value.isoformat().encode()).decode().rstrip("=")


@router.post("/runs", status_code=201, response_model=TestLabRunCreatedResponse)
async def run_test_lab(request: TestLabRunRequest, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_id: str | None = Header(default=None, alias="X-User-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")) -> TestLabRunCreatedResponse:
    _require_tester(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    from app.application import quota_guard
    from app.domain.observability.usage_models import UsageSurface
    from app.infrastructure.observability.usage_context import usage_scope

    quota_decision = await quota_guard.check_quota(str(tenant_id), UsageSurface.TEST_LAB)
    if quota_decision.status is quota_guard.QuotaStatus.AI_QUOTA_EXCEEDED:
        raise HTTPException(
            status_code=429,
            detail="AI_QUOTA_EXCEEDED: AI credits quota has been exceeded for the current billing period.",
        )
    if quota_decision.status is quota_guard.QuotaStatus.AI_QUOTA_UNAVAILABLE:
        raise HTTPException(
            status_code=503,
            detail="AI_QUOTA_UNAVAILABLE: Unable to verify AI credits quota right now.",
        )
    try:
        spec = request.to_spec()
        with usage_scope(billing_period_id=quota_decision.billing_period_id):
            result = await test_lab.run(tenant_id, spec)
    except test_lab.TestLabConfigurationNotFoundError as exc:
        raise HTTPException(status_code=404, detail=str(exc)) from None
    except test_lab.TestLabConfigurationConflictError as exc:
        raise HTTPException(status_code=409, detail=str(exc)) from None
    run = await test_lab_store.create_run(tenant_id, None, _actor(x_user_id), spec, result)
    return TestLabRunCreatedResponse(run_id=run.id, result=result)


@router.get("/runs", response_model=list[TestLabRunRecordResponse])
async def list_test_lab_runs(x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")) -> list:
    _require_tester(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    runs = await test_lab_store.list_runs(tenant_id, None)
    return runs


@router.get("/runs/{run_id}", response_model=TestLabRunRecordResponse)
async def get_test_lab_run(run_id: UUID, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")):
    _require_tester(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    run = await test_lab_store.get_run(tenant_id, None, run_id)
    if run is None:
        raise HTTPException(status_code=404, detail="Test run not found")
    return run


@router.post("/runs/{run_id}/feedback", response_model=TestLabRunRecordResponse)
async def submit_test_lab_feedback(run_id: UUID, request: SubmitTestLabFeedbackRequest, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_id: str | None = Header(default=None, alias="X-User-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")):
    _require_tester(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    run = await test_lab_store.set_feedback(tenant_id, None, run_id, request.feedback, request.note, _actor(x_user_id))
    if run is None:
        raise HTTPException(status_code=404, detail="Test run not found")
    return run


@router.post("/runs/{run_id}/golden-cases", status_code=201, response_model=GoldenCaseResponse)
async def create_golden_from_run(run_id: UUID, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_id: str | None = Header(default=None, alias="X-User-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")):
    _require_tester(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    run = await test_lab_store.get_run(tenant_id, None, run_id)
    if run is None:
        raise HTTPException(status_code=404, detail="Test run not found")
    if run.feedback is not TestLabFeedback.CORRECT:
        raise HTTPException(
            status_code=409,
            detail="Mark the sandbox response as correct before creating a Golden Case",
        )
    golden = await test_lab_store.create_golden_from_run(run, _actor(x_user_id))
    return golden


@router.post("/golden-cases/{golden_id}/approve", response_model=GoldenCaseResponse)
async def approve_golden_case(golden_id: UUID, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_id: str | None = Header(default=None, alias="X-User-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")):
    _require_approver(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    golden = await test_lab_store.approve_golden(tenant_id, None, golden_id, _actor(x_user_id))
    if golden is None:
        raise HTTPException(status_code=404, detail="Draft golden case not found")
    return golden


@router.post("/golden-cases/{golden_id}/return-to-draft", response_model=GoldenCaseResponse)
async def return_golden_case_to_draft(
    golden_id: UUID,
    request: ChangeGoldenCaseStatusRequest,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
):
    _require_approver(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    try:
        draft = await test_lab_store.return_golden_to_draft(
            tenant_id, None, golden_id,
            _actor(x_user_id), request.reason.strip(),
        )
    except GoldenCaseLifecycleConflictError as exc:
        raise HTTPException(status_code=409, detail=str(exc)) from exc
    if draft is None:
        raise HTTPException(status_code=404, detail="Approved Golden Case not found")
    return draft


@router.post("/golden-cases/{golden_id}/archive", response_model=GoldenCaseResponse)
async def archive_golden_case(
    golden_id: UUID,
    request: ChangeGoldenCaseStatusRequest,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
):
    _require_approver(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    try:
        archived = await test_lab_store.archive_golden(
            tenant_id, None, golden_id,
            _actor(x_user_id), request.reason.strip(),
        )
    except GoldenCaseLifecycleConflictError as exc:
        raise HTTPException(status_code=409, detail=str(exc)) from exc
    if archived is None:
        raise HTTPException(status_code=404, detail="Approved Golden Case not found")
    return archived


@router.patch("/golden-cases/{golden_id}", response_model=GoldenCaseResponse)
async def update_golden_case(
    golden_id: UUID,
    request: UpdateGoldenCaseRequest,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
):
    _require_approver(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    golden = await test_lab_store.update_golden_draft(
        tenant_id=tenant_id,
        bot_version_id=None,
        golden_id=golden_id,
        category=request.category,
        severity=request.severity,
        expected_policy=request.expected_policy,
        expected_sources=request.expected_sources,
        actor=_actor(x_user_id),
    )
    if golden is None:
        raise HTTPException(status_code=404, detail="Draft Golden Case not found")
    return golden


@router.get("/golden-cases", response_model=GoldenCasePageResponse)
async def list_golden_cases(
    limit: int = 25,
    cursor: str | None = None,
    status: GoldenCaseStatus | None = None,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
):
    _require_tester(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    bounded_limit = max(1, min(limit, 100))
    items = await test_lab_store.list_goldens(
        tenant_id, None, limit=bounded_limit + 1,
        before=_decode_cursor(cursor), status=status,
    )
    has_more = len(items) > bounded_limit
    visible = items[:bounded_limit]
    return GoldenCasePageResponse(
        items=[GoldenCaseResponse.model_validate(item.model_dump()) for item in visible],
        nextCursor=_encode_cursor(visible[-1].created_at) if has_more and visible else None,
        hasMore=has_more,
    )


@router.get("/golden-cases/summary", response_model=GoldenSuiteSummaryResponse)
async def get_golden_suite_summary(
    candidate_prompt_version_id: UUID | None = Query(
        default=None,
        description="Draft instruction revision currently being evaluated",
    ),
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
):
    _require_tester(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    gate = await evaluation_release_gate.status(
        tenant_id,
        None,
        candidate_prompt_version_id=candidate_prompt_version_id,
    )
    return GoldenSuiteSummaryResponse(
        total=gate["total"], draft=gate["draft"], approved=gate["approved"],
        suiteReady=gate["suite_ready"], releaseReady=gate["release_ready"],
        lastRunTotal=gate["last_run_total"], lastRunPassed=gate["last_run_passed"],
        lastRunFailed=gate["last_run_failed"], lastRunAt=gate["last_run_at"],
        criticalTotal=gate.get("critical_total", 0), criticalPassed=gate.get("critical_passed", 0),
        qualityTotal=gate.get("quality_total", 0), qualityPassed=gate.get("quality_passed", 0),
        qualityPassRate=gate.get("quality_pass_rate", 0.0),
        qualityMinPassRate=gate.get("quality_min_pass_rate", 0.9),
        baselineId=gate.get("baseline_id"), baselineRunId=gate.get("baseline_run_id"),
        baselineApprovedBy=gate.get("baseline_approved_by"),
        baselineApprovedAt=gate.get("baseline_approved_at"),
        regression=gate.get("regression"),
        snapshotMatchesActive=gate.get("snapshot_matches_active", False),
        caseSetMatchesCurrent=gate.get("case_set_matches_current", False),
        gateViolations=gate.get("gate_violations", []),
    )


@router.get("/golden-cases/baseline", response_model=GoldenSuiteBaselineResponse | None)
async def get_golden_suite_baseline(
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
):
    _require_tester(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    baseline = await test_lab_store.get_suite_baseline(tenant_id, None)
    return GoldenSuiteBaselineResponse.model_validate(baseline.model_dump()) if baseline else None


@router.get(
    "/golden-cases/baseline/history",
    response_model=list[GoldenSuiteBaselineAuditResponse],
)
async def get_golden_suite_baseline_history(
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
):
    _require_tester(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    records = await test_lab_store.list_suite_baseline_audit(
        tenant_id, None
    )
    return [
        GoldenSuiteBaselineAuditResponse.model_validate(record.model_dump())
        for record in records
    ]


@router.post("/golden-cases/runs", status_code=202, response_model=GoldenSuiteRunResponse)
async def run_golden_suite(
    request: RunGoldenSuiteRequest | None = None,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
):
    _require_approver(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    from app.application import quota_guard
    from app.domain.observability.usage_models import UsageSurface

    quota_decision = await quota_guard.check_quota(str(tenant_id), UsageSurface.GOLDEN_SUITE)
    if quota_decision.status is quota_guard.QuotaStatus.AI_QUOTA_EXCEEDED:
        raise HTTPException(
            status_code=429,
            detail="AI_QUOTA_EXCEEDED: AI credits quota has been exceeded for the current billing period.",
        )
    if quota_decision.status is quota_guard.QuotaStatus.AI_QUOTA_UNAVAILABLE:
        raise HTTPException(
            status_code=503,
            detail="AI_QUOTA_UNAVAILABLE: Unable to verify AI credits quota right now.",
        )
    candidate = request or RunGoldenSuiteRequest()
    try:
        result, _cases = await golden_suite.prepare(
            tenant_id,
            None,
            _actor(x_user_id),
            prompt_version_id=candidate.prompt_version_id,
            policy_version_id=candidate.policy_version_id,
            knowledge_generation_id=candidate.knowledge_generation_id,
        )
    except ValueError as exc:
        raise HTTPException(status_code=409, detail=str(exc)) from exc
    try:
        await golden_suite_worker.publish(golden_suite_worker.GoldenSuiteRunEvent(
            run_id=str(result.id),
            tenant_id=str(result.tenant_id),
            billing_period_id=quota_decision.billing_period_id,
        ))
    except Exception as exc:
        failed = result.model_copy(update={
            "status": GoldenSuiteRunStatus.FAILED,
            "error": f"Could not dispatch Golden Suite job: {type(exc).__name__}",
            "completed_at": datetime.now(timezone.utc),
        })
        await test_lab_store.replace_suite_run(failed)
        raise HTTPException(
            status_code=503,
            detail="Golden Suite worker queue is temporarily unavailable",
        ) from exc
    return GoldenSuiteRunResponse.model_validate(result.model_dump())


@router.get("/golden-cases/runs", response_model=list[GoldenSuiteRunResponse])
async def list_golden_suite_runs(
    limit: int = 20,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
):
    _require_tester(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    runs = await test_lab_store.list_suite_runs(
        tenant_id,
        None,
        limit=max(1, min(limit, 50)),
    )
    return [GoldenSuiteRunResponse.model_validate(run.model_dump()) for run in runs]


@router.get("/golden-cases/runs/by-id/{run_id}", response_model=GoldenSuiteRunResponse)
async def get_golden_suite_run(
    run_id: UUID,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
):
    _require_tester(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    result = await test_lab_store.get_suite_run(tenant_id, None, run_id)
    if result is None:
        raise HTTPException(status_code=404, detail="Golden suite run not found")
    result = await _with_current_regression(result)
    return GoldenSuiteRunResponse.model_validate(result.model_dump())


@router.post(
    "/golden-cases/runs/by-id/{run_id}/baseline",
    response_model=GoldenSuiteBaselineResponse,
)
async def approve_golden_suite_baseline(
    run_id: UUID,
    request: ApproveGoldenSuiteBaselineRequest,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
):
    _require_owner(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    try:
        baseline, _run = await baseline_regression.approve(
            tenant_id=tenant_id,
            bot_version_id=None,
            run_id=run_id,
            actor=_actor(x_user_id),
            tolerance=request.tolerance,
            note=request.note,
        )
    except LookupError as exc:
        raise HTTPException(status_code=404, detail=str(exc)) from exc
    except ValueError as exc:
        raise HTTPException(status_code=409, detail=str(exc)) from exc
    return GoldenSuiteBaselineResponse.model_validate(baseline.model_dump())


@router.post("/golden-cases/runs/by-id/{run_id}/cancel", response_model=GoldenSuiteRunResponse)
async def cancel_golden_suite_run(
    run_id: UUID,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
):
    _require_approver(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    result = await test_lab_store.request_suite_cancel(
        tenant_id, None, run_id,
    )
    if result is None:
        raise HTTPException(status_code=409, detail="Golden Suite run cannot be cancelled")
    return GoldenSuiteRunResponse.model_validate(result.model_dump())


@router.get("/golden-cases/runs/latest", response_model=GoldenSuiteRunResponse)
async def get_latest_golden_suite_run(
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
):
    _require_tester(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    result = await test_lab_store.latest_suite_run(tenant_id, None)
    if result is None:
        raise HTTPException(status_code=404, detail="No Golden suite run exists")
    result = await _with_current_regression(result)
    return GoldenSuiteRunResponse.model_validate(result.model_dump())


@router.post(
    "/golden-cases/runs/by-id/{run_id}/results/{golden_case_id}/judge-review",
    response_model=GoldenJudgeReview,
)
async def submit_judge_review(
    run_id: UUID,
    golden_case_id: UUID,
    request: SubmitJudgeReviewRequest,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
):
    _require_approver(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    try:
        review = await test_lab_store.save_judge_review(
            tenant_id=tenant_id,
            bot_version_id=None,
            run_id=run_id,
            golden_case_id=golden_case_id,
            human_decision=request.human_decision,
            verdict=request.verdict,
            disagreement_reason=request.disagreement_reason,
            note=request.note,
            actor=_actor(x_user_id),
        )
    except JudgeReviewNotAllowedError as exc:
        raise HTTPException(status_code=409, detail=str(exc)) from exc
    if review is None:
        raise HTTPException(status_code=404, detail="Golden Suite result not found")
    return review
