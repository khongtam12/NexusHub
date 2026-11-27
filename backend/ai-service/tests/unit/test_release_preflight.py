from types import SimpleNamespace
from uuid import uuid4

import pytest
from fastapi import HTTPException

from app.api.routers import release
from app.application import release_preflight
from app.application.knowledge.indexer import content_document_id
from app.domain.channels import ChannelIdentity
from app.domain.deployment import DeploymentMode, DeploymentSettings
from app.domain.handoff import HandoffSettings
from app.domain.knowledge.generations import KnowledgeSourceSnapshot


@pytest.mark.asyncio
async def test_preflight_requires_all_five_gates(monkeypatch):
    tenant_id, bot_id = uuid4(), uuid4()
    document_id = content_document_id("content-1")
    source_version = "2026-10-27T10:15:00"

    async def active(*_args):
        return SimpleNamespace(
            id=uuid4(),
            source_snapshots={
                str(document_id): KnowledgeSourceSnapshot(
                    document_id=document_id,
                    source_content_id="content-1",
                    title="Returns",
                    source_version=source_version,
                    index_version="index-v1",
                )
            },
            activated_at=None,
        )

    async def contents(*_args):
        return [{
            "id": "content-1",
            "status": "PUBLISHED",
            "finEnabled": True,
            "copilotEnabled": False,
            "updatedAt": source_version,
        }]

    async def enriched(generation):
        return generation

    async def published(*_args):
        return SimpleNamespace(
            id=uuid4(), version=3, instructions="Use verified sources.", published_at=None,
        )

    async def published_policy(*_args):
        return SimpleNamespace(id=uuid4(), version=2, rules=[])

    async def evaluation(*_args):
        return {
            "release_ready": True, "last_run_total": 2, "last_run_passed": 2,
            "last_run_failed": 0, "approved": 2, "draft": 0,
            "suite_ready": True, "last_run_at": None,
        }

    async def handoff_settings(*_args):
        return HandoffSettings(tenant_id=tenant_id, bot_version_id=bot_id, configured=True)

    class Directory:
        async def list_channels(self, _tenant_id):
            return [ChannelIdentity(
                id="web-1", channel_type="WEB_WIDGET", display_name="Website",
                active=True, target_inbox_id="support-inbox",
            )]

    monkeypatch.setattr(release_preflight.knowledge_generation_store, "get_active", active)
    monkeypatch.setattr(release_preflight.knowledge_gateway, "list_contents", contents)
    monkeypatch.setattr(release_preflight.generation_registry, "enrich_active_source_snapshots", enriched)
    monkeypatch.setattr(release_preflight.prompt_store, "published", published)
    monkeypatch.setattr(release_preflight.policy_store, "published", published_policy)
    monkeypatch.setattr(release_preflight.evaluation_release_gate, "status", evaluation)
    monkeypatch.setattr(release_preflight.handoff_store, "get", handoff_settings)
    monkeypatch.setattr(release_preflight, "get_channel_directory", lambda: Directory())

    result = await release_preflight.status(tenant_id, bot_id)

    assert result["ready"] is True
    assert [gate["code"] for gate in result["gates"]] == [
        "KNOWLEDGE_SYNCED", "PROMPT_PUBLISHED", "POLICY_PUBLISHED",
        "EVALUATION_PASSED", "HANDOFF_AVAILABLE",
    ]


@pytest.mark.asyncio
async def test_preflight_fails_closed_when_dependency_is_unavailable(monkeypatch):
    async def broken(*_args): raise RuntimeError("mongo unavailable")

    monkeypatch.setattr(release_preflight.knowledge_generation_store, "get_active", broken)
    monkeypatch.setattr(release_preflight.knowledge_gateway, "list_contents", broken)
    monkeypatch.setattr(release_preflight.prompt_store, "published", broken)
    monkeypatch.setattr(release_preflight.policy_store, "published", broken)
    monkeypatch.setattr(release_preflight.evaluation_release_gate, "status", broken)
    monkeypatch.setattr(release_preflight.handoff_store, "get", broken)
    monkeypatch.setattr(release_preflight, "get_channel_directory", lambda: (_ for _ in ()).throw(RuntimeError("channel unavailable")))

    result = await release_preflight.status(uuid4(), uuid4())

    assert result["ready"] is False
    assert all(gate["passed"] is False for gate in result["gates"])


