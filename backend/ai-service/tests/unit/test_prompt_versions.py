from __future__ import annotations

from datetime import datetime, timezone
from uuid import UUID, uuid4

import pytest
from fastapi import HTTPException
from pydantic import ValidationError

from app.api.routers import prompt_versions
from app.application.pipeline.generation import _build_prompt
from app.domain.pipeline.contracts import DraftGenerationInput, SafeChunk
from app.api.contracts.prompt_versions import CreatePromptVersionRequest, PromptGuidanceInput
from app.domain.prompt_versions import PromptVersion, PromptVersionStatus

TENANT = UUID("00000000-0000-0000-0000-000000000001")
BOT = UUID("00000000-0000-0000-0000-0000000000b1")


def _version() -> PromptVersion:
    now = datetime.now(timezone.utc)
    return PromptVersion(
        id=uuid4(), tenant_id=TENANT, bot_version_id=BOT, version=1, status=PromptVersionStatus.DRAFT,
        persona="Trợ lý cửa hàng", instructions="Xưng hô thân thiện và trả lời bằng tiếng Việt.",
        created_by="admin-1", updated_by="admin-1", created_at=now, updated_at=now,
    )


def test_prompt_guidance_rejects_blank_instructions():
    with pytest.raises(ValidationError):
        PromptGuidanceInput(persona="Bot", instructions="   ")


def test_generation_keeps_foundational_rules_before_tenant_instructions():
    prompt, _ = _build_prompt(DraftGenerationInput(
        query="Giá gói Pro?", safe_chunks=[SafeChunk(chunk_id=uuid4(), content="Gói Pro giá 490k.", authority_level="FAQ", effective_from="2026-01-01")],
        bot_persona="Trợ lý cửa hàng", tenant_instructions="Luôn xưng hô thân thiện.",
    ))
    assert "HUONG_DAN_DOANH_NGHIEP" in prompt
    assert prompt.index("cited_chunk_ids") < prompt.index("HUONG_DAN_DOANH_NGHIEP")
    assert prompt.index("HUONG_DAN_DOANH_NGHIEP") < prompt.rindex("DU_LIEU")


async def test_prompt_draft_requires_admin_role():
    with pytest.raises(HTTPException) as exc_info:
        await prompt_versions.create_prompt_draft(
            CreatePromptVersionRequest(persona="Bot", instructions="Trả lời ngắn gọn."),
            x_tenant_id=str(TENANT), x_user_id="reviewer", x_user_role="REVIEWER",
        )
    assert exc_info.value.status_code == 403


async def test_prompt_draft_is_persisted_for_admin(monkeypatch):
    expected = _version()

    async def fake_bot_id(tenant_id):
        return BOT

    async def fake_create(*args):
        assert args[2] == "Trợ lý cửa hàng"
        assert args[3] == "Trả lời ngắn gọn."
        return expected

    monkeypatch.setattr(prompt_versions, "_bot_id", fake_bot_id)
    monkeypatch.setattr(prompt_versions.prompt_store, "create_draft", fake_create)
    response = await prompt_versions.create_prompt_draft(
        CreatePromptVersionRequest(persona="Trợ lý cửa hàng", instructions="Trả lời ngắn gọn."),
        x_tenant_id=str(TENANT), x_user_id="admin-1", x_user_role="ADMIN",
    )
    assert response == expected


async def test_valid_prompt_can_be_published_without_test_lab_evidence(monkeypatch):
    draft = _version()
    published = draft.model_copy(update={
        "status": PromptVersionStatus.PUBLISHED,
        "published_by": "admin-1",
        "published_at": datetime.now(timezone.utc),
    })

    async def fake_bot_id(tenant_id):
        assert tenant_id == TENANT
        return BOT

    async def fake_get_version(tenant_id, bot_version_id, prompt_version_id):
        assert (tenant_id, bot_version_id, prompt_version_id) == (TENANT, BOT, draft.id)
        return draft

    async def fake_publish(tenant_id, bot_version_id, prompt_version_id, actor):
        assert (tenant_id, bot_version_id, prompt_version_id, actor) == (TENANT, BOT, draft.id, "admin-1")
        return published

    async def unexpected_release_gate(*args, **kwargs):
        raise AssertionError("Publishing response guidance must not require Golden Suite evidence")

    monkeypatch.setattr(prompt_versions, "_bot_id", fake_bot_id)
    monkeypatch.setattr(prompt_versions.prompt_store, "get_version", fake_get_version)
    monkeypatch.setattr(prompt_versions.prompt_store, "publish", fake_publish)
    monkeypatch.setattr(prompt_versions.evaluation_release_gate, "status", unexpected_release_gate)

    response = await prompt_versions.publish_prompt_version(
        draft.id,
        x_tenant_id=str(TENANT),
        x_user_id="admin-1",
        x_user_role="ADMIN",
    )

    assert response.status == PromptVersionStatus.PUBLISHED
