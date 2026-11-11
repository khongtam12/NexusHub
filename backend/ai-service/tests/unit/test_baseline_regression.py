from __future__ import annotations

from datetime import datetime, timezone
from uuid import uuid4

from app.application import baseline_regression, evaluation_release_gate
from app.domain.evaluation.test_lab import (
    GoldenCaseEvaluation,
    GoldenCaseSeverity,
    GoldenEvaluationStatus,
    GoldenSuiteBaseline,
    GoldenSuiteGate,
    GoldenSuiteMetrics,
    GoldenSuiteRun,
    GoldenSuiteRunStatus,
    GoldenSuiteSnapshot,
    GoldenSuiteTolerance,
    TestLabOutcome,
)


def _snapshot() -> GoldenSuiteSnapshot:
    return GoldenSuiteSnapshot(
        embedding_profile_id="embedding-v1",
        model_profile_id="gemini:model-v1",
        system_prompt_version="system-v1",
    )


def _run(*, quality=0.95, recall=0.90, mrr=0.90, ndcg=0.90) -> GoldenSuiteRun:
    case_ids = [uuid4(), uuid4()]
    return GoldenSuiteRun(
        id=uuid4(), tenant_id=uuid4(), bot_version_id=uuid4(),
        total=2, completed=2, passed=2, failed=0, errored=0,
        status=GoldenSuiteRunStatus.COMPLETED,
        case_ids=case_ids, snapshot=_snapshot(),
        metrics=GoldenSuiteMetrics(
            recall_at_k=recall, mrr_at_k=mrr, ndcg_at_k=ndcg,
        ),
        gate=GoldenSuiteGate(
            passed=True, quality_total=2, quality_passed=2,
            quality_pass_rate=quality, quality_min_pass_rate=0.9,
        ),
        created_by="owner-1", created_at=datetime.now(timezone.utc),
        completed_at=datetime.now(timezone.utc),
    )


def _baseline(run: GoldenSuiteRun) -> GoldenSuiteBaseline:
    return GoldenSuiteBaseline(
        id=uuid4(), tenant_id=run.tenant_id, bot_version_id=run.bot_version_id,
        run_id=run.id, case_ids=run.case_ids, snapshot=run.snapshot,
        metrics=run.metrics, gate=run.gate,
        tolerance=GoldenSuiteTolerance(), approved_by="owner-1",
        approved_at=datetime.now(timezone.utc),
    )


def test_regression_accepts_candidate_within_approved_tolerance():
    baseline_run = _run()
    baseline = _baseline(baseline_run)
    candidate = _run(quality=0.93, recall=0.88, mrr=0.89, ndcg=0.90).model_copy(
        update={
            "tenant_id": baseline_run.tenant_id,
            "bot_version_id": baseline_run.bot_version_id,
            "case_ids": baseline_run.case_ids,
        }
    )

    result = baseline_regression.compare(candidate, baseline)

    assert result.passed is True
    assert result.quality_pass_rate.drop == 0.02
    assert result.recall_at_k.passed is True


def test_regression_fails_when_metric_or_case_snapshot_changes():
    baseline_run = _run()
    baseline = _baseline(baseline_run)
    candidate = _run(recall=0.70).model_copy(update={
        "tenant_id": baseline_run.tenant_id,
        "bot_version_id": baseline_run.bot_version_id,
    })

    result = baseline_regression.compare(candidate, baseline)

    assert result.passed is False
    assert result.comparable_suite is False
    assert result.recall_at_k.passed is False
    assert len(result.violations) == 2


def test_trial_case_does_not_change_the_comparable_release_case_set():
    baseline_run = _run()
    release_results = [
        GoldenCaseEvaluation(
            golden_case_id=case_id,
            status=GoldenEvaluationStatus.PASSED,
            expected_behavior=TestLabOutcome.ANSWER,
            severity=GoldenCaseSeverity.QUALITY,
        )
        for case_id in baseline_run.case_ids
    ]
    baseline_run = baseline_run.model_copy(update={"results": release_results})
    baseline = _baseline(baseline_run)
    trial_id = uuid4()
    candidate = baseline_run.model_copy(update={
        "case_ids": [*baseline_run.case_ids, trial_id],
        "total": 3,
        "completed": 3,
        "results": [
            *release_results,
            GoldenCaseEvaluation(
                golden_case_id=trial_id,
                status=GoldenEvaluationStatus.FAILED,
                expected_behavior=TestLabOutcome.ANSWER,
                severity=GoldenCaseSeverity.EXPERIMENTAL,
            ),
        ],
    })

    result = baseline_regression.compare(candidate, baseline)

    assert result.comparable_suite is True


