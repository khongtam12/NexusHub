from __future__ import annotations

import asyncio
from datetime import datetime, timezone
from uuid import UUID, uuid4

import httpx

from app.application import test_lab
from app.application.evaluation.retrieval_metrics import mean, ndcg_at_k, recall_at_k, reciprocal_rank
from app.domain.evaluation.test_lab import (
    GoldenCase, GoldenCaseEvaluation, GoldenCaseSeverity, GoldenCaseStatus,
    GoldenEvaluationStatus, GoldenExpectedSource, GoldenSuiteGate,
    GoldenSuiteMetrics, GoldenSuiteRun, GoldenSuiteRunStatus, TestLabRunSpec,
)
from app.infrastructure.persistence import test_lab_store
from app.infrastructure.llm.errors import LLMProviderUnavailable

MAX_SUITE_CASES = 1000
MAX_ATTEMPTS = 3
METRIC_K = 5
QUALITY_MIN_PASS_RATE = 0.9


def _now() -> datetime:
    return datetime.now(timezone.utc)


def _source_matches(expected: GoldenExpectedSource, actual: GoldenExpectedSource) -> bool:
    if expected.document_id is not None and expected.document_id != actual.document_id:
        return False
    if expected.document_id is None and expected.logical_content_id != actual.logical_content_id:
        return False
    if expected.content_version_id and expected.content_version_id != actual.content_version_id:
        return False
    if expected.page_number is not None and expected.page_number != actual.page_number:
        return False
    if expected.source_locator and expected.source_locator != actual.source_locator:
        return False
    return True


def _expected_source_ids(case: GoldenCase) -> list[str]:
    if case.expected_sources:
        return list(dict.fromkeys(item.logical_content_id for item in case.expected_sources))
    return [str(item) for item in case.expected_document_ids]


def _is_retryable(error: Exception) -> bool:
    if isinstance(error, LLMProviderUnavailable):
        return True
    if isinstance(error, (httpx.TimeoutException, httpx.NetworkError)):
        return True
    if isinstance(error, httpx.HTTPStatusError):
        return error.response.status_code in {408, 409, 425, 429, 500, 502, 503, 504}
    return False


async def _evaluate_once(tenant_id: UUID, case: GoldenCase) -> GoldenCaseEvaluation:
    result = await test_lab.run(tenant_id, TestLabRunSpec(question=case.question, messages=case.messages))
    actual_documents = list(dict.fromkeys(citation.document_id for citation in result.citations))
    actual_sources = list({
        (
            citation.logical_content_id or str(citation.document_id), citation.content_version_id,
            citation.document_id, citation.page_number, citation.source_locator,
        ): GoldenExpectedSource(
            logical_content_id=citation.logical_content_id or str(citation.document_id),
            content_version_id=citation.content_version_id, document_id=citation.document_id,
            page_number=citation.page_number, source_locator=citation.source_locator,
        )
        for citation in result.citations
    }.values())
    actual_media_asset_ids = list(dict.fromkeys(item.asset_id for item in result.media))
    behavior_matches = result.outcome is case.expected_behavior
    sources_match = (
        all(any(_source_matches(expected, actual) for actual in actual_sources)
            for expected in case.expected_sources)
        if case.expected_sources
        else set(case.expected_document_ids).issubset(actual_documents)
    )
    media_matches = set(case.expected_media_asset_ids).issubset(actual_media_asset_ids)
    expected_source_ids = _expected_source_ids(case)
    recall = recall_at_k(result.retrieved_source_ids, expected_source_ids, METRIC_K) if expected_source_ids else None
    reciprocal = reciprocal_rank(result.retrieved_source_ids, expected_source_ids, METRIC_K) if expected_source_ids else None
    ndcg = ndcg_at_k(result.retrieved_source_ids, expected_source_ids, METRIC_K) if expected_source_ids else None
    passed = behavior_matches and sources_match and media_matches
    return GoldenCaseEvaluation(
        golden_case_id=case.id,
        status=GoldenEvaluationStatus.PASSED if passed else GoldenEvaluationStatus.FAILED,
        expected_behavior=case.expected_behavior, category=case.category, severity=case.severity,
        actual_behavior=result.outcome, expected_sources=case.expected_sources,
        actual_sources=actual_sources, expected_media_asset_ids=case.expected_media_asset_ids,
        actual_media_asset_ids=actual_media_asset_ids,
        expected_document_ids=case.expected_document_ids, actual_document_ids=actual_documents,
        behavior_matches=behavior_matches, sources_match=sources_match, media_matches=media_matches,
        recall_at_k=recall, reciprocal_rank=reciprocal, ndcg_at_k=ndcg, reason=result.reason,
    )


async def _evaluate(tenant_id: UUID, case: GoldenCase) -> GoldenCaseEvaluation:
    for attempt in range(1, MAX_ATTEMPTS + 1):
        try:
            return await _evaluate_once(tenant_id, case)
        except Exception as exc:
            if attempt < MAX_ATTEMPTS and _is_retryable(exc):
                await asyncio.sleep(0.25 * (2 ** (attempt - 1)))
                continue
            return GoldenCaseEvaluation(
                golden_case_id=case.id, status=GoldenEvaluationStatus.ERROR,
                expected_behavior=case.expected_behavior, category=case.category,
                severity=case.severity, expected_sources=case.expected_sources,
                expected_media_asset_ids=case.expected_media_asset_ids,
                expected_document_ids=case.expected_document_ids,
                reason=f"{type(exc).__name__}: {exc}",
            )
    raise AssertionError("evaluation retry loop exhausted")


