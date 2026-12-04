from __future__ import annotations

import asyncio
from datetime import datetime, timezone
from types import SimpleNamespace
from uuid import UUID, uuid4

import pytest
from fastapi import HTTPException

from app.api.routers import test_lab
from app.application import golden_suite
from app.infrastructure.persistence import test_lab_store
from app.api.contracts.test_lab import TestLabRunRequest as LabRunRequest
from app.domain.evaluation.test_lab import (
    GoldenCase,
    GoldenCaseCategory,
    GoldenCaseEvaluation,
    GoldenCaseSeverity,
    GoldenCaseStatus,
    GoldenEvaluationStatus,
    GoldenExpectedSource,
    GoldenSourceFailureCode,
    GoldenSourceRequirement,
    GoldenSourceVersionMode,
    GoldenPolicyExpectation,
    GoldenSuiteRun,
    GoldenSuiteRunStatus,
    GoldenSuiteSnapshot,
    HumanJudgeDecision,
    JudgeDisagreementReason,
    JudgeEvaluationStatus,
    JudgeReviewVerdict,
    PolicyAssertionAction,
    TestLabFeedback as Feedback,
    TestLabOutcome as LabOutcome,
    TestLabPolicyDecision as PolicyDecision,
    TestLabResult as LabRunResponse,
    TestLabRunRecord as LabRunRecord,
    TestLabRunSpec as LabRunSpec,
)
from app.domain.policy import PolicyStage
from app.domain.pipeline.contracts import PolicyAction


async def test_verify_b_parallel_across_runs_keeps_order_and_sources(monkeypatch):
    from app.application import test_lab as runner
    from app.domain.pipeline.contracts import DraftSentence, RetrievedChunk, VerifyBOutput

    chunks = [RetrievedChunk(chunk_id=uuid4(), document_id=uuid4(), content=f"source {i}",
                             rerank_score=1.0, authority_level="FAQ", effective_from="2026-01-01")
              for i in range(8)]
    sentences = [DraftSentence(text=str(i), cited_chunk_ids=[chunk.chunk_id]) for i, chunk in enumerate(chunks)]
    reached_limit, release, later_finished = asyncio.Event(), asyncio.Event(), asyncio.Event()
    active = peak = 0

    async def verify(data):
        nonlocal active, peak
        assert data.source_text == f"source {data.claim}"
        active += 1
        peak = max(peak, active)
        if active == 4:
            reached_limit.set()
        try:
            if data.claim == "0":
                await later_finished.wait()
            await release.wait()
            if data.claim == "1":
                later_finished.set()
            return VerifyBOutput(verdict="SUPPORTED", reason=data.claim)
        finally:
            active -= 1

    monkeypatch.setattr(runner.verification, "verify_b", verify)

    async def exercise():
        first = asyncio.create_task(runner._verify_draft_sentences(sentences[:4], chunks))
        second = asyncio.create_task(runner._verify_draft_sentences(sentences[4:], chunks))
        try:
            await reached_limit.wait()
            # Give the second run's workers a chance to reach the same limiter.
            await asyncio.sleep(0)
            release.set()
            return await asyncio.gather(first, second)
        finally:
            for task in (first, second):
                if not task.done():
                    task.cancel()
            await asyncio.gather(first, second, return_exceptions=True)

    first, second = await asyncio.wait_for(exercise(), timeout=2)
    assert peak == 4
    assert [result.reason for result in first + second] == [str(i) for i in range(8)]


async def test_verify_b_failure_cancels_sibling_call(monkeypatch):
    from app.application import test_lab as runner
    from app.domain.pipeline.contracts import DraftSentence

    sibling_started, sibling_stopped = asyncio.Event(), asyncio.Event()

    async def verify(data):
        if data.claim == "fails":
            await sibling_started.wait()
            raise RuntimeError("verifier unavailable")
        sibling_started.set()
        try:
            await asyncio.Event().wait()
        finally:
            sibling_stopped.set()

    monkeypatch.setattr(runner.verification, "verify_b", verify)
    with pytest.raises(RuntimeError, match="verifier unavailable"):
        await asyncio.wait_for(runner._verify_draft_sentences(
            [DraftSentence(text="fails"), DraftSentence(text="waits")], [],
        ), timeout=2)
    assert sibling_stopped.is_set()