async def test_trial_failure_is_advisory_in_release_summary(monkeypatch):
    baseline_run = _run()
    release_results = [
        GoldenCaseEvaluation(
            golden_case_id=case_id,
            status=GoldenEvaluationStatus.PASSED,
            expected_behavior=TestLabOutcome.ANSWER,
            severity=GoldenCaseSeverity.QUALITY,
        )
        for case_id in baseline_run.case_ids
    ]
    baseline_run = baseline_run.model_copy(update={"results": release_results})
    baseline = _baseline(baseline_run)
    trial_id = uuid4()
    candidate = baseline_run.model_copy(update={
        "case_ids": [*baseline_run.case_ids, trial_id],
        "total": 3,
        "completed": 3,
        "passed": 2,
        "failed": 1,
        "results": [
            *release_results,
            GoldenCaseEvaluation(
                golden_case_id=trial_id,
                status=GoldenEvaluationStatus.FAILED,
                expected_behavior=TestLabOutcome.ANSWER,
                severity=GoldenCaseSeverity.EXPERIMENTAL,
            ),
        ],
    })

    async def summary(*_args):
        return {"draft": 0, "approved": 2}

    async def latest(*_args):
        return candidate

    async def active_baseline(*_args):
        return baseline

    async def active_snapshot(*_args):
        return candidate.snapshot

    async def approved(*_args):
        return set(baseline_run.case_ids)

    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "golden_summary", summary)
    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "latest_suite_run", latest)
    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "get_suite_baseline", active_baseline)
    monkeypatch.setattr(evaluation_release_gate, "_active_snapshot", active_snapshot)
    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "list_approved_golden_ids", approved)

    result = await evaluation_release_gate.status(candidate.tenant_id, candidate.bot_version_id)

    assert result["release_ready"] is True
    assert result["last_run_total"] == 2
    assert result["last_run_passed"] == 2
    assert result["last_run_failed"] == 0


async def test_release_gate_requires_an_explicit_baseline(monkeypatch):
    run = _run()

    async def summary(*_args):
        return {"draft": 0, "approved": 2}

    async def latest(*_args):
        return run

    async def no_baseline(*_args):
        return None

    async def active_snapshot(*_args):
        return run.snapshot

    async def approved(*_args):
        return set(run.case_ids)

    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "golden_summary", summary)
    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "latest_suite_run", latest)
    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "get_suite_baseline", no_baseline)
    monkeypatch.setattr(evaluation_release_gate, "_active_snapshot", active_snapshot)
    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "list_approved_golden_ids", approved)

    result = await evaluation_release_gate.status(run.tenant_id, run.bot_version_id)

    assert result["release_ready"] is False
    assert result["baseline_id"] is None
    assert "An Owner-approved Golden Suite baseline is required" in result["gate_violations"]


async def test_release_gate_compares_latest_run_with_baseline(monkeypatch):
    run = _run()
    baseline = _baseline(run)

    async def summary(*_args):
        return {"draft": 0, "approved": 2}

    async def latest(*_args):
        return run

    async def active_baseline(*_args):
        return baseline

    async def active_snapshot(*_args):
        return run.snapshot

    async def approved(*_args):
        return set(run.case_ids)

    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "golden_summary", summary)
    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "latest_suite_run", latest)
    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "get_suite_baseline", active_baseline)
    monkeypatch.setattr(evaluation_release_gate, "_active_snapshot", active_snapshot)
    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "list_approved_golden_ids", approved)

    result = await evaluation_release_gate.status(run.tenant_id, run.bot_version_id)

    assert result["release_ready"] is True
    assert result["baseline_id"] == baseline.id
    assert result["regression"].passed is True


async def test_release_gate_rejects_a_run_for_a_different_active_snapshot(monkeypatch):
    run = _run()
    baseline = _baseline(run)

    async def summary(*_args):
        return {"draft": 0, "approved": 2}

    async def latest(*_args):
        return run

    async def active_baseline(*_args):
        return baseline

    async def changed_snapshot(*_args):
        return run.snapshot.model_copy(update={"prompt_version_id": uuid4()})

    async def approved(*_args):
        return set(run.case_ids)

    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "golden_summary", summary)
    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "latest_suite_run", latest)
    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "get_suite_baseline", active_baseline)
    monkeypatch.setattr(evaluation_release_gate, "_active_snapshot", changed_snapshot)
    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "list_approved_golden_ids", approved)

    result = await evaluation_release_gate.status(run.tenant_id, run.bot_version_id)

    assert result["release_ready"] is False
    assert result["snapshot_matches_active"] is False
    assert result["snapshot_changes"] == ["Instructions"]
    assert any("Instructions changed" in item for item in result["gate_violations"])


