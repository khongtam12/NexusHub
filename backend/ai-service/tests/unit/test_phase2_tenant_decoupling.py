from datetime import datetime, timezone
from uuid import uuid4

import pytest

from app import bot_version
from app.application import evaluation_release_gate
from app.domain.deployment import DeploymentMode
from app.domain.evaluation.test_lab import GoldenSuiteSnapshot
from app.domain.knowledge.generations import KnowledgeGenerationStatus
from app.infrastructure.persistence import (
    deployment_store,
    handoff_store,
    knowledge_generation_store,
    policy_store,
    prompt_store,
    test_lab_store,
)


class _FakeCollection:
    def __init__(self, docs: list[dict]):
        self.docs = docs
        self.last_query: dict | None = None

    async def find_one(self, query: dict, **_kwargs):
        self.last_query = query
        for doc in self.docs:
            if all(doc.get(k) == v for k, v in query.items()):
                return doc
        return None


@pytest.mark.asyncio
async def test_core_tenant_config_stores_survive_bot_version_change(monkeypatch):
    tenant_id = uuid4()
    old_bot_id = uuid4()
    new_bot_id = uuid4()
    now = datetime.now(timezone.utc)

    prompt_col = _FakeCollection([{
        "id": str(uuid4()),
        "tenant_id": str(tenant_id),
        "bot_version_id": str(old_bot_id),
        "version": 4,
        "status": "PUBLISHED",
        "persona": "Friendly",
        "instructions": "Be helpful.",
        "created_by": "owner-1",
        "updated_by": "owner-1",
        "created_at": now.isoformat(),
        "updated_at": now.isoformat(),
    }])
    policy_col = _FakeCollection([{
        "id": str(uuid4()),
        "tenant_id": str(tenant_id),
        "bot_version_id": str(old_bot_id),
        "version": 7,
        "status": "PUBLISHED",
        "rules": [],
        "created_by": "owner-1",
        "updated_by": "owner-1",
        "created_at": now.isoformat(),
        "updated_at": now.isoformat(),
    }])
    handoff_col = _FakeCollection([{
        "tenant_id": str(tenant_id),
        "bot_version_id": str(old_bot_id),
        "configured": True,
        "max_clarification_attempts": 2,
        "attach_conversation_summary": True,
        "customer_message_enabled": True,
        "customer_message": "Connecting you to support.",
        "updated_at": now.isoformat(),
    }])
    deployment_col = _FakeCollection([{
        "tenant_id": str(tenant_id),
        "bot_version_id": str(old_bot_id),
        "mode": "LIVE",
        "channel_type_modes": {},
        "channel_modes": {},
        "updated_at": now.isoformat(),
    }])

    monkeypatch.setattr(prompt_store, "_collection", prompt_col)
    monkeypatch.setattr(policy_store, "_collection", policy_col)
    monkeypatch.setattr(handoff_store, "_collection", handoff_col)
    monkeypatch.setattr(deployment_store, "_collection", deployment_col)

    prompt = await prompt_store.published(tenant_id, new_bot_id)
    policy = await policy_store.published(tenant_id, new_bot_id)
    handoff = await handoff_store.get(tenant_id, new_bot_id)
    deployment = await deployment_store.get(tenant_id, new_bot_id)

    assert prompt is not None and prompt.version == 4
    assert "bot_version_id" not in (prompt_col.last_query or {})
    assert policy is not None and policy.version == 7
    assert "bot_version_id" not in (policy_col.last_query or {})
    assert handoff.configured is True
    assert "bot_version_id" not in (handoff_col.last_query or {})
    assert deployment.mode is DeploymentMode.LIVE
    assert "bot_version_id" not in (deployment_col.last_query or {})


