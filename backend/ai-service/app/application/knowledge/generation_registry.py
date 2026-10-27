from __future__ import annotations

import asyncio
from uuid import UUID

from app.application.knowledge.indexer import SEARCH_INDEX_NAME, VECTOR_COLLECTION_NAME
from app.domain.knowledge.generations import (
    KnowledgeGenerationChange,
    KnowledgeGenerationChangeAction,
    KnowledgeIndexGeneration,
    KnowledgeSourceSnapshot,
)
from app.infrastructure.llm.routing import EMBEDDING_PROFILE
from app.infrastructure.persistence import knowledge_generation_store
from app.infrastructure.search import opensearch
from app.infrastructure.vector_store import qdrant


async def _baseline_state(
    tenant_id: UUID,
) -> tuple[dict[str, str], dict[str, KnowledgeSourceSnapshot]]:
    active = await knowledge_generation_store.get_active(
        tenant_id, EMBEDDING_PROFILE.profile_id
    )
    if active is not None:
        manifest = dict(active.document_versions)
        snapshots = dict(active.source_snapshots)
        if len(snapshots) < len(manifest):
            legacy = await opensearch.list_active_source_snapshots(SEARCH_INDEX_NAME, str(tenant_id))
            for document_id, snapshot in legacy.items():
                if document_id in manifest and document_id not in snapshots:
                    snapshots[document_id] = KnowledgeSourceSnapshot.model_validate(snapshot)
        return manifest, snapshots
    # Backfill the first registry generation from the already active legacy index.
    legacy = await opensearch.list_active_source_snapshots(SEARCH_INDEX_NAME, str(tenant_id))
    snapshots = {
        document_id: KnowledgeSourceSnapshot.model_validate(snapshot)
        for document_id, snapshot in legacy.items()
    }
    return (
        {document_id: snapshot.index_version for document_id, snapshot in snapshots.items()},
        snapshots,
    )


async def enrich_active_source_snapshots(
    generation: KnowledgeIndexGeneration,
) -> KnowledgeIndexGeneration:
    """Add display metadata to a legacy active generation without mutating history."""
    missing_snapshots = set(generation.document_versions) - set(generation.source_snapshots)
    missing_source_versions = {
        document_id
        for document_id, snapshot in generation.source_snapshots.items()
        if snapshot.source_version is None
    }
    if not missing_snapshots and not missing_source_versions:
        return generation
    legacy = await opensearch.list_active_source_snapshots(
        generation.search_index, str(generation.tenant_id)
    )
    snapshots = dict(generation.source_snapshots)
    for document_id, value in legacy.items():
        if generation.document_versions.get(document_id) != value.get("index_version"):
            continue
        if document_id not in snapshots:
            snapshots[document_id] = KnowledgeSourceSnapshot.model_validate(value)
            continue
        if snapshots[document_id].source_version is None and value.get("source_version"):
            snapshots[document_id] = snapshots[document_id].model_copy(
                update={"source_version": str(value["source_version"])}
            )
    return generation.model_copy(update={"source_snapshots": snapshots})


async def _apply_manifest(
    target: KnowledgeIndexGeneration,
    previous: KnowledgeIndexGeneration | None,
) -> None:
    previous_documents = set(previous.document_versions) if previous else set()
    target_documents = set(target.document_versions)

    for document_id, index_version in target.document_versions.items():
        vector_count, lexical_count = await asyncio.gather(
            qdrant.count_by_document_version(VECTOR_COLLECTION_NAME, document_id, index_version),
            opensearch.count_by_document_version(SEARCH_INDEX_NAME, document_id, index_version),
        )
        if vector_count < 1 or lexical_count < 1 or vector_count != lexical_count:
            raise ValueError(
                "Knowledge generation cannot be activated because document version "
                f"is incomplete document_id={document_id} index_version={index_version} "
                f"vector_count={vector_count} lexical_count={lexical_count}"
            )

    # Payload activation is retained for legacy readers. Generation-aware retrieval
    # uses the Mongo active pointer and exact manifest, so pointer replacement remains
    # the actual atomic cut-over boundary.
    for document_id, index_version in target.document_versions.items():
        await asyncio.gather(
            qdrant.set_version_active(VECTOR_COLLECTION_NAME, document_id, index_version, True),
            opensearch.set_version_active(SEARCH_INDEX_NAME, document_id, index_version, True),
        )
        await asyncio.gather(
            qdrant.set_other_versions_inactive(VECTOR_COLLECTION_NAME, document_id, index_version),
            opensearch.set_other_versions_inactive(SEARCH_INDEX_NAME, document_id, index_version),
        )

    for document_id in previous_documents - target_documents:
        await asyncio.gather(
            qdrant.set_all_versions_inactive(VECTOR_COLLECTION_NAME, document_id),
            opensearch.set_all_versions_inactive(SEARCH_INDEX_NAME, document_id),
        )


