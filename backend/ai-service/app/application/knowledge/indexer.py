from __future__ import annotations

import asyncio
import uuid

from qdrant_client import models as qmodels

from app.domain.knowledge.models import KBChunk
from app.infrastructure.llm import gateway as llm_gateway
from app.infrastructure.llm.routing import EMBEDDING_PROFILE
from app.infrastructure.search import opensearch
from app.infrastructure.vector_store import qdrant

VECTOR_COLLECTION_NAME = EMBEDDING_PROFILE.vector_collection
SEARCH_INDEX_NAME = EMBEDDING_PROFILE.search_index
COLLECTION_NAME = SEARCH_INDEX_NAME
_NAMESPACE = uuid.uuid5(uuid.NAMESPACE_URL, "nexushub-ai-service:flowdesk-demo")


def content_document_id(content_id: str) -> uuid.UUID:
    return uuid.uuid5(_NAMESPACE, f"knowledge-content:{content_id}")


def chunk_id(document_id: uuid.UUID, chunk_index: int, index_version: str | None = None) -> uuid.UUID:
    suffix = f":{index_version}" if index_version else ""
    return uuid.uuid5(_NAMESPACE, f"chunk:{document_id}:{chunk_index}{suffix}")


def document_id(filename: str) -> uuid.UUID:
    return uuid.uuid5(_NAMESPACE, f"document:{filename}")


def _payload(chunk: KBChunk) -> dict:
    return {
        "document_id": str(chunk.document_id), "tenant_id": str(chunk.tenant_id),
        "source_content_id": chunk.source_content_id, "source_type": chunk.source_type,
        "chunk_index": chunk.chunk_index, "content": chunk.content, "title": chunk.title,
        "external_ref": chunk.external_ref, "visibility": chunk.visibility.value,
        "owner_id": str(chunk.owner_id) if chunk.owner_id else None,
        "effective_from": chunk.effective_from.isoformat(),
        "effective_to": chunk.effective_to.isoformat() if chunk.effective_to else None,
        "authority_level": chunk.authority_level.value, "fin_enabled": chunk.fin_enabled,
        "copilot_enabled": chunk.copilot_enabled,
        "section_path": chunk.section_path, "section_title": chunk.section_title,
        "previous_chunk_id": str(chunk.previous_chunk_id) if chunk.previous_chunk_id else None,
        "next_chunk_id": str(chunk.next_chunk_id) if chunk.next_chunk_id else None,
        "content_hash": chunk.content_hash,
        "raw_content_hash": chunk.raw_content_hash,
        "normalized_content_hash": chunk.normalized_content_hash,
        "source_version": chunk.source_version,
        "parser_version": chunk.parser_version,
        "quality_flags": chunk.quality_flags,
        "index_version": chunk.index_version,
        "is_active": chunk.is_active,
        "source_image_count": chunk.source_image_count,
        "media_references": [reference.model_dump(mode="json") for reference in chunk.media_references],
        "embedding_profile_id": EMBEDDING_PROFILE.profile_id,
    }


async def ingest_chunks(chunks: list[KBChunk]) -> None:
    if not chunks:
        return
    semaphore = asyncio.Semaphore(5)

    async def embed(chunk: KBChunk) -> list[float]:
        async with semaphore:
            return await llm_gateway.embed_text(chunk.content, llm_gateway.EmbeddingTaskType.DOCUMENT)

    embeddings = await asyncio.gather(*(embed(chunk) for chunk in chunks))
    payloads = {str(chunk.id): _payload(chunk) for chunk in chunks}
    points = [qmodels.PointStruct(id=str(chunk.id), vector=vector, payload=payloads[str(chunk.id)])
              for chunk, vector in zip(chunks, embeddings, strict=True)]
    await qdrant.upsert_chunks(VECTOR_COLLECTION_NAME, points)
    await opensearch.bulk_index_chunks(SEARCH_INDEX_NAME, payloads)