@pytest.mark.asyncio
async def test_test_lab_store_reads_survive_bot_version_change(monkeypatch):
    tenant_id = uuid4()
    old_bot_id = uuid4()
    new_bot_id = uuid4()
    now = datetime.now(timezone.utc)

    baseline_id = uuid4()
    run_id = uuid4()
    baselines_col = _FakeCollection([{
        "id": str(baseline_id),
        "tenant_id": str(tenant_id),
        "bot_version_id": str(old_bot_id),
        "run_id": str(run_id),
        "case_ids": [],
        "snapshot": {
            "prompt_version_id": None,
            "policy_version_id": None,
            "knowledge_generation_id": None,
            "embedding_profile_id": "embed-v1",
            "model_profile_id": "gemini:2.0-flash",
            "system_prompt_version": "v1",
        },
        "metrics": {
            "recall_at_k": 1.0,
            "mrr_at_k": 1.0,
            "ndcg_at_k": 1.0,
            "quality_pass_rate": 1.0,
        },
        "gate": {
            "passed": True,
            "critical_total": 0,
            "critical_passed": 0,
            "quality_total": 1,
            "quality_passed": 1,
            "quality_pass_rate": 1.0,
            "quality_min_pass_rate": 0.9,
            "violations": [],
        },
        "tolerance": {
            "quality_pass_rate_drop": 0.02,
            "recall_at_k_drop": 0.02,
            "mrr_at_k_drop": 0.02,
            "ndcg_at_k_drop": 0.02,
        },
        "approved_by": "owner-1",
        "approved_at": now.isoformat(),
    }])
    monkeypatch.setattr(test_lab_store, "_suite_baselines", baselines_col)

    baseline = await test_lab_store.get_suite_baseline(tenant_id, new_bot_id)
    assert baseline is not None
    assert baseline.id == baseline_id
    assert "bot_version_id" not in (baselines_col.last_query or {})


@pytest.mark.asyncio
async def test_knowledge_generation_dual_read_fallback_across_embedding_profiles(monkeypatch):
    tenant_id = uuid4()
    generation_id = uuid4()
    now = datetime.now(timezone.utc)

    pointers_col = _FakeCollection([{
        "tenant_id": str(tenant_id),
        "embedding_profile_id": "embed-v1",
        "generation_id": str(generation_id),
        "updated_at": now.isoformat(),
    }])
    generations_col = _FakeCollection([{
        "id": str(generation_id),
        "tenant_id": str(tenant_id),
        "embedding_profile_id": "embed-v1",
        "vector_collection": "kb_v1",
        "search_index": "kb_v1",
        "document_versions": {},
        "source_snapshots": {},
        "changes": [],
        "status": KnowledgeGenerationStatus.ACTIVE.value,
        "created_by": "sync",
        "created_at": now.isoformat(),
    }])

    monkeypatch.setattr(knowledge_generation_store, "_active_pointers", pointers_col)
    monkeypatch.setattr(knowledge_generation_store, "_generations", generations_col)

    strict = await knowledge_generation_store.get_active(tenant_id, "embed-v2")
    dual_read = await knowledge_generation_store.get_active_for_tenant(tenant_id, "embed-v2")

    assert strict is None
    assert dual_read is not None
    assert dual_read.id == generation_id
    assert dual_read.embedding_profile_id == "embed-v1"


def test_evaluation_snapshot_separates_tenant_and_platform_changes():
    prompt_a = uuid4()
    policy_a = uuid4()
    gen_a = uuid4()

    evaluated = GoldenSuiteSnapshot(
        prompt_version_id=prompt_a,
        policy_version_id=policy_a,
        knowledge_generation_id=gen_a,
        embedding_profile_id="embed-v1",
        model_profile_id="gemini:2.0-flash",
        system_prompt_version="v1",
    )
    platform_upgraded = evaluated.model_copy(update={
        "model_profile_id": "gemini:2.5-pro",
        "embedding_profile_id": "embed-v2",
    })

    tenant_changes = evaluation_release_gate._snapshot_changes(
        evaluated, platform_upgraded, evaluation_release_gate._TENANT_SNAPSHOT_FIELDS
    )
    platform_changes = evaluation_release_gate._snapshot_changes(
        evaluated, platform_upgraded, evaluation_release_gate._PLATFORM_SNAPSHOT_FIELDS
    )

    assert tenant_changes == []
    assert platform_changes == ["Embedding settings", "AI model"]