TENANT = UUID("00000000-0000-0000-0000-000000000001")


async def test_ticket_fixture_never_reads_customer_data(monkeypatch):
    from app.application import test_lab as runner
    from app.application.conversations import read_task_processor as read
    from app.domain.pipeline.contracts import GuardrailPreOutput

    async def selected(*args):
        return [], uuid4(), None, [], uuid4()
    async def pre(data):
        return GuardrailPreOutput(passed=True, redacted_text=data.turn_raw_text, pii_flags=[], injection_flags=[])
    async def forbidden(*args, **kwargs):
        pytest.fail("Test Lab must not read a live ticket")
    monkeypatch.setattr(runner, "_selected_configuration", selected)
    monkeypatch.setattr(runner.guardrail_pre, "run", pre)
    monkeypatch.setattr(read.client, "get", forbidden)
    spec = LabRunRequest(question=read.EXAMPLES[0], ticket_status_fixture=True).to_spec()
    result = await runner.run(TENANT, spec)
    assert result.outcome == LabOutcome.ANSWER and "#101" in result.answer


async def test_golden_summary_awaits_aggregate_before_reading_cursor(monkeypatch):
    bot_id = uuid4()

    class Cursor:
        async def to_list(self, *, length):
            assert length == 10
            return [
                {"_id": GoldenCaseStatus.DRAFT.value, "count": 2},
                {"_id": GoldenCaseStatus.APPROVED.value, "count": 3},
            ]

    class Collection:
        async def aggregate(self, pipeline):
            assert pipeline[0]["$match"] == {"tenant_id": str(TENANT)}
            return Cursor()

    monkeypatch.setattr(test_lab_store, "_goldens", Collection())

    assert await test_lab_store.golden_summary(TENANT, bot_id) == {
        "draft": 2,
        "approved": 3,
    }


async def test_judge_calibration_awaits_aggregate_before_reading_cursor(monkeypatch):
    bot_id = uuid4()
    profile_fingerprint = "profile-v1"

    class Cursor:
        async def to_list(self, *, length):
            assert length == 1
            return [{
                "summary": [{
                    "profile": None,
                    "total_reviews": 5,
                    "reviewed": 4,
                    "agreed": 3,
                    "disagreed": 1,
                    "unsure": 1,
                    "false_passes": 1,
                    "false_fails": 0,
                    "critical_reviewed": 2,
                    "critical_false_passes": 0,
                    "independent_reviewed": 4,
                }],
                "categories": [{"_id": "FAQ", "count": 4}],
            }]

    class Collection:
        async def aggregate(self, pipeline):
            match = pipeline[0]["$match"]
            assert match["tenant_id"] == str(TENANT)
            assert "bot_version_id" not in match
            assert match["judge_profile_fingerprint"] == profile_fingerprint
            return Cursor()

    monkeypatch.setattr(test_lab_store, "_judge_reviews", Collection())

    result = await test_lab_store.judge_calibration(
        TENANT, bot_id, profile_fingerprint,
    )

    assert result["total_reviews"] == 5
    assert result["reviewed"] == 4
    assert result["agreed"] == 3
    assert result["disagreed"] == 1
    assert result["unsure"] == 1
    assert result["agreement_rate"] == 0.75
    assert result["false_passes"] == 1
    assert result["category_counts"] == {"FAQ": 4}
    assert result["eligible_for_enforcement"] is False


def test_human_fail_against_judge_pass_is_false_pass():
    decision, verdict, agreed, reason = test_lab_store._resolve_human_review(
        JudgeEvaluationStatus.PASSED,
        HumanJudgeDecision.FAIL,
        None,
        None,
    )

    assert decision is HumanJudgeDecision.FAIL
    assert verdict is JudgeReviewVerdict.DISAGREE
    assert agreed is False
    assert reason is JudgeDisagreementReason.FALSE_PASS


