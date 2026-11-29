"""Owner/Admin endpoints for inspecting and rolling back knowledge snapshots."""

import base64
import json
from datetime import datetime

from uuid import UUID

from fastapi import APIRouter, Header, HTTPException, Query

from app.api.contracts.knowledge_generations import (
    ActivateKnowledgeGenerationRequest,
    KnowledgeGenerationPageResponse,
    KnowledgeIndexGenerationResponse,
    KnowledgeReconciliationResponse,
    KnowledgeSyncStatusResponse,
)
from app.api.dependencies import require_tenant_id
from app.application.knowledge import generation_registry, reconciliation
from app.domain.knowledge.generations import KnowledgeGenerationStatus, KnowledgeIndexGeneration
from app.infrastructure.llm.routing import EMBEDDING_PROFILE
from app.infrastructure.persistence import knowledge_generation_store

router = APIRouter(
    prefix="/api/v1/fin-ai/knowledge-generations",
    tags=["fin-ai-knowledge-generations"],
)


def _actor(raw: str | None) -> str:
    if not raw or not raw.strip():
        raise HTTPException(status_code=400, detail="Missing X-User-Id header")
    return raw.strip()


def _require_editor(raw: str | None) -> None:
    if (raw or "").strip().upper() not in {"OWNER", "ADMIN", "AGENT", "CUSTOM"}:
        raise HTTPException(status_code=403, detail="Workspace member role is required")


def _encode_cursor(generation: KnowledgeIndexGeneration) -> str:
    created_at = generation.model_dump(mode="json")["created_at"]
    payload = json.dumps(
        {"createdAt": created_at, "id": str(generation.id)},
        separators=(",", ":"),
    ).encode("utf-8")
    return base64.urlsafe_b64encode(payload).decode("ascii").rstrip("=")


def _decode_cursor(raw: str | None) -> tuple[str | None, UUID | None]:
    if not raw:
        return None, None
    try:
        padded = raw + "=" * (-len(raw) % 4)
        value = json.loads(base64.urlsafe_b64decode(padded).decode("utf-8"))
        created_at = str(value["createdAt"])
        datetime.fromisoformat(created_at.replace("Z", "+00:00"))
        return created_at, UUID(value["id"])
    except (ValueError, KeyError, TypeError, json.JSONDecodeError) as exc:
        raise HTTPException(status_code=400, detail="Invalid knowledge generation cursor") from exc


def _response(generation: KnowledgeIndexGeneration) -> KnowledgeIndexGenerationResponse:
    """Map the domain model into the public API contract explicitly."""
    return KnowledgeIndexGenerationResponse.model_validate(generation.model_dump())


@router.get("", response_model=KnowledgeGenerationPageResponse)
async def list_knowledge_generations(
    limit: int = Query(default=25, ge=1, le=100),
    cursor: str | None = Query(default=None),
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> KnowledgeGenerationPageResponse:
    _require_editor(x_user_role)
    before_created_at, before_id = _decode_cursor(cursor)
    generations, has_more = await knowledge_generation_store.list_generation_page(
        require_tenant_id(x_tenant_id),
        EMBEDDING_PROFILE.profile_id,
        limit,
        before_created_at=before_created_at,
        before_id=before_id,
    )
    domain_items = [
        await generation_registry.enrich_active_source_snapshots(generation)
        if generation.status is KnowledgeGenerationStatus.ACTIVE
        else generation
        for generation in generations
    ]
    return KnowledgeGenerationPageResponse(
        items=[_response(generation) for generation in domain_items],
        nextCursor=_encode_cursor(generations[-1]) if has_more and generations else None,
        hasMore=has_more,
    )


@router.get("/active", response_model=KnowledgeIndexGenerationResponse)
async def active_knowledge_generation(
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> KnowledgeIndexGenerationResponse:
    _require_editor(x_user_role)
    active = await knowledge_generation_store.get_active(
        require_tenant_id(x_tenant_id), EMBEDDING_PROFILE.profile_id
    )
    if active is None:
        raise HTTPException(status_code=404, detail="No active knowledge generation")
    return _response(await generation_registry.enrich_active_source_snapshots(active))


@router.get("/sync-status", response_model=KnowledgeSyncStatusResponse)
async def knowledge_sync_status(
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> KnowledgeSyncStatusResponse:
    _require_editor(x_user_role)
    inspection = await reconciliation.inspect_tenant(require_tenant_id(x_tenant_id))
    return KnowledgeSyncStatusResponse.model_validate(inspection.evidence())


@router.post("/resync", response_model=KnowledgeReconciliationResponse)
async def resync_knowledge(
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> KnowledgeReconciliationResponse:
    _require_editor(x_user_role)
    result = await reconciliation.reconcile_tenant(require_tenant_id(x_tenant_id))
    return KnowledgeReconciliationResponse.model_validate(result)


@router.post("/{generation_id}/activate", response_model=KnowledgeIndexGenerationResponse)
async def activate_knowledge_generation(
    generation_id: UUID,
    request: ActivateKnowledgeGenerationRequest,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> KnowledgeIndexGenerationResponse:
    tenant_id = require_tenant_id(x_tenant_id)
    _require_editor(x_user_role)
    try:
        activated = await generation_registry.activate_existing(
            tenant_id, generation_id, _actor(x_user_id), request.reason
        )
    except ValueError as exc:
        raise HTTPException(status_code=409, detail=str(exc)) from exc
    if activated is None:
        raise HTTPException(status_code=404, detail="Knowledge generation not found")
    return _response(activated)