@pytest.mark.asyncio
async def test_preflight_marks_changed_knowledge_as_stale(monkeypatch):
    tenant_id, bot_id = uuid4(), uuid4()
    document_id = content_document_id("content-1")

    async def active(*_args):
        return SimpleNamespace(
            id=uuid4(),
            source_snapshots={
                str(document_id): KnowledgeSourceSnapshot(
                    document_id=document_id,
                    source_content_id="content-1",
                    title="Returns",
                    source_version="old-version",
                    index_version="index-v1",
                )
            },
            activated_at=None,
        )

    async def contents(*_args):
        return [{
            "id": "content-1", "status": "PUBLISHED", "finEnabled": True,
            "copilotEnabled": False, "updatedAt": "new-version",
        }]

    async def enriched(generation):
        return generation

    async def published(*_args):
        return SimpleNamespace(
            id=uuid4(), version=1, instructions="Ground answers.",
            published_at=None, rules=[],
        )

    async def evaluation(*_args):
        return {
            "release_ready": True, "last_run_total": 1, "last_run_passed": 1,
            "last_run_failed": 0, "approved": 1, "draft": 0,
            "suite_ready": True, "last_run_at": None,
        }

    async def handoff_settings(*_args):
        return HandoffSettings(tenant_id=tenant_id, bot_version_id=bot_id, configured=True)

    class Directory:
        async def list_channels(self, _tenant_id):
            return [ChannelIdentity(
                id="web-1", channel_type="WEB_WIDGET", display_name="Website",
                active=True, target_inbox_id="support-inbox",
            )]

    monkeypatch.setattr(release_preflight.knowledge_generation_store, "get_active", active)
    monkeypatch.setattr(release_preflight.knowledge_gateway, "list_contents", contents)
    monkeypatch.setattr(release_preflight.generation_registry, "enrich_active_source_snapshots", enriched)
    monkeypatch.setattr(release_preflight.prompt_store, "published", published)
    monkeypatch.setattr(release_preflight.policy_store, "published", published)
    monkeypatch.setattr(release_preflight.evaluation_release_gate, "status", evaluation)
    monkeypatch.setattr(release_preflight.handoff_store, "get", handoff_settings)
    monkeypatch.setattr(release_preflight, "get_channel_directory", lambda: Directory())

    result = await release_preflight.status(tenant_id, bot_id)
    knowledge_gate = result["gates"][0]

    assert result["ready"] is False
    assert knowledge_gate["passed"] is False
    assert knowledge_gate["evidence"]["freshnessVerified"] is False
    assert knowledge_gate["evidence"]["staleSourceIds"] == ["content-1"]


def test_effective_mode_honors_channel_override_before_type_and_global():
    tenant_id, bot_id = uuid4(), uuid4()
    deployment = DeploymentSettings(
        tenant_id=tenant_id,
        bot_version_id=bot_id,
        mode=DeploymentMode.SHADOW,
        channel_type_modes={"WEB_WIDGET": DeploymentMode.LIVE},
        channel_modes={"web-1": DeploymentMode.OFF},
    )
    channel = ChannelIdentity(
        id="web-1", channel_type="WEB_WIDGET", display_name="Website",
        active=True, target_inbox_id=None,
    )

    assert release_preflight._effective_mode(deployment, channel) is DeploymentMode.OFF


