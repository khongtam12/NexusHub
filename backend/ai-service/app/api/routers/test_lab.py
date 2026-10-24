"""Sandbox endpoint used by the future Fin AI Agent Admin Test Lab UI."""

from uuid import UUID

from fastapi import APIRouter, Header, HTTPException

from app.api.contracts.test_lab import (
    GoldenCaseResponse,
    SubmitTestLabFeedbackRequest,
    TestLabRunCreatedResponse,
    TestLabRunRecordResponse,
    TestLabRunRequest,
)
from app.api.dependencies import require_tenant_id
from app.application import test_lab
from app.bot_version import get_active_bot_version
from app.infrastructure.persistence import test_lab_store

router = APIRouter(prefix="/api/v1/fin-ai/test-lab", tags=["fin-ai-test-lab"])


def _require_tester(role: str | None) -> None:
    if (role or "").strip().upper() not in {"OWNER", "ADMIN", "REVIEWER"}:
        raise HTTPException(status_code=403, detail="Owner, Admin, or Reviewer role is required")


def _require_approver(role: str | None) -> None:
    if (role or "").strip().upper() not in {"OWNER", "ADMIN"}:
        raise HTTPException(status_code=403, detail="Owner or Admin role is required")


def _actor(user_id: str | None) -> str:
    if not user_id or not user_id.strip():
        raise HTTPException(status_code=400, detail="Missing X-User-Id header")
    return user_id.strip()


async def _bot_id(tenant_id: UUID) -> UUID:
    return (await get_active_bot_version(tenant_id)).id


@router.post("/runs", status_code=201, response_model=TestLabRunCreatedResponse)
async def run_test_lab(request: TestLabRunRequest, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_id: str | None = Header(default=None, alias="X-User-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")) -> TestLabRunCreatedResponse:
    _require_tester(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    try:
        spec = request.to_spec()
        result = await test_lab.run(tenant_id, spec)
    except ValueError as exc:
        raise HTTPException(status_code=404, detail=str(exc)) from None
    run = await test_lab_store.create_run(tenant_id, await _bot_id(tenant_id), _actor(x_user_id), spec, result)
    return TestLabRunCreatedResponse(run_id=run.id, result=result)


@router.get("/runs", response_model=list[TestLabRunRecordResponse])
async def list_test_lab_runs(x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")) -> list:
    _require_tester(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    runs = await test_lab_store.list_runs(tenant_id, await _bot_id(tenant_id))
    return runs


@router.get("/runs/{run_id}", response_model=TestLabRunRecordResponse)
async def get_test_lab_run(run_id: UUID, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")):
    _require_tester(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    run = await test_lab_store.get_run(tenant_id, await _bot_id(tenant_id), run_id)
    if run is None:
        raise HTTPException(status_code=404, detail="Test run not found")
    return run


@router.post("/runs/{run_id}/feedback", response_model=TestLabRunRecordResponse)
async def submit_test_lab_feedback(run_id: UUID, request: SubmitTestLabFeedbackRequest, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_id: str | None = Header(default=None, alias="X-User-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")):
    _require_tester(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    run = await test_lab_store.set_feedback(tenant_id, await _bot_id(tenant_id), run_id, request.feedback, request.note, _actor(x_user_id))
    if run is None:
        raise HTTPException(status_code=404, detail="Test run not found")
    return run


@router.post("/runs/{run_id}/golden-cases", status_code=201, response_model=GoldenCaseResponse)
async def create_golden_from_run(run_id: UUID, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_id: str | None = Header(default=None, alias="X-User-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")):
    _require_tester(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    run = await test_lab_store.get_run(tenant_id, await _bot_id(tenant_id), run_id)
    if run is None:
        raise HTTPException(status_code=404, detail="Test run not found")
    golden = await test_lab_store.create_golden_from_run(run, _actor(x_user_id))
    return golden


@router.post("/golden-cases/{golden_id}/approve", response_model=GoldenCaseResponse)
async def approve_golden_case(golden_id: UUID, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_id: str | None = Header(default=None, alias="X-User-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")):
    _require_approver(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    golden = await test_lab_store.approve_golden(tenant_id, await _bot_id(tenant_id), golden_id, _actor(x_user_id))
    if golden is None:
        raise HTTPException(status_code=404, detail="Draft golden case not found")
    return golden
