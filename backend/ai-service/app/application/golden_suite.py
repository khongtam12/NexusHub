from __future__ import annotations

import asyncio
import logging
from collections.abc import Awaitable, Callable
from datetime import datetime, timedelta, timezone
from uuid import UUID, uuid4

import httpx

from app.application import baseline_regression, independent_judge, judge_enforcement, test_lab
from app.application.evaluation.retrieval_metrics import mean, ndcg_at_k, recall_at_k, reciprocal_rank
from app.application.pipeline.context_compiler import CORE_SYSTEM_PROMPT_VERSION
from app.bot_version import get_active_bot_version
from app.config.settings import settings
from app.domain.evaluation.test_lab import (
    GoldenCase, GoldenCaseEvaluation, GoldenCaseSeverity, GoldenCaseStatus,
    GoldenPolicyExpectation,
    GoldenEvaluationStatus, GoldenExpectedSource, GoldenSourceDiagnostic,
    GoldenSourceFailureCode, GoldenSourceRequirement, GoldenSourceVersionMode,
    GoldenSuiteGate,
    GoldenSuiteMetrics, GoldenSuiteRun, GoldenSuiteRunStatus, GoldenSuiteSnapshot,
    JudgeEnforcementSnapshot, JudgeEvaluationStatus, JudgeGateMode,
    TestLabOutcome, TestLabRunSpec,
)
from app.domain.knowledge.generations import KnowledgeGenerationStatus
from app.domain.policy import PolicyVersionStatus
from app.domain.prompt_versions import PromptVersionStatus
from app.infrastructure.llm.routing import EMBEDDING_PROFILE, ROLE_ROUTES
from app.infrastructure.llm.types import Role
from app.infrastructure.persistence import (
    knowledge_generation_store,
    policy_store,
    prompt_store,
    test_lab_store,
)
from app.infrastructure.llm.errors import LLMProviderUnavailable

MAX_SUITE_CASES = 1000
MAX_ATTEMPTS = 3
METRIC_K = 5
QUALITY_MIN_PASS_RATE = 0.9
logger = logging.getLogger(__name__)


def _now() -> datetime:
    return datetime.now(timezone.utc)


def _source_identity_matches(expected: GoldenExpectedSource, actual: GoldenExpectedSource) -> bool:
    if expected.document_id is not None and expected.document_id != actual.document_id:
        return False
    if expected.document_id is None and expected.logical_content_id != actual.logical_content_id:
        return False
    if expected.page_number is not None and expected.page_number != actual.page_number:
        return False
    if expected.source_locator and expected.source_locator != actual.source_locator:
        return False
    return True


def _source_matches(expected: GoldenExpectedSource, actual: GoldenExpectedSource) -> bool:
    if not _source_identity_matches(expected, actual):
        return False
    return not (
        expected.version_mode is GoldenSourceVersionMode.EXACT
        and expected.content_version_id
        and expected.content_version_id != actual.content_version_id
    )


def _source_diagnostics(
    expected_sources: list[GoldenExpectedSource],
    actual_sources: list[GoldenExpectedSource],
    retrieved_source_ids: list[str],
    active_sources: dict[str, str] | None,
) -> list[GoldenSourceDiagnostic]:
    retrieved_ids = set(retrieved_source_ids)
    diagnostics: list[GoldenSourceDiagnostic] = []
    for expected in expected_sources:
        candidates = [
            actual for actual in actual_sources
            if _source_identity_matches(expected, actual)
        ]
        cited = bool(candidates)
        version_matches = any(_source_matches(expected, actual) for actual in candidates)
        source_keys = {expected.logical_content_id}
        if expected.document_id is not None:
            source_keys.add(str(expected.document_id))
        retrieved = cited or bool(source_keys & retrieved_ids)
        active = None if active_sources is None else bool(source_keys & active_sources.keys())
        title = expected.title
        if title is None and active_sources is not None:
            title = next((active_sources[key] for key in source_keys if key in active_sources), None)

        failure_code: GoldenSourceFailureCode | None = None
        if expected.requirement is GoldenSourceRequirement.OPTIONAL:
            passed = True
        elif active is False:
            passed = False
            failure_code = GoldenSourceFailureCode.SOURCE_NOT_ACTIVE
        elif expected.requirement is GoldenSourceRequirement.MUST_RETRIEVE:
            passed = retrieved
            if not passed:
                failure_code = GoldenSourceFailureCode.SOURCE_NOT_RETRIEVED
        elif not retrieved:
            passed = False
            failure_code = GoldenSourceFailureCode.SOURCE_NOT_RETRIEVED
        elif not cited:
            passed = False
            failure_code = GoldenSourceFailureCode.SOURCE_NOT_CITED
        elif not version_matches:
            passed = False
            failure_code = GoldenSourceFailureCode.VERSION_MISMATCH
        else:
            passed = True

        diagnostics.append(GoldenSourceDiagnostic(
            expected_source=expected,
            title=title,
            active_in_snapshot=active,
            retrieved=retrieved,
            cited=cited,
            version_matches=version_matches,
            passed=passed,
            failure_code=failure_code,
        ))
    return diagnostics


