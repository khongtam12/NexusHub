"""Authorized on-demand reconstruction of the context used by a generation trace."""

from uuid import UUID

from fastapi import APIRouter, Header, HTTPException

from app.api.contracts.context_reconstruction import ReconstructedContextResponse
from app.api.dependencies import require_tenant_id
from app.application.observability import context_reconstruction
from app.application.ports.pipeline import get_pipeline_dependencies
from app.domain.observability.context_reconstruction import ReconstructedContext

router = APIRouter(prefix="/api/v1/fin-ai/traces", tags=["fin-ai-traces"])


def _require_reviewer(raw: str | None) -> None:
    if (raw or "").strip().upper() not in {"OWNER", "ADMIN", "AGENT", "CUSTOM"}:
        raise HTTPException(status_code=403, detail="Workspace member role is required")


@router.get("/{trace_id}/context", response_model=ReconstructedContextResponse)
async def reconstruct_context(
    trace_id: UUID,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> ReconstructedContext:
    _require_reviewer(x_user_role)
    result = await context_reconstruction.reconstruct(
        require_tenant_id(x_tenant_id),
        trace_id,
        get_pipeline_dependencies().token_counter,
    )
    if result is None:
        raise HTTPException(status_code=404, detail="Generation trace not found")
    return result
