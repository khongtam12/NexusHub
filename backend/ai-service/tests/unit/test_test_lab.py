from __future__ import annotations

from datetime import datetime, timezone
from uuid import UUID, uuid4

import pytest
from fastapi import HTTPException

from app.api.routers import test_lab
from app.api.contracts.test_lab import TestLabRunRequest as LabRunRequest
from app.domain.evaluation.test_lab import (
    TestLabOutcome as LabOutcome,
    TestLabResult as LabRunResponse,
    TestLabRunRecord as LabRunRecord,
)

TENANT = UUID("00000000-0000-0000-0000-000000000001")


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