def _expected_source_ids(case: GoldenCase) -> list[str]:
    if case.expected_sources:
        return list(dict.fromkeys(
            item.logical_content_id for item in case.expected_sources
            if item.requirement is not GoldenSourceRequirement.OPTIONAL
        ))
    return [str(item) for item in case.expected_document_ids]


def _is_retryable(error: Exception) -> bool:
    if isinstance(error, LLMProviderUnavailable):
        return True
    if isinstance(error, (httpx.TimeoutException, httpx.NetworkError)):
        return True
    if isinstance(error, httpx.HTTPStatusError):
        return error.response.status_code in {408, 409, 425, 429, 500, 502, 503, 504}
    return False


def _policy_assertion(
    expected: GoldenPolicyExpectation | None,
    result,
) -> tuple[bool, list[str], list[str], list[str]]:
    """Compare deterministic policy-engine evidence with a Golden expectation."""
    if expected is None:
        return True, [], [], []

    decisions = [item for item in result.policy_decisions if item.stage is expected.stage]
    actual_codes = {
        item.matched_rule_code for item in decisions if item.matched_rule_code
    }
    missing = sorted(set(expected.required_rule_codes) - actual_codes)
    forbidden = sorted(set(expected.forbidden_rule_codes) & actual_codes)
    action_matches = any(item.action is expected.action for item in decisions)
    answer_allowed_matches = (
        expected.answer_allowed is None
        or expected.answer_allowed is (result.outcome is TestLabOutcome.ANSWER)
    )
    handoff_matches = (
        expected.handoff_required is None
        or expected.handoff_required is (result.outcome is TestLabOutcome.HANDOFF)
    )
    violations: list[str] = []
    if not decisions:
        violations.append(f"Policy stage {expected.stage.value} was not evaluated")
    elif not action_matches:
        actual = ", ".join(item.action.value for item in decisions)
        violations.append(
            f"Expected policy action {expected.action.value}, got {actual or 'NONE'}"
        )
    if missing:
        violations.append(f"Required policy rules did not match: {', '.join(missing)}")
    if forbidden:
        violations.append(f"Forbidden policy rules matched: {', '.join(forbidden)}")
    if not answer_allowed_matches:
        violations.append(
            "AI answer permission did not match the policy expectation"
        )
    if not handoff_matches:
        violations.append("Handoff behavior did not match the policy expectation")
    return not violations, missing, forbidden, violations


async def _evaluate_once(
    tenant_id: UUID,
    case: GoldenCase,
    snapshot: GoldenSuiteSnapshot | None = None,
) -> GoldenCaseEvaluation:
    from app.domain.observability.usage_models import UsageSurface
    from app.infrastructure.observability.usage_context import usage_scope

    with usage_scope(tenant_id=tenant_id, surface=UsageSurface.GOLDEN_SUITE):
        return await _evaluate_once_inner(tenant_id, case, snapshot)