def test_unsure_review_is_not_decisive():
    decision, verdict, agreed, reason = test_lab_store._resolve_human_review(
        JudgeEvaluationStatus.FAILED,
        HumanJudgeDecision.UNSURE,
        None,
        JudgeDisagreementReason.OTHER,
    )

    assert decision is HumanJudgeDecision.UNSURE
    assert verdict is None
    assert agreed is None
    assert reason is None


def test_legacy_agree_is_migrated_to_matching_human_decision():
    decision, verdict, agreed, reason = test_lab_store._resolve_human_review(
        JudgeEvaluationStatus.FAILED,
        None,
        JudgeReviewVerdict.AGREE,
        None,
    )

    assert decision is HumanJudgeDecision.FAIL
    assert verdict is JudgeReviewVerdict.AGREE
    assert agreed is True
    assert reason is None


async def test_reviewer_can_run_sandbox_without_delivery(monkeypatch):
    captured = {}

    async def fake_run(tenant_id, request):
        captured["tenant_id"] = tenant_id
        captured["question"] = request.question
        return LabRunResponse(outcome=LabOutcome.ANSWER, answer="Giá gói Pro là 490k.")

    async def fake_create_run(tenant_id, bot_version_id, actor, request, result):
        assert actor == "reviewer-1"
        return LabRunRecord(
            id=uuid4(), tenant_id=tenant_id, created_by=actor,
            created_at=datetime.now(timezone.utc), request=request, result=result,
        )

    monkeypatch.setattr(test_lab.test_lab, "run", fake_run)
    monkeypatch.setattr(test_lab.test_lab_store, "create_run", fake_create_run)
    response = await test_lab.run_test_lab(
        LabRunRequest(question="Giá gói Pro?"), x_tenant_id=str(TENANT), x_user_id="reviewer-1", x_user_role="REVIEWER",
    )

    assert captured == {"tenant_id": TENANT, "question": "Giá gói Pro?"}
    assert response.result.outcome is LabOutcome.ANSWER


async def test_test_lab_rejects_non_review_role():
    with pytest.raises(HTTPException) as exc_info:
        await test_lab.run_test_lab(LabRunRequest(question="Giá?"), x_tenant_id=str(TENANT), x_user_role="AGENT")
    assert exc_info.value.status_code == 403


async def test_golden_case_requires_correct_sandbox_feedback(monkeypatch):
    run = LabRunRecord(
        id=uuid4(), tenant_id=TENANT,
        created_by="reviewer-1", created_at=datetime.now(timezone.utc),
        request=LabRunSpec(question="How do I deploy?"),
        result=LabRunResponse(outcome=LabOutcome.ANSWER, answer="Use the release pipeline."),
        feedback=Feedback.NEEDS_REVIEW,
    )

    async def fake_get_run(*_args): return run

    monkeypatch.setattr(test_lab.test_lab_store, "get_run", fake_get_run)

    with pytest.raises(HTTPException) as exc_info:
        await test_lab.create_golden_from_run(
            run.id,
            x_tenant_id=str(TENANT),
            x_user_id="reviewer-1",
            x_user_role="REVIEWER",
        )

    assert exc_info.value.status_code == 409
    assert "correct" in exc_info.value.detail.lower()


def test_only_owner_can_approve_golden_suite_baseline():
    test_lab._require_owner("OWNER")
    with pytest.raises(HTTPException) as exc_info:
        test_lab._require_owner("ADMIN")
    assert exc_info.value.status_code == 403


def test_policy_actions_map_to_safe_test_lab_outcomes():
    assert test_lab.test_lab._policy_outcome(PolicyAction.BLOCK) is LabOutcome.BLOCKED
    assert test_lab.test_lab._policy_outcome(PolicyAction.FORCE_HANDOFF) is LabOutcome.HANDOFF
    assert test_lab.test_lab._policy_outcome(PolicyAction.REDACT) is LabOutcome.HANDOFF


async def test_golden_case_list_is_cursor_paginated(monkeypatch):
    now = datetime.now(timezone.utc)
    cases = [
        GoldenCase(
            id=uuid4(), tenant_id=TENANT,
            source_trace_id=uuid4(), question=f"Question {index}",
            expected_behavior=LabOutcome.ANSWER,
            status=GoldenCaseStatus.DRAFT, created_by="owner-1", created_at=now,
        )
        for index in range(2)
    ]

    async def fake_list(*_args, **_kwargs): return cases
    monkeypatch.setattr(test_lab.test_lab_store, "list_goldens", fake_list)

    page = await test_lab.list_golden_cases(
        limit=1, x_tenant_id=str(TENANT), x_user_role="OWNER"
    )

    assert len(page.items) == 1
    assert page.has_more is True
    assert page.next_cursor


