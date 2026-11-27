from __future__ import annotations

import asyncio
from uuid import UUID

from app.application import baseline_regression
from app.application.pipeline.context_compiler import CORE_SYSTEM_PROMPT_VERSION
from app.bot_version import get_active_bot_version
from app.domain.evaluation.test_lab import (
    GoldenCaseSeverity,
    GoldenEvaluationStatus,
    GoldenSuiteRunStatus,
    GoldenSuiteSnapshot,
)
from app.infrastructure.llm.routing import EMBEDDING_PROFILE, ROLE_ROUTES
from app.infrastructure.llm.types import Role
from app.infrastructure.persistence import knowledge_generation_store, test_lab_store

QUALITY_MIN_PASS_RATE = 0.9

_TENANT_SNAPSHOT_FIELDS: tuple[tuple[str, str], ...] = (
    ("prompt_version_id", "Instructions"),
    ("policy_version_id", "Policies"),
    ("knowledge_generation_id", "Knowledge"),
)

_PLATFORM_SNAPSHOT_FIELDS: tuple[tuple[str, str], ...] = (
    ("embedding_profile_id", "Embedding settings"),
    ("model_profile_id", "AI model"),
    ("system_prompt_version", "System prompt"),
)

_SNAPSHOT_FIELDS: tuple[tuple[str, str], ...] = (
    *_TENANT_SNAPSHOT_FIELDS,
    *_PLATFORM_SNAPSHOT_FIELDS,
)


def _snapshot_changes(
    evaluated: GoldenSuiteSnapshot | None,
    active: GoldenSuiteSnapshot,
    fields: tuple[tuple[str, str], ...] = _SNAPSHOT_FIELDS,
) -> list[str]:
    """Return release-affecting changes, ignoring display-only source titles."""
    if evaluated is None:
        return ["Evaluation snapshot"]
    return [
        label
        for field, label in fields
        if getattr(evaluated, field) != getattr(active, field)
    ]


async def _active_snapshot(
    tenant_id: UUID,
    candidate_prompt_version_id: UUID | None = None,
) -> GoldenSuiteSnapshot:
    bot, generation = await asyncio.gather(
        get_active_bot_version(tenant_id),
        knowledge_generation_store.get_active(tenant_id, EMBEDDING_PROFILE.profile_id),
    )
    generator_route = ROLE_ROUTES[Role.GENERATOR][0]
    knowledge_sources: dict[str, str] = {}
    if generation is not None:
        for document_id, source in generation.source_snapshots.items():
            knowledge_sources[str(document_id)] = source.title
            if source.source_content_id:
                knowledge_sources[source.source_content_id] = source.title
    return GoldenSuiteSnapshot(
        prompt_version_id=candidate_prompt_version_id or bot.prompt_version_id,
        policy_version_id=bot.policy_version_id,
        knowledge_generation_id=generation.id if generation else None,
        embedding_profile_id=EMBEDDING_PROFILE.profile_id,
        model_profile_id=f"{generator_route.provider.value}:{generator_route.model}",
        system_prompt_version=CORE_SYSTEM_PROMPT_VERSION,
        knowledge_sources=knowledge_sources,
    )