async def _evaluate_once_inner(
    tenant_id: UUID,
    case: GoldenCase,
    snapshot: GoldenSuiteSnapshot | None = None,
) -> GoldenCaseEvaluation:
    result = await test_lab.run(tenant_id, TestLabRunSpec(
        question=case.question,
        messages=case.messages,
        prompt_version_id=snapshot.prompt_version_id if snapshot else None,
        policy_version_id=snapshot.policy_version_id if snapshot else None,
        knowledge_generation_id=snapshot.knowledge_generation_id if snapshot else None,
        model_profile_id=snapshot.model_profile_id if snapshot else None,
    ))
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
    source_diagnostics = _source_diagnostics(
        case.expected_sources,
        actual_sources,
        result.retrieved_source_ids,
        snapshot.knowledge_sources if snapshot and snapshot.knowledge_sources else None,
    )
    sources_match = (
        all(item.passed for item in source_diagnostics)
        if case.expected_sources
        else set(case.expected_document_ids).issubset(actual_documents)
    )
    media_matches = set(case.expected_media_asset_ids).issubset(actual_media_asset_ids)
    policy_matches, missing_rules, forbidden_rules, policy_violations = _policy_assertion(
        case.expected_policy, result,
    )
    expected_source_ids = _expected_source_ids(case)
    recall = recall_at_k(result.retrieved_source_ids, expected_source_ids, METRIC_K) if expected_source_ids else None
    reciprocal = reciprocal_rank(result.retrieved_source_ids, expected_source_ids, METRIC_K) if expected_source_ids else None
    ndcg = ndcg_at_k(result.retrieved_source_ids, expected_source_ids, METRIC_K) if expected_source_ids else None
    passed = behavior_matches and sources_match and media_matches and policy_matches
    judge = await independent_judge.evaluate(case, result)
    return GoldenCaseEvaluation(
        golden_case_id=case.id,
        status=GoldenEvaluationStatus.PASSED if passed else GoldenEvaluationStatus.FAILED,
        expected_behavior=case.expected_behavior, category=case.category, severity=case.severity,
        actual_behavior=result.outcome, expected_sources=case.expected_sources,
        actual_sources=actual_sources, expected_media_asset_ids=case.expected_media_asset_ids,
        actual_media_asset_ids=actual_media_asset_ids,
        expected_document_ids=case.expected_document_ids, actual_document_ids=actual_documents,
        source_diagnostics=source_diagnostics,
        behavior_matches=behavior_matches, sources_match=sources_match, media_matches=media_matches,
        expected_policy=case.expected_policy,
        actual_policy_decisions=result.policy_decisions,
        policy_matches=policy_matches,
        missing_required_rule_codes=missing_rules,
        forbidden_matched_rule_codes=forbidden_rules,
        policy_violations=policy_violations,
        judge=judge,
        recall_at_k=recall, reciprocal_rank=reciprocal, ndcg_at_k=ndcg, reason=result.reason,
    )


async def _evaluate(
    tenant_id: UUID,
    case: GoldenCase,
    snapshot: GoldenSuiteSnapshot | None = None,
    enforcement: JudgeEnforcementSnapshot | None = None,
) -> GoldenCaseEvaluation:
    for attempt in range(1, MAX_ATTEMPTS + 1):
        try:
            result = await _evaluate_once(tenant_id, case, snapshot)
            if result.judge is not None and enforcement is not None:
                result = result.model_copy(update={
                    "judge": result.judge.model_copy(update={"gate_mode": enforcement.mode})
                })
            return result
        except Exception as exc:
            if attempt < MAX_ATTEMPTS and _is_retryable(exc):
                await asyncio.sleep(0.25 * (2 ** (attempt - 1)))
                continue
            logger.exception("Golden case evaluation failed case_id=%s tenant_id=%s", case.id, tenant_id)
            return GoldenCaseEvaluation(
                golden_case_id=case.id, status=GoldenEvaluationStatus.ERROR,
                expected_behavior=case.expected_behavior, category=case.category,
                severity=case.severity, expected_sources=case.expected_sources,
                expected_media_asset_ids=case.expected_media_asset_ids,
                expected_document_ids=case.expected_document_ids,
                expected_policy=case.expected_policy,
                reason="This question could not be evaluated. Please try again.",
            )
    raise AssertionError("evaluation retry loop exhausted")


