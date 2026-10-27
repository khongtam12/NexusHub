from __future__ import annotations

from datetime import datetime, timezone
from uuid import UUID, uuid4

import pytest
from fastapi import HTTPException

from app.api.routers import test_lab
from app.application import golden_suite
from app.infrastructure.persistence import test_lab_store
from app.api.contracts.test_lab import TestLabRunRequest as LabRunRequest
from app.domain.evaluation.test_lab import (
    GoldenCase,
    GoldenCaseStatus,
    TestLabOutcome as LabOutcome,
    TestLabResult as LabRunResponse,
    TestLabRunRecord as LabRunRecord,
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
    monkeypatch.setattr(golden_suite.test_lab_store, "list_goldens", fake_list)
    monkeypatch.setattr(golden_suite.test_lab, "run", fake_run)
    monkeypatch.setattr(golden_suite.test_lab_store, "save_suite_run", fake_save)

    result = await golden_suite.run(TENANT, bot_id, "owner-1")

    assert result.total == 1
    assert result.passed == 1
    assert result.results[0].behavior_matches is True
    assert result.results[0].sources_match is True