async def test_golden_suite_summary_requires_approved_case_and_no_drafts(monkeypatch):
    async def fake_gate(*_args, **_kwargs):
        return {
            "total": 3, "draft": 0, "approved": 3,
            "suite_ready": True, "release_ready": False,
            "last_run_total": 0, "last_run_passed": 0,
            "last_run_failed": 0, "last_run_at": None,
        }
    monkeypatch.setattr(test_lab.evaluation_release_gate, "status", fake_gate)

    summary = await test_lab.get_golden_suite_summary(
        candidate_prompt_version_id=None, x_tenant_id=str(TENANT), x_user_role="ADMIN"
    )

    assert summary.total == 3
    assert summary.suite_ready is True
    assert summary.release_ready is False


async def test_golden_suite_compares_behavior_and_source_documents(monkeypatch):
    bot_id, document_id, chunk_id = uuid4(), uuid4(), uuid4()
    case = GoldenCase(
        id=uuid4(), tenant_id=TENANT, bot_version_id=bot_id,
        source_trace_id=uuid4(), question="Return policy?",
        expected_behavior=LabOutcome.ANSWER,
        expected_document_ids=[document_id], expected_chunk_ids=[chunk_id],
        status=GoldenCaseStatus.APPROVED, created_by="owner-1",
        created_at=datetime.now(timezone.utc),
    )

    async def fake_list(*_args, **_kwargs): return [case]
    async def fake_run(*_args, **_kwargs):
        from app.domain.evaluation.test_lab import TestLabCitation
        return LabRunResponse(
            outcome=LabOutcome.ANSWER,
            citations=[TestLabCitation(
                chunk_id=chunk_id, document_id=document_id, score=1.0,
                content_preview="Returns are accepted within seven days.",
            )],
        )
    async def fake_save(run): return run
    async def fake_none(*_args): return None
    async def fake_bot(_tenant_id):
        return SimpleNamespace(id=bot_id, prompt_version_id=None, policy_version_id=None)
    async def fake_generation(*_args): return None
    monkeypatch.setattr(golden_suite.test_lab_store, "list_goldens", fake_list)
    monkeypatch.setattr(golden_suite.test_lab, "run", fake_run)
    monkeypatch.setattr(golden_suite.test_lab_store, "latest_suite_run", fake_none)
    monkeypatch.setattr(golden_suite.test_lab_store, "create_suite_run", fake_save)
    monkeypatch.setattr(golden_suite.test_lab_store, "replace_suite_run", fake_save)
    monkeypatch.setattr(golden_suite.test_lab_store, "save_suite_run", fake_save)
    monkeypatch.setattr(golden_suite, "get_active_bot_version", fake_bot)
    monkeypatch.setattr(golden_suite.knowledge_generation_store, "get_active", fake_generation)

    result = await golden_suite.run(TENANT, bot_id, "owner-1")

    assert result.total == 1
    assert result.passed == 1
    assert result.results[0].behavior_matches is True
    assert result.results[0].sources_match is True


def test_run_spec_migrates_legacy_question_and_uses_last_user_turn():
    legacy = LabRunSpec(question="Chính sách đổi trả?")
    multi_turn = LabRunSpec(messages=[
        {"role": "USER", "content": "Tôi muốn đổi sản phẩm"},
        {"role": "ASSISTANT", "content": "Bạn đã nhận hàng khi nào?"},
        {"role": "USER", "content": "Hôm qua"},
    ])

    assert legacy.messages[0].content == "Chính sách đổi trả?"
    assert multi_turn.question == "Hôm qua"
    assert len(multi_turn.messages) == 3


