from __future__ import annotations

from types import SimpleNamespace
from uuid import uuid4

import pytest

from app.application import golden_suite
from app.domain.knowledge.generations import KnowledgeGenerationStatus
from app.domain.policy import PolicyVersionStatus
from app.domain.prompt_versions import PromptVersionStatus


async def test_prepare_freezes_selected_candidate_versions(monkeypatch):
    tenant_id = uuid4()
    bot_id = uuid4()
    prompt_id = uuid4()
    policy_id = uuid4()
    generation_id = uuid4()
    cases = [SimpleNamespace(id=uuid4())]

    async def latest(*_args):
        return None

    async def list_goldens(*_args, **_kwargs):
        return cases

    async def active_bot(*_args):
        return SimpleNamespace(id=bot_id, prompt_version_id=None, policy_version_id=None)

    async def prompt(*_args):
        return SimpleNamespace(id=prompt_id, status=PromptVersionStatus.DRAFT)

    async def policy(*_args):
        return SimpleNamespace(id=policy_id, status=PolicyVersionStatus.DRAFT)

    async def generation(*_args):
        return SimpleNamespace(id=generation_id, status=KnowledgeGenerationStatus.VALIDATED)

    async def create(run):
        return run

    monkeypatch.setattr(golden_suite.test_lab_store, "latest_suite_run", latest)
    monkeypatch.setattr(golden_suite.test_lab_store, "list_goldens", list_goldens)
    monkeypatch.setattr(golden_suite, "get_active_bot_version", active_bot)
    monkeypatch.setattr(golden_suite.prompt_store, "get_version", prompt)
    monkeypatch.setattr(golden_suite.policy_store, "get_version", policy)
    monkeypatch.setattr(golden_suite.knowledge_generation_store, "get_generation", generation)
    monkeypatch.setattr(golden_suite.test_lab_store, "create_suite_run", create)

    run, snapshotted_cases = await golden_suite.prepare(
        tenant_id,
        bot_id,
        "owner-1",
        prompt_version_id=prompt_id,
        policy_version_id=policy_id,
        knowledge_generation_id=generation_id,
    )

    assert snapshotted_cases == cases
    assert run.snapshot is not None
    assert run.snapshot.prompt_version_id == prompt_id
    assert run.snapshot.policy_version_id == policy_id
    assert run.snapshot.knowledge_generation_id == generation_id


async def test_prepare_rejects_archived_prompt_candidate(monkeypatch):
    tenant_id = uuid4()
    bot_id = uuid4()
    prompt_id = uuid4()

    async def none(*_args):
        return None

    async def cases(*_args, **_kwargs):
        return [SimpleNamespace(id=uuid4())]

    async def active_bot(*_args):
        return SimpleNamespace(id=bot_id, prompt_version_id=None, policy_version_id=None)

    async def archived_prompt(*_args):
        return SimpleNamespace(id=prompt_id, status=PromptVersionStatus.ARCHIVED)

    monkeypatch.setattr(golden_suite.test_lab_store, "latest_suite_run", none)
    monkeypatch.setattr(golden_suite.test_lab_store, "list_goldens", cases)
    monkeypatch.setattr(golden_suite, "get_active_bot_version", active_bot)
    monkeypatch.setattr(golden_suite.prompt_store, "get_version", archived_prompt)

    with pytest.raises(ValueError, match="Archived prompt"):
        await golden_suite.prepare(
            tenant_id,
            bot_id,
            "owner-1",
            prompt_version_id=prompt_id,
        )
