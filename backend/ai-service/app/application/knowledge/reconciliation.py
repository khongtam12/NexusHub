"""Inspect and repair drift between Knowledge contents and the active AI index."""

from __future__ import annotations

import asyncio
from dataclasses import dataclass
from datetime import datetime
from uuid import UUID

from app.application.knowledge import generation_registry
from app.application.knowledge.indexer import content_document_id
from app.domain.knowledge.generations import KnowledgeIndexGeneration
from app.infrastructure.http import knowledge_gateway
from app.infrastructure.llm.routing import EMBEDDING_PROFILE
from app.infrastructure.persistence import knowledge_generation_store
from app.workers.knowledge_sync_worker import ContentChangedEvent


@dataclass(frozen=True)
class ExpectedKnowledgeSource:
    content_id: str
    document_id: str
    title: str
    source_version: str
    fin_enabled: bool
    copilot_enabled: bool


@dataclass(frozen=True)
class KnowledgeSyncInspection:
    generation_id: UUID | None
    activated_at: datetime | None
    expected_sources: dict[str, ExpectedKnowledgeSource]
    active_source_count: int
    ready_source_ids: list[str]
    missing_source_ids: list[str]
    stale_source_ids: list[str]
    metadata_backfill_source_ids: list[str]
    unexpected_document_ids: list[str]
    duplicate_source_groups: list[list[str]]

    @property
    def ready(self) -> bool:
        return not (
            self.missing_source_ids
            or self.stale_source_ids
            or self.metadata_backfill_source_ids
            or self.unexpected_document_ids
            or self.duplicate_source_groups
        )

    def evidence(self) -> dict[str, object]:
        return {
            "generationId": str(self.generation_id) if self.generation_id else None,
            "sourceCount": self.active_source_count,
            "expectedSourceCount": len(self.expected_sources),
            "readySourceCount": len(self.ready_source_ids),
            "freshnessVerified": self.ready,
            "missingSourceIds": self.missing_source_ids,
            "staleSourceIds": self.stale_source_ids,
            "metadataBackfillSourceIds": self.metadata_backfill_source_ids,
            "unexpectedDocumentIds": self.unexpected_document_ids,
            "duplicateSourceGroups": self.duplicate_source_groups,
            # Retain the old public key while source metadata is being backfilled.
            "unexpectedSourceIds": self.unexpected_document_ids,
            "activatedAt": self.activated_at,
        }


def _source_version(content: dict) -> str:
    return str(content.get("updatedAt") or content.get("publishedAt") or "")


def expected_sources(contents: list[dict]) -> dict[str, ExpectedKnowledgeSource]:
    result: dict[str, ExpectedKnowledgeSource] = {}
    for content in contents:
        content_id = str(content.get("id") or "").strip()
        if (
            not content_id
            or content.get("status") != "PUBLISHED"
            or not (bool(content.get("finEnabled")) or bool(content.get("copilotEnabled")))
        ):
            continue
        result[content_id] = ExpectedKnowledgeSource(
            content_id=content_id,
            document_id=str(content_document_id(content_id)),
            title=str(content.get("title") or "Knowledge source"),
            source_version=_source_version(content),
            fin_enabled=bool(content.get("finEnabled")),
            copilot_enabled=bool(content.get("copilotEnabled")),
        )
    return result