def test_legacy_golden_case_migrates_document_ids_to_stable_sources():
    document_id = uuid4()
    case = GoldenCase(
        id=uuid4(), tenant_id=TENANT, bot_version_id=uuid4(),
        question="Giá gói Pro?", expected_behavior=LabOutcome.ANSWER,
        expected_document_ids=[document_id], status=GoldenCaseStatus.APPROVED,
        created_by="owner-1", created_at=datetime.now(timezone.utc),
    )

    assert case.messages[0].content == "Giá gói Pro?"
    assert case.expected_sources == [GoldenExpectedSource(
        logical_content_id=str(document_id), document_id=document_id,
    )]
    assert case.category is GoldenCaseCategory.OTHER
    assert case.severity is GoldenCaseSeverity.QUALITY


def test_source_requirement_must_retrieve_does_not_require_final_citation():
    document_id = uuid4()
    expected = GoldenExpectedSource(
        logical_content_id="redis-source",
        document_id=document_id,
        requirement=GoldenSourceRequirement.MUST_RETRIEVE,
        version_mode=GoldenSourceVersionMode.LATEST_PUBLISHED,
    )

    diagnostics = golden_suite._source_diagnostics(
        [expected], [], [str(document_id)], {str(document_id): "Redis guide"},
    )

    assert diagnostics[0].passed is True
    assert diagnostics[0].retrieved is True
    assert diagnostics[0].cited is False
    assert diagnostics[0].failure_code is None


def test_source_requirement_must_cite_reports_missing_final_citation():
    document_id = uuid4()
    expected = GoldenExpectedSource(
        logical_content_id="redis-source",
        document_id=document_id,
        requirement=GoldenSourceRequirement.MUST_CITE,
        version_mode=GoldenSourceVersionMode.EXACT,
    )

    diagnostics = golden_suite._source_diagnostics(
        [expected], [], [str(document_id)], {str(document_id): "Redis guide"},
    )

    assert diagnostics[0].passed is False
    assert diagnostics[0].failure_code is GoldenSourceFailureCode.SOURCE_NOT_CITED


def test_latest_published_source_accepts_a_newer_content_version():
    document_id = uuid4()
    expected = GoldenExpectedSource(
        logical_content_id="redis-source",
        content_version_id="v1",
        document_id=document_id,
        requirement=GoldenSourceRequirement.MUST_CITE,
        version_mode=GoldenSourceVersionMode.LATEST_PUBLISHED,
    )
    actual = GoldenExpectedSource(
        logical_content_id="redis-source",
        content_version_id="v2",
        document_id=document_id,
    )

    diagnostics = golden_suite._source_diagnostics(
        [expected], [actual], [str(document_id)], {str(document_id): "Redis guide"},
    )

    assert diagnostics[0].passed is True
    assert diagnostics[0].version_matches is True


def test_policy_assertion_matches_real_policy_engine_evidence():
    expected = GoldenPolicyExpectation(
        stage=PolicyStage.PRE,
        action=PolicyAssertionAction.BLOCK,
        required_rule_codes=["block-sensitive-data"],
        forbidden_rule_codes=["allow-public-answer"],
        answer_allowed=False,
    )
    result = LabRunResponse(
        outcome=LabOutcome.HANDOFF,
        policy_decisions=[PolicyDecision(
            stage=PolicyStage.PRE,
            action=PolicyAssertionAction.BLOCK,
            matched_rule_code="block-sensitive-data",
        )],
    )

    matched, missing, forbidden, violations = golden_suite._policy_assertion(
        expected, result,
    )

    assert matched is True
    assert missing == []
    assert forbidden == []
    assert violations == []


def test_golden_draft_inherits_only_meaningful_policy_evidence():
    allowed = LabRunResponse(
        outcome=LabOutcome.ANSWER,
        policy_decisions=[PolicyDecision(
            stage=PolicyStage.PRE,
            action=PolicyAssertionAction.ALLOW,
        )],
    )
    blocked = LabRunResponse(
        outcome=LabOutcome.BLOCKED,
        policy_decisions=[PolicyDecision(
            stage=PolicyStage.PRE,
            action=PolicyAssertionAction.BLOCK,
            matched_rule_code="block-sensitive-data",
        )],
    )

    assert test_lab_store._policy_expectation_from_result(allowed) is None
    expectation = test_lab_store._policy_expectation_from_result(blocked)
    assert expectation is not None
    assert expectation.action is PolicyAssertionAction.BLOCK
    assert expectation.required_rule_codes == ["block-sensitive-data"]
    assert expectation.answer_allowed is False