@pytest.mark.asyncio
async def test_active_bot_version_includes_runtime_snapshot(monkeypatch):
    tenant_id = uuid4()

    async def fake_none(*_args):
        return None

    monkeypatch.setattr(bot_version.policy_store, "published", fake_none)
    monkeypatch.setattr(bot_version.prompt_store, "published", fake_none)

    config = await bot_version.get_active_bot_version(tenant_id)
    assert config.id == bot_version.default_bot_version_id(tenant_id)
    assert config.runtime_snapshot is not None
    assert config.runtime_snapshot.engine_version == bot_version.ENGINE_VERSION
    assert config.runtime_snapshot.embedding_profile_id
    assert config.runtime_snapshot.model_profile_id


@pytest.mark.asyncio
async def test_run_golden_suite_endpoint_executes_real_prepare_without_409(monkeypatch):
    from types import SimpleNamespace
    from app.api.routers import test_lab as test_lab_router
    from app.application import golden_suite
    from app.domain.evaluation.test_lab import (
        GoldenCase,
        GoldenCaseStatus,
        GoldenSuiteRunStatus,
        JudgeEnforcementSnapshot,
        TestLabOutcome,
    )

    tenant_id = uuid4()
    now = datetime.now(timezone.utc)
    approved_cases = [
        GoldenCase(
            id=uuid4(),
            tenant_id=tenant_id,
            question=f"Question {idx}",
            expected_behavior=TestLabOutcome.ANSWER,
            status=GoldenCaseStatus.APPROVED,
            created_by="owner-1",
            created_at=now,
        )
        for idx in range(5)
    ]
    published_events = []

    async def fake_latest(*_args):
        return None

    async def fake_list_goldens(*_args, **_kwargs):
        return approved_cases

    async def fake_create_suite_run(run):
        return run

    async def fake_judge_snapshot(*_args):
        return JudgeEnforcementSnapshot()

    async def fake_bot(_tenant_id):
        return SimpleNamespace(
            id=bot_version.default_bot_version_id(_tenant_id),
            prompt_version_id=None,
            policy_version_id=None,
        )

    async def fake_generation(*_args):
        return None

    async def fake_publish(event):
        published_events.append(event)

    monkeypatch.setattr(golden_suite.test_lab_store, "latest_suite_run", fake_latest)
    monkeypatch.setattr(golden_suite.test_lab_store, "list_goldens", fake_list_goldens)
    monkeypatch.setattr(golden_suite.test_lab_store, "create_suite_run", fake_create_suite_run)
    monkeypatch.setattr(golden_suite.judge_enforcement, "snapshot", fake_judge_snapshot)
    monkeypatch.setattr(golden_suite, "get_active_bot_version", fake_bot)
    monkeypatch.setattr(golden_suite.knowledge_generation_store, "get_active", fake_generation)
    monkeypatch.setattr(test_lab_router.golden_suite_worker, "publish", fake_publish)

    response = await test_lab_router.run_golden_suite(
        request=None,
        x_tenant_id=str(tenant_id),
        x_user_id="owner-1",
        x_user_role="OWNER",
    )

    assert response.status is GoldenSuiteRunStatus.PENDING
    assert response.total == 5
    assert len(published_events) == 1
    assert published_events[0].tenant_id == str(tenant_id)


@pytest.mark.asyncio
async def test_bot_version_uses_last_verified_policy_and_flags_unavailable_when_empty(monkeypatch):
    from app.domain.policy import PolicyRule, PolicyRuleAction, PolicyStage, PolicyVersion, PolicyVersionStatus

    tenant_uncached = uuid4()
    tenant_cached = uuid4()
    now = datetime.now(timezone.utc)
    bot_version._LAST_VERIFIED_POLICY.pop(tenant_uncached, None)
    bot_version._LAST_VERIFIED_POLICY.pop(tenant_cached, None)

    custom_rule = PolicyRule(
        code="block-secret",
        stage=PolicyStage.PRE,
        action=PolicyRuleAction.BLOCK,
        phrases=["secret phrase"],
    )
    published_policy = PolicyVersion(
        id=uuid4(),
        tenant_id=tenant_cached,
        version=2,
        status=PolicyVersionStatus.PUBLISHED,
        rules=[custom_rule],
        created_by="owner-1",
        updated_by="owner-1",
        created_at=now,
        updated_at=now,
    )

    async def fake_ok_policy(tid, *_args):
        return published_policy if tid == tenant_cached else None

    async def fake_none(*_args):
        return None

    async def broken_store(*_args):
        raise RuntimeError("mongo timeout")

    monkeypatch.setattr(bot_version.policy_store, "published", fake_ok_policy)
    monkeypatch.setattr(bot_version.prompt_store, "published", fake_none)
    first = await bot_version.get_active_bot_version(tenant_cached)
    assert first.policy_version_id == published_policy.id
    assert first.policy_unavailable is False

    # Now simulate a MongoDB outage
    monkeypatch.setattr(bot_version.policy_store, "published", broken_store)
    monkeypatch.setattr(bot_version.prompt_store, "published", broken_store)

    recovered = await bot_version.get_active_bot_version(tenant_cached)
    assert recovered.policy_unavailable is False
    assert recovered.policy_version_id == published_policy.id
    assert [r.code for r in recovered.policy_rules] == ["block-secret"]

    uncached = await bot_version.get_active_bot_version(tenant_uncached)
    assert uncached.policy_unavailable is True
    assert uncached.policy_version_id is None


