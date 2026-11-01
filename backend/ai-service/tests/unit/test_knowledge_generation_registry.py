from __future__ import annotations

from datetime import datetime, timezone
from uuid import uuid4

import pytest

from app.application.knowledge import generation_registry
from app.domain.knowledge.generations import (
    KnowledgeGenerationStatus,
    KnowledgeIndexGeneration,
    KnowledgeSourceSnapshot,
)
from app.infrastructure.llm.routing import EMBEDDING_PROFILE


def _generation(document_versions: dict[str, str], *, status=KnowledgeGenerationStatus.ACTIVE):
    return KnowledgeIndexGeneration(
        id=uuid4(),
        tenant_id=uuid4(),
        embedding_profile_id=EMBEDDING_PROFILE.profile_id,
        vector_collection="vectors",
        search_index="search",
        document_versions=document_versions,
        status=status,
        created_by="test",
        created_at=datetime.now(timezone.utc),
    )


async def test_publish_document_creates_snapshot_and_activates_after_validation(monkeypatch):
    tenant_id = uuid4()
    document_id = uuid4()
    previous = _generation({str(uuid4()): "old-v1"})
    candidate = _generation({}, status=KnowledgeGenerationStatus.VALIDATED)
    activated = candidate.model_copy(update={"status": KnowledgeGenerationStatus.ACTIVE})
    created_manifest: dict[str, str] = {}
    created_snapshots = {}
    created_changes = []
    activated_ids = []

    async def fake_get_active(*_args):
        return previous

    async def fake_create_validated(**kwargs):
        created_manifest.update(kwargs["document_versions"])
        created_snapshots.update(kwargs["source_snapshots"])
        created_changes.extend(kwargs["changes"])
        return candidate.model_copy(update={"document_versions": kwargs["document_versions"]})

    async def fake_activate(_tenant, _profile, generation_id, _actor, _reason):
        activated_ids.append(generation_id)
        return activated

    async def count(*_args):
        return 2

    async def no_op(*_args):
        return None

    async def legacy_snapshots(*_args):
        return {}

    monkeypatch.setattr(generation_registry.knowledge_generation_store, "get_active", fake_get_active)
    monkeypatch.setattr(generation_registry.knowledge_generation_store, "create_validated", fake_create_validated)
    monkeypatch.setattr(generation_registry.knowledge_generation_store, "activate", fake_activate)
    monkeypatch.setattr(generation_registry.qdrant, "count_by_document_version", count)
    monkeypatch.setattr(generation_registry.opensearch, "count_by_document_version", count)
    monkeypatch.setattr(generation_registry.qdrant, "set_version_active", no_op)
    monkeypatch.setattr(generation_registry.opensearch, "set_version_active", no_op)
    monkeypatch.setattr(generation_registry.qdrant, "set_other_versions_inactive", no_op)
    monkeypatch.setattr(generation_registry.opensearch, "set_other_versions_inactive", no_op)
    monkeypatch.setattr(generation_registry.qdrant, "set_all_versions_inactive", no_op)
    monkeypatch.setattr(generation_registry.opensearch, "set_all_versions_inactive", no_op)
    monkeypatch.setattr(generation_registry.opensearch, "list_active_source_snapshots", legacy_snapshots)

    result = await generation_registry.publish_document_version(
        tenant_id=tenant_id,
        document_id=document_id,
        index_version="new-v2",
        source_content_id="content-123",
        title="Returns policy",
        source_type="PDF",
        searchable_section_count=7,
    )

    assert created_manifest[str(document_id)] == "new-v2"
    assert previous.document_versions.items() <= created_manifest.items()
    assert created_snapshots[str(document_id)].title == "Returns policy"
    assert created_snapshots[str(document_id)].searchable_section_count == 7
    assert created_changes[0].action.value == "ADDED"
    assert activated_ids == [candidate.id]
    assert result.status is KnowledgeGenerationStatus.ACTIVE


async def test_rollback_refuses_generation_when_physical_version_is_missing(monkeypatch):
    tenant_id = uuid4()
    target = _generation({str(uuid4()): "version-that-is-missing"}, status=KnowledgeGenerationStatus.RETIRED)
    pointer_changes = []

    async def fake_get_generation(*_args):
        return target

    async def fake_get_active(*_args):
        return None

    async def vector_count(*_args):
        return 0

    async def lexical_count(*_args):
        return 1

    async def fake_activate(*args):
        pointer_changes.append(args)
        return target

    monkeypatch.setattr(generation_registry.knowledge_generation_store, "get_generation", fake_get_generation)
    monkeypatch.setattr(generation_registry.knowledge_generation_store, "get_active", fake_get_active)
    monkeypatch.setattr(generation_registry.knowledge_generation_store, "activate", fake_activate)
    monkeypatch.setattr(generation_registry.qdrant, "count_by_document_version", vector_count)
    monkeypatch.setattr(generation_registry.opensearch, "count_by_document_version", lexical_count)

    with pytest.raises(ValueError, match="incomplete"):
        await generation_registry.activate_existing(tenant_id, target.id, "owner", "rollback")

    assert pointer_changes == []