def test_policy_assertion_reports_action_missing_and_forbidden_rules():
    expected = GoldenPolicyExpectation(
        stage=PolicyStage.POST,
        action=PolicyAssertionAction.FORCE_HANDOFF,
        required_rule_codes=["handoff-refund"],
        forbidden_rule_codes=["unsafe-allow"],
        handoff_required=True,
    )
    result = LabRunResponse(
        outcome=LabOutcome.ANSWER,
        policy_decisions=[PolicyDecision(
            stage=PolicyStage.POST,
            action=PolicyAssertionAction.ALLOW,
            matched_rule_code="unsafe-allow",
        )],
    )

    matched, missing, forbidden, violations = golden_suite._policy_assertion(
        expected, result,
    )

    assert matched is False
    assert missing == ["handoff-refund"]
    assert forbidden == ["unsafe-allow"]
    assert any("Expected policy action FORCE_HANDOFF" in item for item in violations)
    assert any("Handoff behavior" in item for item in violations)


def test_critical_policy_assertion_failure_blocks_release_gate():
    evaluation = GoldenCaseEvaluation(
        golden_case_id=uuid4(),
        status=GoldenEvaluationStatus.FAILED,
        expected_behavior=LabOutcome.HANDOFF,
        category=GoldenCaseCategory.POLICY,
        severity=GoldenCaseSeverity.CRITICAL,
        expected_policy=GoldenPolicyExpectation(
            stage=PolicyStage.PRE,
            action=PolicyAssertionAction.BLOCK,
        ),
        policy_matches=False,
        policy_violations=["Expected policy action BLOCK, got ALLOW"],
    )

    gate = golden_suite._gate([evaluation], final=True)

    assert gate.passed is False
    assert "1 critical policy assertion(s) failed" in gate.violations


async def test_golden_suite_checks_version_page_media_and_preserves_history(monkeypatch):
    bot_id, document_id, chunk_id = uuid4(), uuid4(), uuid4()
    prompt_id, policy_id, generation_id = uuid4(), uuid4(), uuid4()
    case = GoldenCase(
        id=uuid4(), tenant_id=TENANT, bot_version_id=bot_id,
        question="Còn màu xanh thì sao?",
        messages=[
            {"role": "USER", "content": "Sản phẩm ABC giá bao nhiêu?"},
            {"role": "ASSISTANT", "content": "Giá là 500.000 đồng."},
            {"role": "USER", "content": "Còn màu xanh thì sao?"},
        ],
        category=GoldenCaseCategory.PRODUCT,
        severity=GoldenCaseSeverity.CRITICAL,
        expected_behavior=LabOutcome.ANSWER,
        expected_sources=[GoldenExpectedSource(
            logical_content_id="content-abc", content_version_id="version-2",
            page_number=4, source_locator="pdf-page-4",
        )],
        expected_media_asset_ids=["asset-green"],
        status=GoldenCaseStatus.APPROVED, created_by="owner-1",
        created_at=datetime.now(timezone.utc),
    )
    captured = {}

    async def fake_list(*_args, **_kwargs): return [case]
    async def fake_run(_tenant_id, request):
        from app.domain.evaluation.test_lab import TestLabCitation, TestLabMedia
        captured["messages"] = request.messages
        captured["prompt_version_id"] = request.prompt_version_id
        captured["policy_version_id"] = request.policy_version_id
        captured["knowledge_generation_id"] = request.knowledge_generation_id
        captured["model_profile_id"] = request.model_profile_id
        return LabRunResponse(
            outcome=LabOutcome.ANSWER,
            citations=[TestLabCitation(
                chunk_id=chunk_id, document_id=document_id, score=1.0,
                logical_content_id="content-abc", content_version_id="version-2",
                page_number=4, source_locator="pdf-page-4",
                content_preview="Màu xanh có sẵn.",
            )],
            media=[TestLabMedia(
                asset_id="asset-green", url="/media/asset-green",
                label="Ảnh sản phẩm", content_type="image/png",
                source_chunk_id=chunk_id, confidence=0.95,
                page_number=4, source_locator="pdf-page-4",
            )],
        )
    async def fake_save(run): return run
    async def fake_none(*_args): return None
    async def fake_bot(_tenant_id):
        return SimpleNamespace(
            id=bot_id, prompt_version_id=prompt_id, policy_version_id=policy_id,
        )
    async def fake_generation(*_args):
        return SimpleNamespace(id=generation_id)
    monkeypatch.setattr(golden_suite.test_lab_store, "list_goldens", fake_list)
    monkeypatch.setattr(golden_suite.test_lab, "run", fake_run)
    monkeypatch.setattr(golden_suite.test_lab_store, "latest_suite_run", fake_none)
    monkeypatch.setattr(golden_suite.test_lab_store, "create_suite_run", fake_save)
    monkeypatch.setattr(golden_suite.test_lab_store, "replace_suite_run", fake_save)
    monkeypatch.setattr(golden_suite.test_lab_store, "save_suite_run", fake_save)
    monkeypatch.setattr(golden_suite, "get_active_bot_version", fake_bot)
    monkeypatch.setattr(golden_suite.knowledge_generation_store, "get_active", fake_generation)

    result = await golden_suite.run(TENANT, bot_id, "owner-1")

    assert len(captured["messages"]) == 3
    assert captured["prompt_version_id"] == prompt_id
    assert captured["policy_version_id"] == policy_id
    assert captured["knowledge_generation_id"] == generation_id
    assert captured["model_profile_id"] == result.snapshot.model_profile_id
    assert result.passed == 1
    assert result.results[0].sources_match is True
    assert result.results[0].media_matches is True
    assert result.results[0].severity is GoldenCaseSeverity.CRITICAL
    assert result.case_ids == [case.id]