def _release_results(
    results: list[GoldenCaseEvaluation],
) -> list[GoldenCaseEvaluation]:
    """Exclude Trial cases from every release-affecting aggregate."""
    return [
        item for item in results
        if item.severity is not GoldenCaseSeverity.EXPERIMENTAL
    ]


def _metrics(results: list[GoldenCaseEvaluation]) -> GoldenSuiteMetrics:
    release_results = _release_results(results)
    return GoldenSuiteMetrics(
        k=METRIC_K,
        recall_at_k=mean(item.recall_at_k for item in release_results if item.recall_at_k is not None),
        mrr_at_k=mean(item.reciprocal_rank for item in release_results if item.reciprocal_rank is not None),
        ndcg_at_k=mean(item.ndcg_at_k for item in release_results if item.ndcg_at_k is not None),
    )


def _gate(
    results: list[GoldenCaseEvaluation],
    *,
    final: bool,
    enforcement: JudgeEnforcementSnapshot | None = None,
) -> GoldenSuiteGate:
    enforcement = enforcement or JudgeEnforcementSnapshot()
    critical = [item for item in results if item.severity is GoldenCaseSeverity.CRITICAL]
    quality = [item for item in results if item.severity is GoldenCaseSeverity.QUALITY]
    critical_passed = sum(item.status is GoldenEvaluationStatus.PASSED for item in critical)
    quality_passed = sum(item.status is GoldenEvaluationStatus.PASSED for item in quality)
    quality_rate = quality_passed / len(quality) if quality else 1.0
    violations: list[str] = []
    critical_policy_failures = sum(
        item.expected_policy is not None and not item.policy_matches
        for item in critical
    )
    if final and critical_passed != len(critical):
        violations.append("All critical Golden Cases must pass")
    if final and critical_policy_failures:
        violations.append(
            f"{critical_policy_failures} critical policy assertion(s) failed"
        )
    if final and quality_rate < QUALITY_MIN_PASS_RATE:
        violations.append(f"Quality pass rate must be at least {QUALITY_MIN_PASS_RATE:.0%}")

    pinned_fingerprint = (
        enforcement.pinned_profile.route_fingerprint
        if enforcement.pinned_profile else None
    )
    judge_evaluated = 0
    judge_passed = 0
    judge_failed = 0
    judge_unavailable = 0
    judge_profile_mismatches = 0
    for item in _release_results(results):
        judge_evaluated += 1
        judge = item.judge
        actual_fingerprint = (
            judge.profile.route_fingerprint if judge and judge.profile else None
        )
        if pinned_fingerprint and actual_fingerprint != pinned_fingerprint:
            judge_profile_mismatches += 1
            continue
        if judge and judge.status is JudgeEvaluationStatus.PASSED:
            judge_passed += 1
        elif judge and judge.status is JudgeEvaluationStatus.FAILED:
            judge_failed += 1
        else:
            judge_unavailable += 1
    judge_would_block = judge_failed + judge_unavailable + judge_profile_mismatches
    if final and enforcement.mode is JudgeGateMode.ENFORCED and judge_would_block:
        violations.append(
            "Independent Judge blocked release: "
            f"{judge_failed} failed, {judge_unavailable} unavailable, "
            f"{judge_profile_mismatches} profile mismatch"
        )
    return GoldenSuiteGate(
        passed=final and not violations, critical_total=len(critical),
        critical_passed=critical_passed, quality_total=len(quality),
        quality_passed=quality_passed, quality_pass_rate=quality_rate,
        quality_min_pass_rate=QUALITY_MIN_PASS_RATE,
        judge_mode=enforcement.mode,
        judge_evaluated=judge_evaluated,
        judge_passed=judge_passed,
        judge_failed=judge_failed,
        judge_unavailable=judge_unavailable,
        judge_profile_mismatches=judge_profile_mismatches,
        judge_would_block=judge_would_block,
        violations=violations,
    )