async def test_enriches_legacy_active_generation_with_source_names(monkeypatch):
    document_id = uuid4()
    generation = _generation({str(document_id): "legacy-v1"})

    async def legacy_snapshots(*_args):
        return {
            str(document_id): {
                "document_id": str(document_id),
                "source_content_id": "content-42",
                "title": "Product handbook",
                "source_type": "application/pdf",
                "index_version": "legacy-v1",
                "searchable_section_count": 12,
            }
        }

    monkeypatch.setattr(
        generation_registry.opensearch,
        "list_active_source_snapshots",
        legacy_snapshots,
    )

    enriched = await generation_registry.enrich_active_source_snapshots(generation)

    snapshot = enriched.source_snapshots[str(document_id)]
    assert snapshot.title == "Product handbook"
    assert snapshot.searchable_section_count == 12


async def test_enrich_backfills_source_version_for_existing_legacy_snapshot(monkeypatch):
    document_id = uuid4()
    generation = _generation({str(document_id): "legacy-v1"})
    generation = generation.model_copy(update={
        "source_snapshots": {
            str(document_id): KnowledgeSourceSnapshot(
                document_id=document_id,
                source_content_id="content-42",
                title="Product handbook",
                source_type="application/pdf",
                index_version="legacy-v1",
            )
        }
    })

    async def legacy_snapshots(*_args):
        return {
            str(document_id): {
                "document_id": str(document_id),
                "source_content_id": "content-42",
                "title": "Product handbook",
                "source_type": "application/pdf",
                "source_version": "2026-10-27T10:15:00",
                "index_version": "legacy-v1",
                "searchable_section_count": 12,
            }
        }

    monkeypatch.setattr(
        generation_registry.opensearch,
        "list_active_source_snapshots",
        legacy_snapshots,
    )

    enriched = await generation_registry.enrich_active_source_snapshots(generation)

    assert enriched.source_snapshots[str(document_id)].source_version == "2026-10-27T10:15:00"


async def test_remove_document_creates_removed_generation_change(monkeypatch):
    tenant_id = uuid4()
    document_id = uuid4()
    previous = _generation({str(document_id): "version-1"}).model_copy(update={
        "tenant_id": tenant_id,
        "source_snapshots": {
            str(document_id): KnowledgeSourceSnapshot(
                document_id=document_id,
                source_content_id="content-1",
                title="Old handbook",
                source_type="application/pdf",
                index_version="version-1",
                searchable_section_count=8,
            )
        },
    })
    captured = {}

    async def fake_get_active(*_args):
        return previous

    async def fake_create_validated(**kwargs):
        captured.update(kwargs)
        return previous.model_copy(update={
            "id": uuid4(),
            "status": KnowledgeGenerationStatus.VALIDATED,
            "document_versions": kwargs["document_versions"],
            "source_snapshots": kwargs["source_snapshots"],
            "changes": kwargs["changes"],
        })

    async def fake_activate(_tenant, _profile, generation_id, _actor, _reason):
        return previous.model_copy(update={
            "id": generation_id,
            "status": KnowledgeGenerationStatus.ACTIVE,
            "document_versions": captured["document_versions"],
            "source_snapshots": captured["source_snapshots"],
            "changes": captured["changes"],
        })

    async def no_op(*_args):
        return None

    monkeypatch.setattr(generation_registry.knowledge_generation_store, "get_active", fake_get_active)
    monkeypatch.setattr(generation_registry.knowledge_generation_store, "create_validated", fake_create_validated)
    monkeypatch.setattr(generation_registry.knowledge_generation_store, "activate", fake_activate)
    monkeypatch.setattr(generation_registry.qdrant, "set_all_versions_inactive", no_op)
    monkeypatch.setattr(generation_registry.opensearch, "set_all_versions_inactive", no_op)

    result = await generation_registry.publish_document_version(
        tenant_id=tenant_id,
        document_id=document_id,
        index_version=None,
    )

    assert str(document_id) not in result.document_versions
    assert str(document_id) not in result.source_snapshots
    assert result.changes[0].action.value == "REMOVED"
    assert result.changes[0].title == "Old handbook"