async def publish_document_version(
    *,
    tenant_id: UUID,
    document_id: UUID,
    index_version: str | None,
    source_content_id: str | None = None,
    title: str | None = None,
    source_type: str | None = None,
    source_version: str | None = None,
    searchable_section_count: int = 0,
    actor: str = "knowledge-sync",
    reason: str | None = None,
) -> KnowledgeIndexGeneration:
    previous = await knowledge_generation_store.get_active(
        tenant_id, EMBEDDING_PROFILE.profile_id
    )
    manifest, source_snapshots = await _baseline_state(tenant_id)
    document_key = str(document_id)
    previous_version = manifest.get(document_key)
    previous_snapshot = source_snapshots.get(document_key)
    if index_version is None:
        manifest.pop(document_key, None)
        source_snapshots.pop(document_key, None)
        action = KnowledgeGenerationChangeAction.REMOVED
    else:
        manifest[document_key] = index_version
        source_snapshots[document_key] = KnowledgeSourceSnapshot(
            document_id=document_id,
            source_content_id=source_content_id or (previous_snapshot.source_content_id if previous_snapshot else None),
            title=title or (previous_snapshot.title if previous_snapshot else "Knowledge source"),
            source_type=source_type or (previous_snapshot.source_type if previous_snapshot else None),
            source_version=source_version or (previous_snapshot.source_version if previous_snapshot else None),
            index_version=index_version,
            searchable_section_count=searchable_section_count,
        )
        action = (
            KnowledgeGenerationChangeAction.UPDATED
            if previous_version is not None
            else KnowledgeGenerationChangeAction.ADDED
        )

    change = KnowledgeGenerationChange(
        document_id=document_id,
        source_content_id=source_content_id or (previous_snapshot.source_content_id if previous_snapshot else None),
        title=title or (previous_snapshot.title if previous_snapshot else "Knowledge source"),
        action=action,
        previous_index_version=previous_version,
        current_index_version=index_version,
    )

    candidate = await knowledge_generation_store.create_validated(
        tenant_id=tenant_id,
        embedding_profile_id=EMBEDDING_PROFILE.profile_id,
        vector_collection=VECTOR_COLLECTION_NAME,
        search_index=SEARCH_INDEX_NAME,
        document_versions=manifest,
        source_snapshots=source_snapshots,
        changes=[change],
        previous_generation_id=previous.id if previous else None,
        actor=actor,
        reason=reason,
    )
    await _apply_manifest(candidate, previous)
    activated = await knowledge_generation_store.activate(
        tenant_id, EMBEDDING_PROFILE.profile_id, candidate.id, actor, reason
    )
    if activated is None:
        raise RuntimeError(f"Failed to activate knowledge generation {candidate.id}")
    return activated


async def activate_existing(
    tenant_id: UUID,
    generation_id: UUID,
    actor: str,
    reason: str | None,
) -> KnowledgeIndexGeneration | None:
    target = await knowledge_generation_store.get_generation(
        tenant_id, EMBEDDING_PROFILE.profile_id, generation_id
    )
    if target is None:
        return None
    previous = await knowledge_generation_store.get_active(
        tenant_id, EMBEDDING_PROFILE.profile_id
    )
    await _apply_manifest(target, previous)
    return await knowledge_generation_store.activate(
        tenant_id, EMBEDDING_PROFILE.profile_id, generation_id, actor, reason
    )
