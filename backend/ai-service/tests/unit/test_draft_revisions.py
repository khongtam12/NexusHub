from __future__ import annotations

from datetime import datetime, timezone
from types import SimpleNamespace
from unittest.mock import AsyncMock
from uuid import uuid4

from app.domain.policy import PolicyRule, PolicyRuleAction, PolicyStage, PolicyVersion, PolicyVersionStatus
from app.domain.prompt_versions import PromptVersion, PromptVersionStatus
from app.infrastructure.persistence import policy_store, prompt_store


def _now() -> datetime:
    return datetime.now(timezone.utc)


async def test_editing_prompt_draft_creates_revision_and_archives_source(monkeypatch):
    tenant_id, bot_id, source_id = uuid4(), uuid4(), uuid4()
    source = PromptVersion(
        id=source_id, tenant_id=tenant_id, bot_version_id=bot_id,
        version=3, status=PromptVersionStatus.DRAFT,
        persona="old persona", instructions="old instructions",
        created_by="owner-1", updated_by="owner-1",
        created_at=_now(), updated_at=_now(),
    ).model_dump(mode="json")
    collection = SimpleNamespace(
        find_one=AsyncMock(side_effect=[source, source]),
        insert_one=AsyncMock(),
        update_one=AsyncMock(return_value=SimpleNamespace(modified_count=1)),
    )
    audit = SimpleNamespace(insert_one=AsyncMock())
    monkeypatch.setattr(prompt_store, "_collection", collection)
    monkeypatch.setattr(prompt_store, "_audit", audit)

    revision = await prompt_store.replace_draft(
        tenant_id, bot_id, source_id, "new persona", "new instructions",
        "Improve customer tone", "owner-2",
    )

    assert revision is not None
    assert revision.id != source_id
    assert revision.version == 4
    assert revision.revision_of == source_id
    assert revision.status is PromptVersionStatus.DRAFT
    inserted = collection.insert_one.await_args.args[0]
    assert inserted["persona"] == "new persona"
    assert inserted["revision_of"] == str(source_id)
    archive_update = collection.update_one.await_args_list[0].args[1]["$set"]
    assert archive_update["status"] == PromptVersionStatus.ARCHIVED.value
    assert archive_update["superseded_by"] == str(revision.id)


async def test_editing_policy_draft_creates_revision_and_archives_source(monkeypatch):
    tenant_id, bot_id, source_id = uuid4(), uuid4(), uuid4()
    old_rule = PolicyRule(
        code="old-rule", stage=PolicyStage.PRE,
        action=PolicyRuleAction.BLOCK, phrases=["old"],
    )
    source = PolicyVersion(
        id=source_id, tenant_id=tenant_id, bot_version_id=bot_id,
        version=2, status=PolicyVersionStatus.DRAFT, rules=[old_rule],
        created_by="admin-1", updated_by="admin-1",
        created_at=_now(), updated_at=_now(),
    ).model_dump(mode="json")
    collection = SimpleNamespace(
        find_one=AsyncMock(side_effect=[source, source]),
        insert_one=AsyncMock(),
        update_one=AsyncMock(return_value=SimpleNamespace(modified_count=1)),
    )
    audit = SimpleNamespace(insert_one=AsyncMock())
    monkeypatch.setattr(policy_store, "_collection", collection)
    monkeypatch.setattr(policy_store, "_audit", audit)
    new_rule = PolicyRule(
        code="new-rule", stage=PolicyStage.POST,
        action=PolicyRuleAction.FORCE_HANDOFF, phrases=["new"],
    )

    revision = await policy_store.replace_draft(
        tenant_id, bot_id, source_id, [new_rule],
        "Route sensitive cases", "admin-2",
    )

    assert revision is not None
    assert revision.id != source_id
    assert revision.version == 3
    assert revision.revision_of == source_id
    assert revision.rules == [new_rule]
    archive_update = collection.update_one.await_args_list[0].args[1]["$set"]
    assert archive_update["status"] == PolicyVersionStatus.ARCHIVED.value
    assert archive_update["superseded_by"] == str(revision.id)