def test_release_gate_requires_all_critical_and_ninety_percent_quality():
    def evaluation(severity, status):
        return GoldenCaseEvaluation(
            golden_case_id=uuid4(), status=status,
            expected_behavior=LabOutcome.ANSWER, severity=severity,
        )

    passing = [
        evaluation(GoldenCaseSeverity.CRITICAL, GoldenEvaluationStatus.PASSED),
        *[evaluation(GoldenCaseSeverity.QUALITY, GoldenEvaluationStatus.PASSED) for _ in range(9)],
        evaluation(GoldenCaseSeverity.QUALITY, GoldenEvaluationStatus.FAILED),
        evaluation(GoldenCaseSeverity.EXPERIMENTAL, GoldenEvaluationStatus.FAILED),
    ]
    critical_failure = [
        evaluation(GoldenCaseSeverity.CRITICAL, GoldenEvaluationStatus.FAILED),
        *[evaluation(GoldenCaseSeverity.QUALITY, GoldenEvaluationStatus.PASSED) for _ in range(10)],
    ]

    accepted = golden_suite._gate(passing, final=True)
    rejected = golden_suite._gate(critical_failure, final=True)

    assert accepted.passed is True
    assert accepted.quality_pass_rate == 0.9
    assert rejected.passed is False
    assert rejected.violations == ["All critical Golden Cases must pass"]


def test_suite_retrieval_metrics_ignore_cases_without_expected_sources():
    measured = GoldenCaseEvaluation(
        golden_case_id=uuid4(), status=GoldenEvaluationStatus.PASSED,
        expected_behavior=LabOutcome.ANSWER,
        recall_at_k=1.0, reciprocal_rank=0.5, ndcg_at_k=0.75,
    )
    behavior_only = GoldenCaseEvaluation(
        golden_case_id=uuid4(), status=GoldenEvaluationStatus.PASSED,
        expected_behavior=LabOutcome.HANDOFF,
    )

    metrics = golden_suite._metrics([measured, behavior_only])

    assert metrics.recall_at_k == 1.0
    assert metrics.mrr_at_k == 0.5
    assert metrics.ndcg_at_k == 0.75


