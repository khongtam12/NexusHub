"""Owner-approved Golden Suite baselines and deterministic regression checks."""

from __future__ import annotations

from datetime import datetime, timezone
from uuid import UUID, uuid4

from app.domain.evaluation.test_lab import (
    GoldenCaseSeverity,
    GoldenMetricRegression,
    GoldenSuiteBaseline,
    GoldenSuiteRegression,
    GoldenSuiteRun,
    GoldenSuiteRunStatus,
    GoldenSuiteTolerance,
)
from app.infrastructure.persistence import test_lab_store


def _now() -> datetime:
    return datetime.now(timezone.utc)


def _release_case_ids(run: GoldenSuiteRun) -> list[UUID]:
    """Use all IDs for legacy runs, otherwise exclude advisory Trial cases."""
    if not run.results:
        return run.case_ids
    return [
        item.golden_case_id for item in run.results
        if item.severity is not GoldenCaseSeverity.EXPERIMENTAL
    ]


def _metric(baseline: float, candidate: float, max_drop: float) -> GoldenMetricRegression:
    drop = round(baseline - candidate, 12)
    return GoldenMetricRegression(
        baseline=baseline,
        candidate=candidate,
        drop=drop,
        max_drop=max_drop,
        passed=drop <= max_drop + 1e-12,
    )


def compare(run: GoldenSuiteRun, baseline: GoldenSuiteBaseline) -> GoldenSuiteRegression:
    """Compare one immutable candidate run with the approved tenant baseline."""
    quality = _metric(
        baseline.gate.quality_pass_rate,
        run.gate.quality_pass_rate,
        baseline.tolerance.quality_pass_rate,
    )
    recall = _metric(
        baseline.metrics.recall_at_k,
        run.metrics.recall_at_k,
        baseline.tolerance.recall_at_k,
    )
    mrr = _metric(
        baseline.metrics.mrr_at_k,
        run.metrics.mrr_at_k,
        baseline.tolerance.mrr_at_k,
    )
    ndcg = _metric(
        baseline.metrics.ndcg_at_k,
        run.metrics.ndcg_at_k,
        baseline.tolerance.ndcg_at_k,
    )
    comparable_suite = set(_release_case_ids(run)) == set(baseline.case_ids)
    violations: list[str] = []
    if not comparable_suite:
        violations.append(
            "Golden Case set changed after baseline approval; review and approve a new baseline"
        )
    if not quality.passed:
        violations.append("Quality pass rate regressed beyond the approved tolerance")
    if not recall.passed:
        violations.append("Recall@K regressed beyond the approved tolerance")
    if not mrr.passed:
        violations.append("MRR@K regressed beyond the approved tolerance")
    if not ndcg.passed:
        violations.append("nDCG@K regressed beyond the approved tolerance")
    if not run.gate.passed:
        violations.append("Candidate failed the absolute Golden Suite release gate")
    return GoldenSuiteRegression(
        baseline_id=baseline.id,
        baseline_run_id=baseline.run_id,
        comparable_suite=comparable_suite,
        passed=not violations,
        quality_pass_rate=quality,
        recall_at_k=recall,
        mrr_at_k=mrr,
        ndcg_at_k=ndcg,
        violations=violations,
    )


async def compare_with_active_baseline(run: GoldenSuiteRun) -> GoldenSuiteRegression | None:
    baseline = await test_lab_store.get_suite_baseline(run.tenant_id, run.bot_version_id)
    return compare(run, baseline) if baseline else None


async def approve(
    tenant_id: UUID,
    bot_version_id: UUID,
    run_id: UUID,
    actor: str,
    tolerance: GoldenSuiteTolerance,
    note: str | None = None,
) -> tuple[GoldenSuiteBaseline, GoldenSuiteRun]:
    """Promote a passing completed run; never promote implicitly from a worker."""
    run = await test_lab_store.get_suite_run(tenant_id, bot_version_id, run_id)
    if run is None:
        raise LookupError("Golden Suite run not found")
    if run.status is not GoldenSuiteRunStatus.COMPLETED:
        raise ValueError("Only a completed Golden Suite run can become the baseline")
    if not run.gate.passed:
        raise ValueError("A failing Golden Suite run cannot become the baseline")
    release_case_ids = _release_case_ids(run)
    if run.snapshot is None or run.completed != run.total or not release_case_ids:
        raise ValueError("Golden Suite run does not contain a complete reproducible snapshot")
    existing = await test_lab_store.get_suite_baseline(tenant_id, bot_version_id)
    cleaned_note = note.strip() if note and note.strip() else None
    if existing is not None and cleaned_note is None:
        raise ValueError("A reason is required when replacing an approved baseline")

    baseline = GoldenSuiteBaseline(
        id=uuid4(),
        tenant_id=tenant_id,
        bot_version_id=bot_version_id,
        run_id=run.id,
        case_ids=release_case_ids,
        snapshot=run.snapshot,
        metrics=run.metrics,
        gate=run.gate,
        tolerance=tolerance,
        approved_by=actor,
        approved_at=_now(),
        note=cleaned_note,
    )
    await test_lab_store.save_suite_baseline(baseline)
    updated = run.model_copy(update={"regression": compare(run, baseline)})
    await test_lab_store.replace_suite_run(updated)
    return baseline, updated
