"""Sandbox endpoint used by the future Fin AI Agent Admin Test Lab UI."""

from uuid import UUID

from fastapi import APIRouter, Header, HTTPException
from fastapi.responses import JSONResponse

from app.api.dependencies import require_tenant_id
from app.application import test_lab
from app.bot_version import get_active_bot_version
from app.infrastructure.persistence import test_lab_store
from app.schemas.test_lab import SubmitTestLabFeedbackRequest, TestLabRunRequest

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


@router.post("/runs", status_code=201)
async def run_test_lab(request: TestLabRunRequest, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_id: str | None = Header(default=None, alias="X-User-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")) -> JSONResponse:
    _require_tester(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    try:
        result = await test_lab.run(tenant_id, request)
    except ValueError as exc:
        raise HTTPException(status_code=404, detail=str(exc)) from None
    run = await test_lab_store.create_run(tenant_id, await _bot_id(tenant_id), _actor(x_user_id), request, result)
    return JSONResponse({"runId": str(run.id), "result": result.model_dump(mode="json")}, status_code=201)


@router.get("/runs")
async def list_test_lab_runs(x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")) -> JSONResponse:
    _require_tester(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    runs = await test_lab_store.list_runs(tenant_id, await _bot_id(tenant_id))
    return JSONResponse([item.model_dump(mode="json") for item in runs])


@router.get("/runs/{run_id}")
async def get_test_lab_run(run_id: UUID, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")) -> JSONResponse:
    _require_tester(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    run = await test_lab_store.get_run(tenant_id, await _bot_id(tenant_id), run_id)
    if run is None:
        raise HTTPException(status_code=404, detail="Test run not found")
    return JSONResponse(run.model_dump(mode="json"))


@router.post("/runs/{run_id}/feedback")
async def submit_test_lab_feedback(run_id: UUID, request: SubmitTestLabFeedbackRequest, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_id: str | None = Header(default=None, alias="X-User-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")) -> JSONResponse:
    _require_tester(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    run = await test_lab_store.set_feedback(tenant_id, await _bot_id(tenant_id), run_id, request.feedback, request.note, _actor(x_user_id))
    if run is None:
        raise HTTPException(status_code=404, detail="Test run not found")
    return JSONResponse(run.model_dump(mode="json"))


@router.post("/runs/{run_id}/golden-cases", status_code=201)
async def create_golden_from_run(run_id: UUID, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_id: str | None = Header(default=None, alias="X-User-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")) -> JSONResponse:
    _require_tester(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    run = await test_lab_store.get_run(tenant_id, await _bot_id(tenant_id), run_id)
    if run is None:
        raise HTTPException(status_code=404, detail="Test run not found")
    golden = await test_lab_store.create_golden_from_run(run, _actor(x_user_id))
    return JSONResponse(golden.model_dump(mode="json"), status_code=201)


@router.post("/golden-cases/{golden_id}/approve")
async def approve_golden_case(golden_id: UUID, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_id: str | None = Header(default=None, alias="X-User-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")) -> JSONResponse:
    _require_approver(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    golden = await test_lab_store.approve_golden(tenant_id, await _bot_id(tenant_id), golden_id, _actor(x_user_id))
    if golden is None:
        raise HTTPException(status_code=404, detail="Draft golden case not found")
    return JSONResponse(golden.model_dump(mode="json"))