async def test_release_gate_uses_exact_candidate_prompt_run(monkeypatch):
    candidate_prompt_id = uuid4()
    run = _run()
    run = run.model_copy(update={
        "snapshot": run.snapshot.model_copy(update={"prompt_version_id": candidate_prompt_id}),
    })
    baseline = _baseline(run)

    async def summary(*_args):
        return {"draft": 0, "approved": 2}

    async def candidate_latest(tenant_id, bot_version_id, prompt_version_id):
        assert prompt_version_id == candidate_prompt_id
        return run

    async def active_baseline(*_args):
        return baseline

    async def candidate_snapshot(_tenant_id, prompt_version_id=None):
        assert prompt_version_id == candidate_prompt_id
        return run.snapshot

    async def approved(*_args):
        return set(run.case_ids)

    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "golden_summary", summary)
    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "latest_suite_run_for_prompt", candidate_latest)
    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "get_suite_baseline", active_baseline)
    monkeypatch.setattr(evaluation_release_gate, "_active_snapshot", candidate_snapshot)
    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "list_approved_golden_ids", approved)

    result = await evaluation_release_gate.status(
        run.tenant_id,
        run.bot_version_id,
        candidate_prompt_version_id=candidate_prompt_id,
    )

    assert result["release_ready"] is True
    assert result["latest_run_id"] == run.id


async def test_release_gate_ignores_display_only_snapshot_metadata(monkeypatch):
    run = _run()
    baseline = _baseline(run)
    active = run.snapshot.model_copy(update={
        "knowledge_sources": {"content-new-label": "Renamed for display only"},
    })

    async def summary(*_args):
        return {"draft": 0, "approved": 2}

    async def latest(*_args):
        return run

    async def active_baseline(*_args):
        return baseline

    async def active_snapshot(*_args):
        return active

    async def approved(*_args):
        return set(run.case_ids)

    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "golden_summary", summary)
    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "latest_suite_run", latest)
    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "get_suite_baseline", active_baseline)
    monkeypatch.setattr(evaluation_release_gate, "_active_snapshot", active_snapshot)
    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "list_approved_golden_ids", approved)

    result = await evaluation_release_gate.status(run.tenant_id, run.bot_version_id)

    assert result["snapshot_changes"] == []
    assert result["snapshot_matches_active"] is True
    assert result["release_ready"] is True


async def test_release_gate_rejects_stale_run_after_approved_case_set_changes(monkeypatch):
    run = _run()
    baseline = _baseline(run)

    async def summary(*_args):
        return {"draft": 0, "approved": 1}

    async def latest(*_args):
        return run

    async def active_baseline(*_args):
        return baseline

    async def active_snapshot(*_args):
        return run.snapshot

    async def changed_cases(*_args):
        return {run.case_ids[0]}

    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "golden_summary", summary)
    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "latest_suite_run", latest)
    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "get_suite_baseline", active_baseline)
    monkeypatch.setattr(evaluation_release_gate.test_lab_store, "list_approved_golden_ids", changed_cases)
    monkeypatch.setattr(evaluation_release_gate, "_active_snapshot", active_snapshot)

    result = await evaluation_release_gate.status(run.tenant_id, run.bot_version_id)

    assert result["release_ready"] is False
    assert result["case_set_matches_current"] is False
    assert any("Golden Case set changed" in item for item in result["gate_violations"])


async def test_replacing_baseline_requires_owner_reason(monkeypatch):
    run = _run()
    existing = _baseline(run)

    async def get_run(*_args):
        return run

    async def get_baseline(*_args):
        return existing

    monkeypatch.setattr(baseline_regression.test_lab_store, "get_suite_run", get_run)
    monkeypatch.setattr(baseline_regression.test_lab_store, "get_suite_baseline", get_baseline)

    try:
        await baseline_regression.approve(
            run.tenant_id, run.bot_version_id, run.id,
            "owner-2", GoldenSuiteTolerance(),
        )
    except ValueError as exc:
        assert "reason is required" in str(exc)
    else:
        raise AssertionError("Replacing a baseline without an audit reason must fail")
