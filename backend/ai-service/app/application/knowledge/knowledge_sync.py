
from __future__ import annotations

from datetime import datetime, timezone
from uuid import UUID

from app.infrastructure.http import knowledge_gateway as knowledge_service
from app.infrastructure.search import opensearch as osc
from app.infrastructure.vector_store import qdrant as qc
from app.workers.knowledge_sync_worker import ContentChangedEvent
from app.domain.knowledge.chunker import build_chunks
from app.application.knowledge.indexer import (
    SEARCH_INDEX_NAME,
    VECTOR_COLLECTION_NAME,
    chunk_id,
    content_document_id,
    ingest_chunks,
)
from app.domain.models.entities import AuthorityLevel, Visibility
import re

def _parse_java_ts(raw: str) -> datetime:
    return datetime.fromisoformat(raw).replace(tzinfo=timezone.utc)




async def handle_content_changed(event: ContentChangedEvent) -> None:
    document_id = content_document_id(event.content_id)

    await qc.delete_by_document(VECTOR_COLLECTION_NAME, str(document_id))
    await osc.delete_by_document(SEARCH_INDEX_NAME, str(document_id))

    if event.action != "PUBLISHED" or not (event.fin_enabled or event.copilot_enabled):
        return

    data = await knowledge_service.get_content(event.content_id, event.tenant_id)

    chunks = build_chunks(
        document_id=document_id,
        tenant_id=UUID(event.tenant_id),
        text=_clean_html(data["body"]),
        visibility=Visibility[data["visibility"]],
        owner_id=UUID(data["ownerId"]) if data.get("ownerId") else None,
        effective_from=_parse_java_ts(data["effectiveFrom"]),
        effective_to=_parse_java_ts(data["effectiveTo"]) if data.get("effectiveTo") else None,
        authority_level=AuthorityLevel[data["authorityLevel"]],
        fin_enabled=event.fin_enabled,
        copilot_enabled=event.copilot_enabled,
        title=data["title"],
        external_ref=data.get("externalRef"),
    )
    for chunk in chunks:
        chunk.id = chunk_id(document_id, chunk.chunk_index)

    await ingest_chunks(chunks)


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


def _clean_html(html: str) -> str:
    if not html:
        return ""
    text = html
    text = re.sub(r'</?li[^>]*>', ' ', text)
    text = re.sub(r'</?(p|div|h[1-6]|br|tr|ol|ul|table|thead|tbody|tfoot|td|th)[^>]*>', '\n', text)
    text = re.sub(r'<[^>]+>', '', text)
    text = text.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
    text = re.sub(r'\n\s*\n', '\n\n', text)
    return text.strip()
