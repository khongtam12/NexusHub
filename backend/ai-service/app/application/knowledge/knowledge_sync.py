
from __future__ import annotations

import asyncio
import logging
from datetime import datetime, timezone
from uuid import UUID

from app.infrastructure.http import knowledge_gateway as knowledge_service
from app.infrastructure.search import opensearch as osc
from app.infrastructure.vector_store import qdrant as qc
from app.infrastructure.cache import verified_answers
from app.config.settings import settings
from app.workers.knowledge_sync_worker import ContentChangedEvent
from app.domain.knowledge.chunker import build_chunks
from app.application.knowledge.indexer import (
    SEARCH_INDEX_NAME,
    VECTOR_COLLECTION_NAME,
    chunk_id,
    content_document_id,
    ingest_chunks,
)
from app.application.knowledge.ingestion.normalizer import normalize_html
from app.application.knowledge.ingestion.multimodal import (
    append_image_context,
    image_context_from_content,
    media_references_for_section,
    prepare_pdf_text_for_index,
    section_image_urls_from_content,
)
from app.application.knowledge.ingestion.quality_gate import assess_document
from app.application.knowledge.ingestion.versioning import new_index_version, validate_index_counts
from app.application.knowledge import generation_registry
from app.domain.knowledge.models import AuthorityLevel, Visibility

logger = logging.getLogger(__name__)


class KnowledgeContentNotIndexableError(ValueError):

    def __init__(self, content_id: str, flags: list[str]):
        self.content_id = content_id
        self.flags = flags
        super().__init__(
            f"Knowledge content {content_id} is not indexable: {', '.join(flags) or 'unknown quality failure'}"
        )


async def _invalidate_verified_answers(tenant_id: str) -> None:
    if not settings.verified_answer_cache_enabled:
        return
    try:
        await verified_answers.invalidate_tenant(UUID(tenant_id))
    except Exception:
        # Cache must never make an otherwise correct knowledge publish fail.
        logger.warning("verified-answer cache invalidation failed tenant_id=%s", tenant_id, exc_info=True)

def _parse_java_ts(raw: str) -> datetime:
    return datetime.fromisoformat(raw).replace(tzinfo=timezone.utc)




async def handle_content_changed(event: ContentChangedEvent) -> None:
    document_id = content_document_id(event.content_id)

    if event.action != "PUBLISHED" or not (event.fin_enabled or event.copilot_enabled):
        await generation_registry.publish_document_version(
            tenant_id=UUID(event.tenant_id),
            document_id=document_id,
            index_version=None,
            reason=f"Content {event.content_id} unpublished or disabled",
        )
        await _invalidate_verified_answers(event.tenant_id)
        return

    data = await knowledge_service.get_content(event.content_id, event.tenant_id)
    raw_content = data["body"]
    normalized_content = normalize_html(raw_content)
    image_context = image_context_from_content(raw_content, data.get("attachments") or ())
    normalized_content = append_image_context(normalized_content, image_context)
    quality = assess_document(raw_content, normalized_content)
    if not quality.indexable:
        logger.warning(
            "knowledge content skipped by quality gate content_id=%s tenant_id=%s flags=%s",
            event.content_id, event.tenant_id, quality.flags,
        )
        raise KnowledgeContentNotIndexableError(event.content_id, quality.flags)

    index_version = new_index_version()
    attachments = data.get("attachments") or ()
    chunk_source = (
        prepare_pdf_text_for_index(normalized_content, attachments)
        if data.get("connectorKind") == "PDF_UPLOAD" else normalized_content
    ) or normalized_content

    chunks = build_chunks(
        document_id=document_id,
        tenant_id=UUID(event.tenant_id),
        text=chunk_source,
        visibility=Visibility[data["visibility"]],
        owner_id=UUID(data["ownerId"]) if data.get("ownerId") else None,
        effective_from=_parse_java_ts(data["effectiveFrom"]),
        effective_to=_parse_java_ts(data["effectiveTo"]) if data.get("effectiveTo") else None,
        authority_level=AuthorityLevel[data["authorityLevel"]],
        fin_enabled=event.fin_enabled,
        copilot_enabled=event.copilot_enabled,
        title=data["title"],
        external_ref=data.get("externalRef"),
        raw_content_hash=quality.raw_content_hash,
        normalized_content_hash=quality.normalized_content_hash,
        source_version=str(data.get("updatedAt") or data.get("version") or quality.normalized_content_hash[:12]),
        parser_version=quality.parser_version,
        quality_flags=[
            *quality.flags,
            *(["IMAGE_TEXT_UNAVAILABLE"] if image_context.missing_text_count else []),
        ],
        index_version=index_version,
        is_active=False,
        source_image_count=image_context.image_count,
        source_content_id=event.content_id,
        source_type=str(data.get("contentType") or data.get("type") or "DOCUMENT"),
        connector_kind=data.get("connectorKind"),
        id_for_index=lambda index: chunk_id(document_id, index, index_version),
    )
    section_image_urls = section_image_urls_from_content(raw_content)
    for chunk in chunks:
        chunk.media_references = media_references_for_section(
            chunk.section_path,
            attachments,
            chunk_content=chunk.content,
            section_image_urls=section_image_urls,
        )

    await ingest_chunks(chunks)
    vector_count, lexical_count = await asyncio.gather(
        qc.count_by_document_version(VECTOR_COLLECTION_NAME, str(document_id), index_version),
        osc.count_by_document_version(SEARCH_INDEX_NAME, str(document_id), index_version),
    )
    validate_index_counts(len(chunks), vector_count, lexical_count)

    await generation_registry.publish_document_version(
        tenant_id=UUID(event.tenant_id),
        document_id=document_id,
        index_version=index_version,
        source_content_id=event.content_id,
        title=data["title"],
        source_type=str(data.get("contentType") or data.get("type") or "DOCUMENT"),
        source_version=str(data.get("updatedAt") or data.get("version") or quality.normalized_content_hash[:12]),
        searchable_section_count=len(chunks),
        reason=f"Published content {event.content_id}",
    )
    await _invalidate_verified_answers(event.tenant_id)


async def resync_tenant(tenant_id: str) -> dict:
    contents = await knowledge_service.list_contents(tenant_id)
    resynced = 0
    skipped = 0
    failed: list[str] = []
    for content in contents:
        if content.get("status") != "PUBLISHED":
            skipped += 1
            continue
        event = ContentChangedEvent(
            content_id=content["id"],
            tenant_id=tenant_id,
            action="PUBLISHED",
            fin_enabled=bool(content.get("finEnabled", False)),
            copilot_enabled=bool(content.get("copilotEnabled", False)),
        )
        try:
            await handle_content_changed(event)
            resynced += 1
        except Exception as exc:
            failed.append(f"{content['id']}: {exc}")
    return {"resynced": resynced, "skipped": skipped, "failed": failed}