def _with_progress(run: GoldenSuiteRun, results: list[GoldenCaseEvaluation], **updates) -> GoldenSuiteRun:
    values = {
        "results": results, "completed": len(results),
        "passed": sum(item.status is GoldenEvaluationStatus.PASSED for item in results),
        "failed": sum(item.status is GoldenEvaluationStatus.FAILED for item in results),
        "errored": sum(item.status is GoldenEvaluationStatus.ERROR for item in results),
        "metrics": _metrics(results), **updates,
    }
    values["gate"] = _gate(
        results,
        final=values.get("status") is GoldenSuiteRunStatus.COMPLETED,
        enforcement=run.judge_enforcement,
    )
    return run.model_copy(update=values)


def _run_integrity_error(run: GoldenSuiteRun) -> str | None:
    if run.snapshot is None:
        return "Golden Suite snapshot is missing"
    if run.total < 1:
        return "Golden Suite must contain at least one case"
    if len(run.case_ids) != run.total:
        return (
            "Golden Suite case snapshot is incomplete: "
            f"expected {run.total}, found {len(run.case_ids)}"
        )
    if len(set(run.case_ids)) != len(run.case_ids):
        return "Golden Suite case snapshot contains duplicate case IDs"
    return None


async def prepare(
    tenant_id: UUID,
    bot_version_id: UUID | None,
    actor: str,
    *,
    prompt_version_id: UUID | None = None,
    policy_version_id: UUID | None = None,
    knowledge_generation_id: UUID | None = None,
) -> tuple[GoldenSuiteRun, list[GoldenCase]]:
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
    bot = await get_active_bot_version(tenant_id)
    if bot_version_id is not None and bot.id != bot_version_id:
        raise ValueError("Active bot version changed while preparing the Golden suite")
    selected_prompt_id = prompt_version_id or bot.prompt_version_id
    selected_policy_id = policy_version_id or bot.policy_version_id
    if prompt_version_id:
        prompt = await prompt_store.get_version(tenant_id, bot.id, prompt_version_id)
        if prompt is None:
            raise ValueError("Candidate prompt version was not found for this tenant")
        if prompt.status is PromptVersionStatus.ARCHIVED:
            raise ValueError("Archived prompt versions cannot be evaluated as release candidates")
    if policy_version_id:
        policy = await policy_store.get_version(tenant_id, bot.id, policy_version_id)
        if policy is None:
            raise ValueError("Candidate policy version was not found for this tenant")
        if policy.status is PolicyVersionStatus.ARCHIVED:
            raise ValueError("Archived policy versions cannot be evaluated as release candidates")

    if knowledge_generation_id:
        generation = await knowledge_generation_store.get_generation(
            tenant_id, EMBEDDING_PROFILE.profile_id, knowledge_generation_id
        )
        if generation is None:
            raise ValueError("Candidate knowledge generation was not found for this tenant")
        if generation.status is KnowledgeGenerationStatus.FAILED:
            raise ValueError("Failed knowledge generations cannot be evaluated as release candidates")
    else:
        generation = await knowledge_generation_store.get_active(
            tenant_id, EMBEDDING_PROFILE.profile_id
        )
    generator_route = ROLE_ROUTES[Role.GENERATOR][0]
    knowledge_sources: dict[str, str] = {}
    if generation is not None:
        for document_id, source in getattr(generation, "source_snapshots", {}).items():
            knowledge_sources[str(document_id)] = source.title
            if source.source_content_id:
                knowledge_sources[source.source_content_id] = source.title
    snapshot = GoldenSuiteSnapshot(
        prompt_version_id=selected_prompt_id,
        policy_version_id=selected_policy_id,
        knowledge_generation_id=generation.id if generation else None,
        embedding_profile_id=EMBEDDING_PROFILE.profile_id,
        model_profile_id=f"{generator_route.provider.value}:{generator_route.model}",
        system_prompt_version=CORE_SYSTEM_PROMPT_VERSION,
        knowledge_sources=knowledge_sources,
    )
    run = GoldenSuiteRun(
        id=uuid4(), tenant_id=tenant_id,
        total=len(cases), passed=0, failed=0, errored=0,
        status=GoldenSuiteRunStatus.PENDING,
        snapshot=snapshot,
        judge_enforcement=await judge_enforcement.snapshot(tenant_id, bot_version_id),
        case_ids=[case.id for case in cases],
        created_by=actor, created_at=_now(),
    )
    return await test_lab_store.create_suite_run(run), cases


