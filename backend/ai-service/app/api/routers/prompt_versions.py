"""Owner/Admin APIs for versioned AI response guidance."""

from uuid import UUID

from fastapi import APIRouter, Header, HTTPException
from app.api.contracts.prompt_versions import (
    CreatePromptVersionRequest,
    PromptReleaseEvidenceResponse,
    PromptValidationResponse,
    PromptVersionResponse,
    ReplacePromptGuidanceRequest,
)
from app.application import evaluation_release_gate
from app.application.prompt_validation import validate_prompt
from app.api.dependencies import require_tenant_id
from app.bot_version import get_active_bot_version
from app.domain.prompt_versions import PromptVersion
from app.infrastructure.persistence import prompt_store
from app.infrastructure.persistence.versioning import DraftRevisionConflictError

router = APIRouter(prefix="/api/v1/fin-ai/prompt-versions", tags=["fin-ai-prompt"])


def _actor(raw: str | None) -> str:
    if not raw or not raw.strip():
        raise HTTPException(status_code=400, detail="Missing X-User-Id header")
    return raw.strip()


def _require_editor(raw: str | None) -> None:
    if (raw or "").strip().upper() not in {"OWNER", "ADMIN"}:
        raise HTTPException(status_code=403, detail="Owner or Admin role is required")


async def _bot_id(tenant_id: UUID) -> UUID:
    return (await get_active_bot_version(tenant_id)).id


@router.get("", response_model=list[PromptVersionResponse])
async def list_prompt_versions(
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> list[PromptVersion]:
    _require_editor(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    versions = await prompt_store.list_versions(tenant_id, await _bot_id(tenant_id))
    return versions


@router.post("", status_code=201, response_model=PromptVersionResponse)
async def create_prompt_draft(request: CreatePromptVersionRequest, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_id: str | None = Header(default=None, alias="X-User-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")) -> PromptVersion:
    tenant_id = require_tenant_id(x_tenant_id)
    _require_editor(x_user_role)
    draft = await prompt_store.create_draft(tenant_id, await _bot_id(tenant_id), request.persona, request.instructions, _actor(x_user_id), request.note)
    return draft


@router.post("/validate", response_model=PromptValidationResponse)
async def validate_prompt_guidance(
    request: ReplacePromptGuidanceRequest,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> dict[str, object]:
    require_tenant_id(x_tenant_id)
    _require_editor(x_user_role)
    return validate_prompt(request.persona, request.instructions)


@router.put("/{prompt_version_id}", response_model=PromptVersionResponse)
async def replace_prompt_draft(prompt_version_id: UUID, request: ReplacePromptGuidanceRequest, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_id: str | None = Header(default=None, alias="X-User-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")) -> PromptVersion:
    tenant_id = require_tenant_id(x_tenant_id)
    _require_editor(x_user_role)
    try:
        updated = await prompt_store.replace_draft(
            tenant_id, await _bot_id(tenant_id), prompt_version_id,
            request.persona, request.instructions, request.note, _actor(x_user_id),
        )
    except DraftRevisionConflictError as exc:
        raise HTTPException(status_code=409, detail=str(exc)) from exc
    if updated is None:
        raise HTTPException(status_code=404, detail="Draft prompt version not found")
    return updated


@router.post("/{prompt_version_id}/publish", response_model=PromptVersionResponse)
async def publish_prompt_version(prompt_version_id: UUID, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_id: str | None = Header(default=None, alias="X-User-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")) -> PromptVersion:
    tenant_id = require_tenant_id(x_tenant_id)
    _require_editor(x_user_role)
    bot_version_id = await _bot_id(tenant_id)
    draft = await prompt_store.get_version(tenant_id, bot_version_id, prompt_version_id)
    if draft is None or draft.status.value != "DRAFT":
        raise HTTPException(status_code=404, detail="Draft prompt version not found")
    validation = validate_prompt(draft.persona, draft.instructions)
    if not validation["valid"]:
        raise HTTPException(status_code=409, detail={
            "code": "PROMPT_VALIDATION_FAILED",
            "message": "Fix the instruction checks before publishing.",
            "validation": validation,
        })
    evidence = await evaluation_release_gate.status(
        tenant_id,
        bot_version_id,
        candidate_prompt_version_id=prompt_version_id,
    )
    if not evidence["release_ready"]:
        raise HTTPException(status_code=409, detail={
            "code": "PROMPT_RELEASE_EVIDENCE_REQUIRED",
            "message": "Test this saved draft in Test Lab and resolve the release checks before publishing.",
            "violations": evidence["gate_violations"],
            "snapshot_changes": evidence["snapshot_changes"],
        })
    published = await prompt_store.publish(tenant_id, bot_version_id, prompt_version_id, _actor(x_user_id))
    if published is None:
        raise HTTPException(status_code=404, detail="Draft prompt version not found")
    return published


@router.get("/{prompt_version_id}/release-evidence", response_model=PromptReleaseEvidenceResponse)
async def get_prompt_release_evidence(
    prompt_version_id: UUID,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> dict[str, object]:
    tenant_id = require_tenant_id(x_tenant_id)
    _require_editor(x_user_role)
    bot_version_id = await _bot_id(tenant_id)
    version = await prompt_store.get_version(tenant_id, bot_version_id, prompt_version_id)
    if version is None:
        raise HTTPException(status_code=404, detail="Prompt version not found")
    evidence = await evaluation_release_gate.status(
        tenant_id,
        bot_version_id,
        candidate_prompt_version_id=prompt_version_id,
    )
    return {
        "prompt_version_id": prompt_version_id,
        "ready": evidence["release_ready"],
        "latest_run_id": evidence["latest_run_id"],
        "last_run_at": evidence["last_run_at"],
        "last_run_total": evidence["last_run_total"],
        "last_run_passed": evidence["last_run_passed"],
        "baseline_id": evidence["baseline_id"],
        "snapshot_changes": evidence["snapshot_changes"],
        "violations": evidence["gate_violations"],
    }


@router.post("/{prompt_version_id}/rollback", status_code=201, response_model=PromptVersionResponse)
async def rollback_to_prompt_version(prompt_version_id: UUID, x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"), x_user_id: str | None = Header(default=None, alias="X-User-Id"), x_user_role: str | None = Header(default=None, alias="X-User-Role")) -> PromptVersion:
    tenant_id = require_tenant_id(x_tenant_id)
    _require_editor(x_user_role)
    bot_version_id = await _bot_id(tenant_id)
    source = await prompt_store.get_version(tenant_id, bot_version_id, prompt_version_id)
    if source is None:
        raise HTTPException(status_code=404, detail="Prompt version not found")
    draft = await prompt_store.create_draft(tenant_id, bot_version_id, source.persona, source.instructions, _actor(x_user_id), f"Rollback draft from v{source.version}", source.id)
    return draft
