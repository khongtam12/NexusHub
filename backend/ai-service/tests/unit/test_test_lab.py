from __future__ import annotations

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
    TestLabOutcome as LabOutcome,
    TestLabResult as LabRunResponse,
    TestLabRunRecord as LabRunRecord,
    TestLabRunSpec as LabRunSpec,
)

TENANT = UUID("00000000-0000-0000-0000-000000000001")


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
            assert pipeline[0]["$match"]["tenant_id"] == str(TENANT)
            assert pipeline[0]["$match"]["bot_version_id"] == str(bot_id)
            return Cursor()

    monkeypatch.setattr(test_lab_store, "_goldens", Collection())

    assert await test_lab_store.golden_summary(TENANT, bot_id) == {
        "draft": 2,
        "approved": 3,
    }


async def test_reviewer_can_run_sandbox_without_delivery(monkeypatch):
    captured = {}

    async def fake_run(tenant_id, request):
        captured["tenant_id"] = tenant_id
        captured["question"] = request.question
        return LabRunResponse(outcome=LabOutcome.ANSWER, answer="Giá gói Pro là 490k.")

    async def fake_bot_id(tenant_id):
        return UUID("00000000-0000-0000-0000-0000000000b1")

    async def fake_create_run(tenant_id, bot_version_id, actor, request, result):
        assert actor == "reviewer-1"
        return LabRunRecord(
            id=uuid4(), tenant_id=tenant_id, bot_version_id=bot_version_id, created_by=actor,
            created_at=datetime.now(timezone.utc), request=request, result=result,
        )

    monkeypatch.setattr(test_lab.test_lab, "run", fake_run)
    monkeypatch.setattr(test_lab, "_bot_id", fake_bot_id)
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


async def test_golden_case_list_is_cursor_paginated(monkeypatch):
    bot_id = uuid4()
    now = datetime.now(timezone.utc)
    cases = [
        GoldenCase(
            id=uuid4(), tenant_id=TENANT, bot_version_id=bot_id,
            source_trace_id=uuid4(), question=f"Question {index}",
            expected_behavior=LabOutcome.ANSWER,
            status=GoldenCaseStatus.DRAFT, created_by="owner-1", created_at=now,
        )
        for index in range(2)
    ]

    async def fake_bot_id(_tenant_id): return bot_id
    async def fake_list(*_args, **_kwargs): return cases
    monkeypatch.setattr(test_lab, "_bot_id", fake_bot_id)
    monkeypatch.setattr(test_lab.test_lab_store, "list_goldens", fake_list)

    page = await test_lab.list_golden_cases(
        limit=1, x_tenant_id=str(TENANT), x_user_role="OWNER"
    )

    assert len(page.items) == 1
    assert page.has_more is True
    assert page.next_cursor


async def test_golden_suite_summary_requires_approved_case_and_no_drafts(monkeypatch):
    async def fake_bot_id(_tenant_id): return uuid4()
    async def fake_gate(*_args):
        return {
            "total": 3, "draft": 0, "approved": 3,
            "suite_ready": True, "release_ready": False,
            "last_run_total": 0, "last_run_passed": 0,
            "last_run_failed": 0, "last_run_at": None,
        }
    monkeypatch.setattr(test_lab, "_bot_id", fake_bot_id)
    monkeypatch.setattr(test_lab.evaluation_release_gate, "status", fake_gate)

    summary = await test_lab.get_golden_suite_summary(
        x_tenant_id=str(TENANT), x_user_role="ADMIN"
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
    async def fake_bot(_tenant_id):
        return SimpleNamespace(id=bot_id, prompt_version_id=None, policy_version_id=None)
    async def fake_generation(*_args): return None
    monkeypatch.setattr(golden_suite.test_lab_store, "list_goldens", fake_list)
    monkeypatch.setattr(golden_suite.test_lab, "run", fake_run)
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
    async def fake_bot(_tenant_id):
        return SimpleNamespace(
            id=bot_id, prompt_version_id=prompt_id, policy_version_id=policy_id,
        )
    async def fake_generation(*_args):
        return SimpleNamespace(id=generation_id)
    monkeypatch.setattr(golden_suite.test_lab_store, "list_goldens", fake_list)
    monkeypatch.setattr(golden_suite.test_lab, "run", fake_run)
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
