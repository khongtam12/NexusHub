from __future__ import annotations

import asyncio
from datetime import datetime, timezone
from uuid import UUID, uuid4

from app.application import test_lab
from app.domain.evaluation.test_lab import (
    GoldenCase,
    GoldenCaseEvaluation,
    GoldenCaseStatus,
    GoldenEvaluationStatus,
    GoldenSuiteRun,
    TestLabRunSpec,
)
from app.infrastructure.persistence import test_lab_store

MAX_SUITE_CASES = 50
MAX_CONCURRENCY = 3


async def _evaluate(tenant_id: UUID, case: GoldenCase) -> GoldenCaseEvaluation:
    try:
        result = await test_lab.run(tenant_id, TestLabRunSpec(question=case.question))
    except Exception as exc:
        return GoldenCaseEvaluation(
            golden_case_id=case.id,
            status=GoldenEvaluationStatus.ERROR,
            expected_behavior=case.expected_behavior,
            expected_document_ids=case.expected_document_ids,
            reason=f"{type(exc).__name__}: {exc}",
        )
    actual_documents = list(dict.fromkeys(citation.document_id for citation in result.citations))
    behavior_matches = result.outcome is case.expected_behavior
    sources_match = set(case.expected_document_ids).issubset(actual_documents)
    passed = behavior_matches and sources_match
    return GoldenCaseEvaluation(
        golden_case_id=case.id,
        status=GoldenEvaluationStatus.PASSED if passed else GoldenEvaluationStatus.FAILED,
        expected_behavior=case.expected_behavior,
        actual_behavior=result.outcome,
        expected_document_ids=case.expected_document_ids,
        actual_document_ids=actual_documents,
        behavior_matches=behavior_matches,
        sources_match=sources_match,
        reason=result.reason,
    )


async def run(tenant_id: UUID, bot_version_id: UUID, actor: str) -> GoldenSuiteRun:
    cases = await test_lab_store.list_goldens(
        tenant_id, bot_version_id, limit=MAX_SUITE_CASES + 1, status=GoldenCaseStatus.APPROVED
    )
    if not cases:
        raise ValueError("No approved Golden Cases are available")
    if len(cases) > MAX_SUITE_CASES:
        raise ValueError(f"Golden suite exceeds the {MAX_SUITE_CASES}-case synchronous limit")
    semaphore = asyncio.Semaphore(MAX_CONCURRENCY)

    async def bounded(case: GoldenCase) -> GoldenCaseEvaluation:
        async with semaphore:
            return await _evaluate(tenant_id, case)

    results = list(await asyncio.gather(*(bounded(case) for case in cases)))
    suite_run = GoldenSuiteRun(
        id=uuid4(), tenant_id=tenant_id, bot_version_id=bot_version_id,
        total=len(results),
        passed=sum(item.status is GoldenEvaluationStatus.PASSED for item in results),
        failed=sum(item.status is GoldenEvaluationStatus.FAILED for item in results),
        errored=sum(item.status is GoldenEvaluationStatus.ERROR for item in results),
        results=results, created_by=actor, created_at=datetime.now(timezone.utc),
    )
    return await test_lab_store.save_suite_run(suite_run)
