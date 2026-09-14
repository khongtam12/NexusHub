
from __future__ import annotations

import asyncio
import uuid
from pathlib import Path

import yaml
from qdrant_client import models as qmodels

from app.clients import llm_gateway
from app.clients import opensearch as osc
from app.clients import qdrant as qc
from app.ingestion.chunker import build_chunks
from app.pipeline._shared import parse_ts
from app.schemas.entities import AuthorityLevel, KBChunk, Visibility
from seed_data.demo_tenant import DEMO_TENANT_ID

_KB_DIR = Path(__file__).resolve().parents[2] / "seed_data" / "kb"
COLLECTION_NAME = "kb_chunks"
_NAMESPACE = uuid.uuid5(uuid.NAMESPACE_URL, "nexushub-ai-service:flowdesk-demo")
_EMBED_CONCURRENCY = 5


def _document_id(filename: str) -> uuid.UUID:
    return uuid.uuid5(_NAMESPACE, f"document:{filename}")


def content_document_id(content_id: str) -> uuid.UUID:
    return uuid.uuid5(_NAMESPACE, f"knowledge-content:{content_id}")


def chunk_id(document_id: uuid.UUID, chunk_index: int) -> uuid.UUID:
    return uuid.uuid5(_NAMESPACE, f"chunk:{document_id}:{chunk_index}")


def _load_document(path: Path) -> tuple[dict, str]:
    text = path.read_text(encoding="utf-8")
    _, frontmatter, body = text.split("---\n", 2)
    return yaml.safe_load(frontmatter), body.strip()


def _chunk_payload(chunk: KBChunk) -> dict:
    return {
        "document_id": str(chunk.document_id),
        "tenant_id": str(chunk.tenant_id),
        "chunk_index": chunk.chunk_index,
        "content": chunk.content,
        "title": chunk.title,
        "external_ref": chunk.external_ref,
        "visibility": chunk.visibility.value,
        "owner_id": str(chunk.owner_id) if chunk.owner_id else None,
        "effective_from": chunk.effective_from.isoformat(),
        "effective_to": chunk.effective_to.isoformat() if chunk.effective_to else None,
        "authority_level": chunk.authority_level.value,
        "fin_enabled": chunk.fin_enabled,
        "copilot_enabled": chunk.copilot_enabled,
    }


async def ingest_chunks(chunks: list[KBChunk]) -> None:
    if not chunks:
        return

    semaphore = asyncio.Semaphore(_EMBED_CONCURRENCY)

    async def _embed(chunk: KBChunk) -> list[float]:
        async with semaphore:
            return await llm_gateway.embed_text(chunk.content, llm_gateway.EmbeddingTaskType.DOCUMENT)

    embeddings = await asyncio.gather(*(_embed(chunk) for chunk in chunks))

    points = []
    os_payloads: dict[str, dict] = {}
    for chunk, embedding in zip(chunks, embeddings, strict=True):
        payload = _chunk_payload(chunk)
        points.append(qmodels.PointStruct(id=str(chunk.id), vector=embedding, payload=payload))
        os_payloads[str(chunk.id)] = payload

    await qc.upsert_chunks(COLLECTION_NAME, points)
    await osc.bulk_index_chunks(COLLECTION_NAME, os_payloads)


async def seed_document(path: Path) -> list[KBChunk]:
    meta, body = _load_document(path)
    document_id = _document_id(path.name)

    await qc.delete_by_document(COLLECTION_NAME, str(document_id))
    await osc.delete_by_document(COLLECTION_NAME, str(document_id))

    chunks = build_chunks(
        document_id=document_id,
        tenant_id=DEMO_TENANT_ID,
        text=body,
        visibility=Visibility[meta["visibility"]],
        owner_id=meta["owner_id"],
        effective_from=parse_ts(meta["effective_from"]),
        effective_to=parse_ts(meta["effective_to"]) if meta["effective_to"] else None,
        authority_level=AuthorityLevel[meta["authority_level"]],
        fin_enabled=True,
        copilot_enabled=True,
        title=meta["title"],
    )
    for chunk in chunks:
        chunk.id = chunk_id(document_id, chunk.chunk_index)

    await ingest_chunks(chunks)
    return chunks


async def seed_kb() -> int:
    await qc.ensure_collection(COLLECTION_NAME)
    await osc.ensure_index(COLLECTION_NAME)

    total = 0
    for path in sorted(_KB_DIR.glob("*.md")):
        chunks = await seed_document(path)
        total += len(chunks)
    return total
