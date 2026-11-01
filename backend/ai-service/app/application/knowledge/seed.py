
from __future__ import annotations

from pathlib import Path

import yaml

from app.infrastructure.search import opensearch as osc
from app.infrastructure.vector_store import qdrant as qc
from app.domain.knowledge.chunker import build_chunks
from app.domain.pipeline._shared import parse_ts
from app.domain.knowledge.models import AuthorityLevel, KBChunk, Visibility
from seed_data.demo_tenant import DEMO_TENANT_ID
from app.application.knowledge.indexer import (
    SEARCH_INDEX_NAME,
    VECTOR_COLLECTION_NAME,
    chunk_id,
    content_document_id,
    document_id,
    ingest_chunks,
)

_KB_DIR = Path(__file__).resolve().parents[2] / "seed_data" / "kb"
_document_id = document_id


def _load_document(path: Path) -> tuple[dict, str]:
    text = path.read_text(encoding="utf-8")
    _, frontmatter, body = text.split("---\n", 2)
    return yaml.safe_load(frontmatter), body.strip()


async def seed_document(path: Path) -> list[KBChunk]:
    meta, body = _load_document(path)
    document_id = _document_id(path.name)

    await qc.delete_by_document(VECTOR_COLLECTION_NAME, str(document_id))
    await osc.delete_by_document(SEARCH_INDEX_NAME, str(document_id))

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
    await qc.ensure_collection(VECTOR_COLLECTION_NAME)
    await osc.ensure_index(SEARCH_INDEX_NAME)

    total = 0
    for path in sorted(_KB_DIR.glob("*.md")):
        chunks = await seed_document(path)
        total += len(chunks)
    return total
