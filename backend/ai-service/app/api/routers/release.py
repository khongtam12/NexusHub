"""Owner/Admin release-readiness API."""

from uuid import UUID

from fastapi import APIRouter, Header, HTTPException

from app.api.contracts.release import ReleasePreflightResponse
from app.api.dependencies import require_tenant_id
from app.application import release_preflight

router = APIRouter(prefix="/api/v1/fin-ai/release", tags=["fin-ai-release"])


def _require_reviewer(role: str | None) -> None:
    if (role or "").strip().upper() not in {"OWNER", "ADMIN", "AGENT", "CUSTOM"}:
        raise HTTPException(status_code=403, detail="Workspace member role is required")


@router.get("/preflight", response_model=ReleasePreflightResponse)
async def read_preflight(
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> ReleasePreflightResponse:
    _require_reviewer(x_user_role)
    tenant_id: UUID = require_tenant_id(x_tenant_id)
    return ReleasePreflightResponse.model_validate(
        await release_preflight.status(tenant_id)
    )