@pytest.mark.asyncio
async def test_live_turn_fails_closed_when_tenant_has_no_published_policy(monkeypatch):
    from app.application.conversations import turn_handler
    from app.domain.channels import ChannelType
    from app.domain.deployment import RuntimeDeploymentContext
    from seed_data.demo_bot_version import DEMO_RUNTIME_LIMITS

    tenant_id = uuid4()
    bot_id = bot_version.default_bot_version_id(tenant_id)
    handoff_calls = []

    async def fake_get_conversation(conversation_id, _tenant_id):
        return {
            "data": {
                "id": conversation_id,
                "tenantId": str(tenant_id),
                "contactId": "contact-1",
                "channelId": "chan-1",
                "channelType": "WEB_WIDGET",
                "status": "BOT_HANDLED",
            }
        }

    async def fake_bot(_tenant_id):
        return bot_version.BotVersionConfig(
            id=bot_id,
            tenant_id=tenant_id,
            runtime_limits=bot_version.RuntimeLimits(**DEMO_RUNTIME_LIMITS),
            policy_rules=[],
            policy_version_id=None,
            policy_unavailable=False,
        )

    async def fake_resolve_context(*_args):
        return RuntimeDeploymentContext(
            tenant_id=tenant_id,
            bot_version_id=bot_id,
            channel_id="chan-1",
            channel_type=ChannelType.WEB_WIDGET,
            mode=DeploymentMode.LIVE,
        )

    async def fake_ownership(*_args):
        return True

    async def fake_emit(*_args, **_kwargs):
        return None

    async def fake_contact(*_args):
        return {"id": "contact-1", "tenantId": str(tenant_id)}

    async def fake_messages(*_args, **_kwargs):
        return []

    async def fake_create_turn(*_args):
        return None

    async def fake_handoff(**kwargs):
        handoff_calls.append(kwargs)

    async def must_not_run_pipeline(*_args, **_kwargs):
        raise AssertionError("Live turn must not run pipeline without a verified published policy")

    monkeypatch.setattr(turn_handler.external_services, "get_conversation", fake_get_conversation)
    monkeypatch.setattr(turn_handler, "_resolve_active_bot_version", fake_bot)
    monkeypatch.setattr(turn_handler.deployment_control, "resolve_context", fake_resolve_context)
    monkeypatch.setattr(turn_handler, "ensure_mode_ownership", fake_ownership)
    monkeypatch.setattr(turn_handler, "emit_event", fake_emit)
    monkeypatch.setattr(turn_handler.external_services, "get_contact", fake_contact)
    monkeypatch.setattr(turn_handler.external_services, "list_recent_messages", fake_messages)
    monkeypatch.setattr(turn_handler.conversation_state_store, "create_turn", fake_create_turn)
    monkeypatch.setattr(turn_handler, "handoff", fake_handoff)
    monkeypatch.setattr(turn_handler, "run_pipeline", must_not_run_pipeline)

    await turn_handler.handle_turn("conv-1", "msg-1", "Hello", str(tenant_id))

    assert len(handoff_calls) == 1
    assert handoff_calls[0]["reason"] == "policy_unavailable"