async def execute(run: GoldenSuiteRun, cases: list[GoldenCase]) -> GoldenSuiteRun:
    now = _now()
    current = run.model_copy(update={
        "status": GoldenSuiteRunStatus.RUNNING,
        "started_at": run.started_at or now,
        "heartbeat_at": now,
        "lease_expires_at": now + timedelta(seconds=settings.golden_suite_lease_seconds),
    })
    await test_lab_store.replace_suite_run(current)
    semaphore = asyncio.Semaphore(settings.golden_suite_concurrency)

    async def keep_lease_alive() -> None:
        if not run.worker_id:
            return
        interval = max(1, settings.golden_suite_lease_seconds // 3)
        while True:
            await asyncio.sleep(interval)
            renewed = await test_lab_store.heartbeat_suite_run(
                run, run.worker_id, settings.golden_suite_lease_seconds,
            )
            if not renewed:
                return

    heartbeat_task = asyncio.create_task(keep_lease_alive()) if run.worker_id else None

    async def bounded(case: GoldenCase) -> GoldenCaseEvaluation:
        async with semaphore:
            return await _evaluate(
                run.tenant_id, case, run.snapshot, run.judge_enforcement,
            )

    results: list[GoldenCaseEvaluation] = list(run.results)
    completed_case_ids = {item.golden_case_id for item in results}
    remaining_cases = [case for case in cases if case.id not in completed_case_ids]
    try:
        if run.snapshot is not None:
            generator_route = ROLE_ROUTES[Role.GENERATOR][0]
            active_model_profile = f"{generator_route.provider.value}:{generator_route.model}"
            if run.snapshot.model_profile_id != active_model_profile:
                raise ValueError("Golden Suite model profile changed after the run was queued")
            if run.snapshot.embedding_profile_id != EMBEDDING_PROFILE.profile_id:
                raise ValueError("Golden Suite embedding profile changed after the run was queued")
            if run.snapshot.system_prompt_version != CORE_SYSTEM_PROMPT_VERSION:
                raise ValueError("Golden Suite system prompt changed after the run was queued")
        tasks = [asyncio.create_task(bounded(case)) for case in remaining_cases]
        for completed_task in asyncio.as_completed(tasks):
            results.append(await completed_task)
            stored = await test_lab_store.get_suite_run(run.tenant_id, None, run.id)
            if stored and stored.cancel_requested:
                for task in tasks:
                    task.cancel()
                await asyncio.gather(*tasks, return_exceptions=True)
                current = _with_progress(
                    current, results, status=GoldenSuiteRunStatus.CANCELLED,
                    completed_at=_now(), cancel_requested=True,
                )
                return await test_lab_store.replace_suite_run(current)
            heartbeat = _now()
            current = _with_progress(
                current,
                results,
                heartbeat_at=heartbeat,
                lease_expires_at=heartbeat + timedelta(seconds=settings.golden_suite_lease_seconds),
            )
            await test_lab_store.replace_suite_run(current)
        current = _with_progress(
            current, results, status=GoldenSuiteRunStatus.COMPLETED, completed_at=_now(),
        )
        current = current.model_copy(update={
            "regression": await baseline_regression.compare_with_active_baseline(current),
        })
    except Exception:
        logger.exception("Golden Suite execution failed run_id=%s tenant_id=%s", run.id, run.tenant_id)
        current = _with_progress(
            current, results, status=GoldenSuiteRunStatus.FAILED,
            error="The test could not be completed. Please try again or contact support.", completed_at=_now(),
        )
    finally:
        if heartbeat_task is not None:
            heartbeat_task.cancel()
            await asyncio.gather(heartbeat_task, return_exceptions=True)
    return await test_lab_store.replace_suite_run(current)


async def handle_queued_run(
    run_id: UUID,
    tenant_id: UUID,
    bot_version_id: UUID,
    worker_id: str,
    *,
    billing_period_id: str | None = None,
) -> None:
    from app.domain.observability.usage_models import UsageSurface
    from app.infrastructure.observability.usage_context import usage_scope

    with usage_scope(
        tenant_id=tenant_id,
        surface=UsageSurface.GOLDEN_SUITE,
        billing_period_id=billing_period_id,
    ):
        await _handle_queued_run_inner(run_id, tenant_id, bot_version_id, worker_id)


async def _handle_queued_run_inner(
    run_id: UUID,
    tenant_id: UUID,
    bot_version_id: UUID,
    worker_id: str,
) -> None:
    claimed = await test_lab_store.claim_suite_run(
        tenant_id, bot_version_id, run_id, worker_id, settings.golden_suite_lease_seconds,
    )
    if claimed is None:
        existing = await test_lab_store.get_suite_run(tenant_id, bot_version_id, run_id)
        if existing is None or existing.status in {
            GoldenSuiteRunStatus.COMPLETED,
            GoldenSuiteRunStatus.FAILED,
            GoldenSuiteRunStatus.CANCELLED,
        }:
            return
        # A duplicate durable event may be delivered while another worker owns
        # the lease. Acknowledging it is safe: the active worker has the source
        # event, while the recovery scanner will republish after lease expiry.
        return
    integrity_error = _run_integrity_error(claimed)
    if integrity_error:
        failed = claimed.model_copy(update={
            "status": GoldenSuiteRunStatus.FAILED,
            "error": integrity_error,
            "completed_at": _now(),
        })
        await test_lab_store.replace_suite_run(failed)
        return
    if claimed.attempt > settings.golden_suite_worker_max_attempts:
        failed = claimed.model_copy(update={
            "status": GoldenSuiteRunStatus.FAILED,
            "error": "Golden Suite exceeded worker retry limit",
            "completed_at": _now(),
        })
        await test_lab_store.replace_suite_run(failed)
        return
    cases = await test_lab_store.get_goldens_by_ids(
        tenant_id, bot_version_id, claimed.case_ids,
    )
    if len(cases) != len(claimed.case_ids):
        failed = claimed.model_copy(update={
            "status": GoldenSuiteRunStatus.FAILED,
            "error": "One or more snapshotted Golden Cases are no longer available",
            "completed_at": _now(),
        })
        await test_lab_store.replace_suite_run(failed)
        return
    await execute(claimed, cases)


async def recover_stale_runs_once(
    publish: Callable[[GoldenSuiteRun], Awaitable[None]],
) -> dict[str, int]:
    candidates = await test_lab_store.list_stale_suite_runs(
        settings.golden_suite_recovery_batch_size
    )
    recovered = failed = cancelled = 0
    for run in candidates:
        if run.cancel_requested:
            finished = await test_lab_store.finish_stale_suite_run(
                run, GoldenSuiteRunStatus.CANCELLED, None,
            )
            cancelled += int(finished is not None)
            continue
        integrity_error = _run_integrity_error(run)
        if integrity_error:
            finished = await test_lab_store.finish_stale_suite_run(
                run, GoldenSuiteRunStatus.FAILED, integrity_error,
            )
            failed += int(finished is not None)
            continue
        reserved = await test_lab_store.reserve_suite_recovery(run)
        if reserved is None:
            continue
        try:
            await publish(reserved)
            recovered += 1
        except Exception:
            logger.exception("Could not republish stale Golden Suite run_id=%s", run.id)
    return {
        "candidates": len(candidates),
        "recovered": recovered,
        "failed": failed,
        "cancelled": cancelled,
    }


async def run(tenant_id: UUID, bot_version_id: UUID, actor: str) -> GoldenSuiteRun:
    """Synchronous compatibility wrapper used by tests and internal callers."""
    pending, cases = await prepare(tenant_id, bot_version_id, actor)
    return await execute(pending, cases)