def inspect_sources(
    contents: list[dict],
    generation: KnowledgeIndexGeneration | None,
) -> KnowledgeSyncInspection:
    expected = expected_sources(contents)
    snapshots = getattr(generation, "source_snapshots", {}) if generation else {}
    manifest = getattr(generation, "document_versions", None) if generation else None
    manifest = manifest or {
        document_id: snapshot.index_version for document_id, snapshot in snapshots.items()
    }
    expected_document_ids = {source.document_id for source in expected.values()}
    ready_ids: list[str] = []
    missing_ids: list[str] = []
    stale_ids: list[str] = []
    metadata_ids: list[str] = []
    title_groups: dict[str, list[str]] = {}

    for source in expected.values():
        normalized_title = " ".join(source.title.casefold().split())
        if normalized_title:
            title_groups.setdefault(normalized_title, []).append(source.content_id)

    for source in expected.values():
        if source.document_id not in manifest:
            missing_ids.append(source.content_id)
            continue
        snapshot = snapshots.get(source.document_id)
        if snapshot is None:
            metadata_ids.append(source.content_id)
            continue
        if snapshot.source_content_id != source.content_id or not snapshot.source_version:
            metadata_ids.append(source.content_id)
            continue
        if source.source_version and snapshot.source_version != source.source_version:
            stale_ids.append(source.content_id)
            continue
        ready_ids.append(source.content_id)

    return KnowledgeSyncInspection(
        generation_id=generation.id if generation else None,
        activated_at=generation.activated_at if generation else None,
        expected_sources=expected,
        active_source_count=len(manifest),
        ready_source_ids=sorted(ready_ids),
        missing_source_ids=sorted(missing_ids),
        stale_source_ids=sorted(stale_ids),
        metadata_backfill_source_ids=sorted(metadata_ids),
        unexpected_document_ids=sorted(set(manifest) - expected_document_ids),
        duplicate_source_groups=sorted(
            (sorted(source_ids) for source_ids in title_groups.values() if len(source_ids) > 1),
            key=lambda source_ids: source_ids[0],
        ),
    )


async def inspect_tenant(tenant_id: UUID) -> KnowledgeSyncInspection:
    generation, contents = await asyncio.gather(
        knowledge_generation_store.get_active(tenant_id, EMBEDDING_PROFILE.profile_id),
        knowledge_gateway.list_contents(str(tenant_id)),
    )
    if generation is not None:
        generation = await generation_registry.enrich_active_source_snapshots(generation)
    return inspect_sources(contents, generation)


_tenant_locks: dict[UUID, asyncio.Lock] = {}


async def reconcile_tenant(tenant_id: UUID) -> dict[str, object]:
    """Repair one tenant from authoritative published Knowledge contents."""
    lock = _tenant_locks.setdefault(tenant_id, asyncio.Lock())
    async with lock:
        before = await inspect_tenant(tenant_id)
        attempted_ids = list(dict.fromkeys([
            *before.missing_source_ids,
            *before.stale_source_ids,
            *before.metadata_backfill_source_ids,
        ]))
        duplicate_ids = {
            source_id
            for group in before.duplicate_source_groups
            for source_id in group
        }
        attempted_ids = [source_id for source_id in attempted_ids if source_id not in duplicate_ids]
        succeeded: list[str] = []
        failures: list[dict[str, str]] = [
            {
                "sourceId": source_id,
                "reason": "Duplicate published source title; archive or rename the duplicate before syncing",
            }
            for source_id in sorted(duplicate_ids)
        ]

        # Import lazily to keep the event handler independent from reconciliation.
        from app.application.knowledge.knowledge_sync import handle_content_changed

        for content_id in attempted_ids:
            source = before.expected_sources[content_id]
            try:
                await handle_content_changed(ContentChangedEvent(
                    content_id=content_id,
                    tenant_id=str(tenant_id),
                    action="PUBLISHED",
                    fin_enabled=source.fin_enabled,
                    copilot_enabled=source.copilot_enabled,
                ))
                succeeded.append(content_id)
            except Exception as exc:
                failures.append({
                    "sourceId": content_id,
                    "reason": f"{type(exc).__name__}: {exc}",
                })

        for document_id in before.unexpected_document_ids:
            try:
                await generation_registry.publish_document_version(
                    tenant_id=tenant_id,
                    document_id=UUID(document_id),
                    index_version=None,
                    actor="knowledge-reconciliation",
                    reason="Remove content that is no longer published or enabled",
                )
            except Exception as exc:
                failures.append({
                    "sourceId": document_id,
                    "reason": f"{type(exc).__name__}: {exc}",
                })

        after = await inspect_tenant(tenant_id)
        removed_count = len(before.unexpected_document_ids) - sum(
            item["sourceId"] in before.unexpected_document_ids for item in failures
        )
        return {
            "attempted": len(attempted_ids) + len(before.unexpected_document_ids) + len(duplicate_ids),
            "succeeded": len(succeeded) + removed_count,
            "failures": failures,
            "status": after.evidence(),
        }