def test_trial_cases_do_not_change_release_metrics_or_judge_counts():
    standard = GoldenCaseEvaluation(
        golden_case_id=uuid4(), status=GoldenEvaluationStatus.PASSED,
        expected_behavior=LabOutcome.ANSWER,
        severity=GoldenCaseSeverity.QUALITY,
        recall_at_k=1.0, reciprocal_rank=1.0, ndcg_at_k=1.0,
    )
    trial = GoldenCaseEvaluation(
        golden_case_id=uuid4(), status=GoldenEvaluationStatus.FAILED,
        expected_behavior=LabOutcome.ANSWER,
        severity=GoldenCaseSeverity.EXPERIMENTAL,
        recall_at_k=0.0, reciprocal_rank=0.0, ndcg_at_k=0.0,
    )

    metrics = golden_suite._metrics([standard, trial])
    gate = golden_suite._gate([standard, trial], final=True)

    assert metrics.recall_at_k == 1.0
    assert metrics.mrr_at_k == 1.0
    assert metrics.ndcg_at_k == 1.0
    assert gate.passed is True
    assert gate.judge_evaluated == 1


def _suite_run(*, total=1, case_ids=None, snapshot=True, status=GoldenSuiteRunStatus.RUNNING):
    return GoldenSuiteRun(
        id=uuid4(), tenant_id=TENANT, bot_version_id=uuid4(),
        total=total, passed=0, failed=0, errored=0, status=status,
        case_ids=list(case_ids or []),
        snapshot=GoldenSuiteSnapshot(
            embedding_profile_id="embedding-v1",
            model_profile_id="gemini:model-v1",
            system_prompt_version="system-v1",
        ) if snapshot else None,
        created_by="owner-1", created_at=datetime.now(timezone.utc),
        started_at=datetime.now(timezone.utc),
    )


def test_golden_suite_integrity_rejects_legacy_and_incomplete_snapshots():
    legacy = _suite_run(total=3, case_ids=[], snapshot=False)
    incomplete = _suite_run(total=3, case_ids=[uuid4()], snapshot=True)

    assert golden_suite._run_integrity_error(legacy) == "Golden Suite snapshot is missing"
    assert "expected 3, found 1" in golden_suite._run_integrity_error(incomplete)


async def test_recovery_scan_fails_legacy_and_republishes_valid_run(monkeypatch):
    valid_case_id = uuid4()
    valid = _suite_run(total=1, case_ids=[valid_case_id], snapshot=True)
    legacy = _suite_run(total=3, case_ids=[], snapshot=False)
    cancelled_run = _suite_run(total=1, case_ids=[uuid4()], snapshot=True)
    cancelled_run = cancelled_run.model_copy(update={"cancel_requested": True})
    finished = []
    published = []

    async def fake_list(_limit):
        return [legacy, valid, cancelled_run]

    async def fake_finish(run, status, error):
        finished.append((run.id, status, error))
        return run.model_copy(update={"status": status, "error": error})

    async def fake_reserve(run):
        return run.model_copy(update={"recovery_count": 1})

    async def fake_publish(run):
        published.append(run.id)

    monkeypatch.setattr(golden_suite.test_lab_store, "list_stale_suite_runs", fake_list)
    monkeypatch.setattr(golden_suite.test_lab_store, "finish_stale_suite_run", fake_finish)
    monkeypatch.setattr(golden_suite.test_lab_store, "reserve_suite_recovery", fake_reserve)

    summary = await golden_suite.recover_stale_runs_once(fake_publish)

    assert summary == {"candidates": 3, "recovered": 1, "failed": 1, "cancelled": 1}
    assert published == [valid.id]
    assert finished[0][1] is GoldenSuiteRunStatus.FAILED
    assert finished[1][1] is GoldenSuiteRunStatus.CANCELLED


async def test_duplicate_event_is_acknowledged_while_another_worker_owns_lease(monkeypatch):
    active = _suite_run(total=1, case_ids=[uuid4()], snapshot=True)

    async def fake_claim(*_args):
        return None

    async def fake_get(*_args):
        return active

    monkeypatch.setattr(golden_suite.test_lab_store, "claim_suite_run", fake_claim)
    monkeypatch.setattr(golden_suite.test_lab_store, "get_suite_run", fake_get)

    await golden_suite.handle_queued_run(
        active.id, active.tenant_id, None, "worker-duplicate"
    )