async def status(
    tenant_id: UUID,
    bot_version_id: UUID,
    *,
    candidate_prompt_version_id: UUID | None = None,
) -> dict[str, object]:
    latest_run = (
        test_lab_store.latest_suite_run_for_prompt(
            tenant_id, bot_version_id, candidate_prompt_version_id
        )
        if candidate_prompt_version_id
        else test_lab_store.latest_suite_run(tenant_id, bot_version_id)
    )
    counts, latest, baseline, active_snapshot, approved_case_ids = await asyncio.gather(
        test_lab_store.golden_summary(tenant_id, bot_version_id),
        latest_run,
        test_lab_store.get_suite_baseline(tenant_id, bot_version_id),
        _active_snapshot(tenant_id, candidate_prompt_version_id),
        test_lab_store.list_approved_golden_ids(tenant_id, bot_version_id),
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
    if latest and latest.results:
        release_results = [
            item for item in latest.results
            if item.severity is not GoldenCaseSeverity.EXPERIMENTAL
        ]
        last_run_total = len(release_results)
        last_run_passed = sum(
            item.status is GoldenEvaluationStatus.PASSED for item in release_results
        )
        last_run_failed = sum(
            item.status in {GoldenEvaluationStatus.FAILED, GoldenEvaluationStatus.ERROR}
            for item in release_results
        )
    else:
        # Compatibility with runs saved before per-case results were persisted.
        last_run_total = latest.total if latest else 0
        last_run_passed = latest.passed if latest else 0
        last_run_failed = (latest.failed + latest.errored) if latest else 0
    quality_rate = quality_passed / quality_total if quality_total else 1.0
    violations: list[str] = []
    regression = (
        baseline_regression.compare(latest, baseline)
        if latest and baseline and latest.status is GoldenSuiteRunStatus.COMPLETED
        else None
    )
    snapshot_changes = _snapshot_changes(latest.snapshot if latest else None, active_snapshot)
    tenant_snapshot_changes = _snapshot_changes(
        latest.snapshot if latest else None, active_snapshot, _TENANT_SNAPSHOT_FIELDS
    )
    platform_snapshot_changes = _snapshot_changes(
        latest.snapshot if latest else None, active_snapshot, _PLATFORM_SNAPSHOT_FIELDS
    )
    snapshot_matches_active = bool(latest and not snapshot_changes)
    latest_release_case_ids = (
        {
            item.golden_case_id for item in latest.results
            if item.severity is not GoldenCaseSeverity.EXPERIMENTAL
        }
        if latest and latest.results
        else set(latest.case_ids) if latest else set()
    )
    case_set_matches_current = bool(
        latest and latest_release_case_ids == approved_case_ids
    )
    if latest and latest.status is GoldenSuiteRunStatus.COMPLETED:
        if critical_passed != len(critical):
            violations.append("All critical Golden Cases must pass")
        if quality_rate < QUALITY_MIN_PASS_RATE:
            violations.append(f"Quality pass rate must be at least {QUALITY_MIN_PASS_RATE:.0%}")
        if baseline is None:
            violations.append("An Owner-approved Golden Suite baseline is required")
        elif regression and not regression.passed:
            violations.extend(regression.violations)
        if not snapshot_matches_active:
            violations.append(
                f'{", ".join(snapshot_changes)} changed after the latest evaluation; run the saved questions again'
            )
        if not case_set_matches_current:
            violations.append(
                "Approved Golden Case set changed after the latest evaluation; run and approve a new baseline"
            )
    release_ready = bool(
        suite_ready and latest and latest.total > 0
        and latest.status is GoldenSuiteRunStatus.COMPLETED
        and baseline is not None
        and regression is not None and regression.passed
        and snapshot_matches_active
        and case_set_matches_current
        and not violations
    )
    return {
        "total": total,
        "draft": counts["draft"],
        "approved": counts["approved"],
        "suite_ready": suite_ready,
        "release_ready": release_ready,
        "latest_run_id": latest.id if latest else None,
        "last_run_total": last_run_total,
        "last_run_passed": last_run_passed,
        "last_run_failed": last_run_failed,
        "last_run_at": latest.created_at if latest else None,
        "critical_total": len(critical),
        "critical_passed": critical_passed,
        "quality_total": quality_total,
        "quality_passed": quality_passed,
        "quality_pass_rate": quality_rate,
        "quality_min_pass_rate": QUALITY_MIN_PASS_RATE,
        "baseline_id": baseline.id if baseline else None,
        "baseline_run_id": baseline.run_id if baseline else None,
        "baseline_approved_by": baseline.approved_by if baseline else None,
        "baseline_approved_at": baseline.approved_at if baseline else None,
        "regression": regression,
        "snapshot_matches_active": snapshot_matches_active,
        "snapshot_changes": snapshot_changes,
        "tenant_snapshot_changes": tenant_snapshot_changes,
        "platform_snapshot_changes": platform_snapshot_changes,
        "case_set_matches_current": case_set_matches_current,
        "gate_violations": violations,
    }