def _metrics(results: list[GoldenCaseEvaluation]) -> GoldenSuiteMetrics:
    return GoldenSuiteMetrics(
        k=METRIC_K,
        recall_at_k=mean(item.recall_at_k for item in results if item.recall_at_k is not None),
        mrr_at_k=mean(item.reciprocal_rank for item in results if item.reciprocal_rank is not None),
        ndcg_at_k=mean(item.ndcg_at_k for item in results if item.ndcg_at_k is not None),
    )


def _gate(results: list[GoldenCaseEvaluation], *, final: bool) -> GoldenSuiteGate:
    critical = [item for item in results if item.severity is GoldenCaseSeverity.CRITICAL]
    quality = [item for item in results if item.severity is GoldenCaseSeverity.QUALITY]
    critical_passed = sum(item.status is GoldenEvaluationStatus.PASSED for item in critical)
    quality_passed = sum(item.status is GoldenEvaluationStatus.PASSED for item in quality)
    quality_rate = quality_passed / len(quality) if quality else 1.0
    violations: list[str] = []
    if final and critical_passed != len(critical):
        violations.append("All critical Golden Cases must pass")
    if final and quality_rate < QUALITY_MIN_PASS_RATE:
        violations.append(f"Quality pass rate must be at least {QUALITY_MIN_PASS_RATE:.0%}")
    return GoldenSuiteGate(
        passed=final and not violations, critical_total=len(critical),
        critical_passed=critical_passed, quality_total=len(quality),
        quality_passed=quality_passed, quality_pass_rate=quality_rate,
        quality_min_pass_rate=QUALITY_MIN_PASS_RATE, violations=violations,
    )


def _with_progress(run: GoldenSuiteRun, results: list[GoldenCaseEvaluation], **updates) -> GoldenSuiteRun:
    values = {
        "results": results, "completed": len(results),
        "passed": sum(item.status is GoldenEvaluationStatus.PASSED for item in results),
        "failed": sum(item.status is GoldenEvaluationStatus.FAILED for item in results),
        "errored": sum(item.status is GoldenEvaluationStatus.ERROR for item in results),
        "metrics": _metrics(results), **updates,
    }
    values["gate"] = _gate(results, final=values.get("status") is GoldenSuiteRunStatus.COMPLETED)
    return run.model_copy(update=values)


async def prepare(tenant_id: UUID, bot_version_id: UUID, actor: str) -> tuple[GoldenSuiteRun, list[GoldenCase]]:
    latest = await test_lab_store.latest_suite_run(tenant_id, bot_version_id)
    if latest and latest.status in {GoldenSuiteRunStatus.PENDING, GoldenSuiteRunStatus.RUNNING}:
        raise ValueError("A Golden suite run is already in progress")
    cases = await test_lab_store.list_goldens(
        tenant_id, bot_version_id, limit=MAX_SUITE_CASES + 1, status=GoldenCaseStatus.APPROVED,
    )
    if not cases:
        raise ValueError("No approved Golden Cases are available")
    if len(cases) > MAX_SUITE_CASES:
        raise ValueError(f"Golden suite exceeds the {MAX_SUITE_CASES}-case limit")
    run = GoldenSuiteRun(
        id=uuid4(), tenant_id=tenant_id, bot_version_id=bot_version_id,
        total=len(cases), passed=0, failed=0, errored=0,
        status=GoldenSuiteRunStatus.PENDING,
        created_by=actor, created_at=_now(),
    )
    return await test_lab_store.create_suite_run(run), cases


async def execute(run: GoldenSuiteRun, cases: list[GoldenCase]) -> GoldenSuiteRun:
    current = run.model_copy(update={"status": GoldenSuiteRunStatus.RUNNING, "started_at": _now()})
    await test_lab_store.replace_suite_run(current)
    semaphore = asyncio.Semaphore(MAX_CONCURRENCY)

    async def bounded(case: GoldenCase) -> GoldenCaseEvaluation:
        async with semaphore:
            return await _evaluate(run.tenant_id, case)

    results: list[GoldenCaseEvaluation] = []
    try:
        tasks = [asyncio.create_task(bounded(case)) for case in cases]
        for completed_task in asyncio.as_completed(tasks):
            results.append(await completed_task)
            current = _with_progress(current, results)
            await test_lab_store.replace_suite_run(current)
        current = _with_progress(
            current, results, status=GoldenSuiteRunStatus.COMPLETED, completed_at=_now(),
        )
    except Exception as exc:
        current = _with_progress(
            current, results, status=GoldenSuiteRunStatus.FAILED,
            error=f"{type(exc).__name__}: {exc}", completed_at=_now(),
        )
    return await test_lab_store.replace_suite_run(current)


async def run(tenant_id: UUID, bot_version_id: UUID, actor: str) -> GoldenSuiteRun:
    """Synchronous compatibility wrapper used by tests and internal callers."""
    pending, cases = await prepare(tenant_id, bot_version_id, actor)
    return await execute(pending, cases)