def test_release_targets_only_channels_that_will_effectively_be_live():
    tenant_id, bot_id = uuid4(), uuid4()
    deployment = DeploymentSettings(
        tenant_id=tenant_id,
        bot_version_id=bot_id,
        mode=DeploymentMode.SHADOW,
        channel_modes={"web-1": DeploymentMode.LIVE},
    )
    channels = [
        ChannelIdentity(
            id="web-1", channel_type="WEB_WIDGET", display_name="Website",
            active=True, target_inbox_id="support-inbox",
        ),
        ChannelIdentity(
            id="email-1", channel_type="EMAIL", display_name="Email",
            active=True, target_inbox_id=None,
        ),
    ]

    targets = release_preflight._release_target_channels(channels, deployment)

    assert [channel.id for channel in targets] == ["web-1"]


@pytest.mark.asyncio
async def test_preflight_endpoint_is_owner_admin_only():
    with pytest.raises(HTTPException) as exc_info:
        await release.read_preflight(x_tenant_id=str(uuid4()), x_user_role="MEMBER")

    assert exc_info.value.status_code == 403


@pytest.mark.asyncio
async def test_preflight_is_ready_when_only_advisory_evaluation_gate_is_not_passed(monkeypatch):
    from app.api.contracts.release import ReleasePreflightResponse

    tenant_id, bot_id = uuid4(), uuid4()
    document_id = content_document_id("content-1")
    source_version = "2026-10-27T10:15:00"

    async def active(*_args):
        return SimpleNamespace(
            id=uuid4(),
            source_snapshots={
                str(document_id): KnowledgeSourceSnapshot(
                    document_id=document_id,
                    source_content_id="content-1",
                    title="Returns",
                    source_version=source_version,
                    index_version="index-v1",
                )
            },
            activated_at=None,
        )

    async def contents(*_args):
        return [{
            "id": "content-1",
            "status": "PUBLISHED",
            "finEnabled": True,
            "copilotEnabled": False,
            "updatedAt": source_version,
        }]

    async def enriched(generation):
        return generation

    async def published(*_args):
        return SimpleNamespace(
            id=uuid4(), version=3, instructions="Use verified sources.", published_at=None,
        )

    async def published_policy(*_args):
        return SimpleNamespace(id=uuid4(), version=2, rules=[])

    async def evaluation(*_args):
        return {
            "release_ready": False,
            "last_run_total": 0,
            "last_run_passed": 0,
            "last_run_failed": 0,
            "approved": 0,
            "draft": 0,
            "suite_ready": False,
            "last_run_at": None,
        }

    async def handoff_settings(*_args):
        return HandoffSettings(tenant_id=tenant_id, bot_version_id=bot_id, configured=True)

    class Directory:
        async def list_channels(self, _tenant_id):
            return [ChannelIdentity(
                id="web-1", channel_type="WEB_WIDGET", display_name="Website",
                active=True, target_inbox_id="support-inbox",
            )]

    monkeypatch.setattr(release_preflight.knowledge_generation_store, "get_active", active)
    monkeypatch.setattr(release_preflight.knowledge_gateway, "list_contents", contents)
    monkeypatch.setattr(release_preflight.generation_registry, "enrich_active_source_snapshots", enriched)
    monkeypatch.setattr(release_preflight.prompt_store, "published", published)
    monkeypatch.setattr(release_preflight.policy_store, "published", published_policy)
    monkeypatch.setattr(release_preflight.evaluation_release_gate, "status", evaluation)
    monkeypatch.setattr(release_preflight.handoff_store, "get", handoff_settings)
    monkeypatch.setattr(release_preflight, "get_channel_directory", lambda: Directory())

    result = await release_preflight.status(tenant_id, bot_id)
    validated = ReleasePreflightResponse.model_validate(result)

    assert validated.ready is True
    by_code = {gate.code: gate for gate in validated.gates}
    assert by_code["EVALUATION_PASSED"].passed is False
    assert by_code["EVALUATION_PASSED"].blocking is False
    for code in ("KNOWLEDGE_SYNCED", "PROMPT_PUBLISHED", "POLICY_PUBLISHED", "HANDOFF_AVAILABLE"):
        assert by_code[code].passed is True
        assert by_code[code].blocking is True
