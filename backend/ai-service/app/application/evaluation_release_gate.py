from __future__ import annotations

import asyncio
from uuid import UUID

from app.domain.evaluation.test_lab import (
    GoldenCaseSeverity,
    GoldenEvaluationStatus,
    GoldenSuiteRunStatus,
)
from app.infrastructure.persistence import test_lab_store

QUALITY_MIN_PASS_RATE = 0.9


async def status(tenant_id: UUID, bot_version_id: UUID) -> dict[str, object]:
    counts, latest = await asyncio.gather(
        test_lab_store.golden_summary(tenant_id, bot_version_id),
        test_lab_store.latest_suite_run(tenant_id, bot_version_id),
    )
    total = counts["draft"] + counts["approved"]
    suite_ready = counts["approved"] > 0 and counts["draft"] == 0
    critical = [item for item in latest.results if item.severity is GoldenCaseSeverity.CRITICAL] if latest else []
    quality = [item for item in latest.results if item.severity is GoldenCaseSeverity.QUALITY] if latest else []
    critical_passed = sum(item.status is GoldenEvaluationStatus.PASSED for item in critical)
    quality_passed = sum(item.status is GoldenEvaluationStatus.PASSED for item in quality)
    if latest and not latest.results and latest.total:
        # Compatibility with suite runs stored before severity-aware results.
        quality_total = latest.total
        quality_passed = latest.passed
    else:
        quality_total = len(quality)
    quality_rate = quality_passed / quality_total if quality_total else 1.0
    violations: list[str] = []
    if latest and latest.status is GoldenSuiteRunStatus.COMPLETED:
        if critical_passed != len(critical):
            violations.append("All critical Golden Cases must pass")
        if quality_rate < QUALITY_MIN_PASS_RATE:
            violations.append(f"Quality pass rate must be at least {QUALITY_MIN_PASS_RATE:.0%}")
    release_ready = bool(
        suite_ready and latest and latest.total > 0
        and latest.status is GoldenSuiteRunStatus.COMPLETED
        and not violations
    )
    return {
        "total": total,
        "draft": counts["draft"],
        "approved": counts["approved"],
        "suite_ready": suite_ready,
        "release_ready": release_ready,
        "last_run_total": latest.total if latest else 0,
        "last_run_passed": latest.passed if latest else 0,
        "last_run_failed": (latest.failed + latest.errored) if latest else 0,
        "last_run_at": latest.created_at if latest else None,
        "critical_total": len(critical),
        "critical_passed": critical_passed,
        "quality_total": quality_total,
        "quality_passed": quality_passed,
        "quality_pass_rate": quality_rate,
        "quality_min_pass_rate": QUALITY_MIN_PASS_RATE,
        "gate_violations": violations,
    }
