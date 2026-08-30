"""build-plan-v0.1.md task 2.4 — Seed script.

Loads the 3 demo KB documents (seed_data/kb/*.md), chunks them (task 2.3),
embeds each chunk (Gemini `gemini-embedding-001`, task 2.1) and upserts into
both Qdrant (task 2.5) and OpenSearch (task 2.6) — the two legs of hybrid
retrieval need the same chunk set under the same ids.

Deterministic ids (uuid5 from filename/chunk_index, not uuid4): re-running
this script re-seeds the same tenant/documents/chunks in place instead of
duplicating them on every run.
"""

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
# Single source of truth (code-organization-refactor-v0.1.md A.2, 2026-08-18)
# — app/pipeline/retrieval.py imports this rather than redefining it. Used
# to be duplicated in both files, connected only by a "must match" comment;
# a drift between them would have silently pointed retrieval at the wrong
# collection with no error.
COLLECTION_NAME = "kb_chunks"
_NAMESPACE = uuid.uuid5(uuid.NAMESPACE_URL, "nexushub-ai-service:flowdesk-demo")
# Giai đoạn A3 (knowledge-w1-master-execution-plan-v1.0.md) -- bounds how many
# embed_text() calls run at once in ingest_chunks() below. Unbounded gather()
# would fire one HTTP request per chunk simultaneously; a 50-page crawl x ~10
# chunks/page is 500 chunks at once, which just trades "slow" for "provider
# rate-limits/connection-pool exhaustion". 5 is a starting point, not measured.
_EMBED_CONCURRENCY = 5


def _document_id(filename: str) -> uuid.UUID:
    return uuid.uuid5(_NAMESPACE, f"document:{filename}")


def content_document_id(content_id: str) -> uuid.UUID:
    """Epic 2 (knowledge-epic2-ai-sync-plan-v0.1.md §1) -- id tất định từ
    knowledge_content_id, song song _document_id(filename) ở trên. Dùng
    chung namespace để cùng 1 kiểu id tất định trong toàn bộ ai-service."""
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
        # Giai đoạn A2 -- xem ghi chú ở KBChunk.title (app/schemas/entities.py)
        # và ở `touchesIndex` (KnowledgeContentService.java).
        "title": chunk.title,
        # Giai đoạn D8 -- URL trang gốc, để citation trỏ về đúng trang. Không
        # cần thêm vào `touchesIndex` bên Java: external_ref chỉ đổi khi body
        # cũng đổi (cả hai được ghi cùng lúc trong SourceContentUpserter), mà
        # body đã nằm trong touchesIndex sẵn.
        "external_ref": chunk.external_ref,
        "visibility": chunk.visibility.value,
        "owner_id": str(chunk.owner_id) if chunk.owner_id else None,
        "effective_from": chunk.effective_from.isoformat(),
        "effective_to": chunk.effective_to.isoformat() if chunk.effective_to else None,
        "authority_level": chunk.authority_level.value,
        # B0.5 -- đây là điểm mà mọi thay đổi field ở KnowledgeContentService
        # ::updateContent()'s `touchesIndex` (knowledge-service, Java) phải
        # đối chiếu lại: field nào chunk payload KHÔNG mang thì sửa field đó
        # ở knowledge-service không cần đồng bộ lại chỉ mục.
        "fin_enabled": chunk.fin_enabled,
        "copilot_enabled": chunk.copilot_enabled,
    }


async def ingest_chunks(chunks: list[KBChunk]) -> None:
    """Embed + upsert vào Qdrant + OpenSearch — phần dùng chung giữa
    `seed_document` (nạp từ file .md) và Epic 2 (nạp từ knowledge-service,
    app/ingestion/knowledge_sync.py). Tách ra 2026-08-20 lúc nối Epic 2 để
    không copy lại vòng lặp embed+upsert lần thứ 2.

    Giai đoạn A3 -- trước đây gọi embed_text() tuần tự từng chunk (1 content
    ~10 chunk thì không ai để ý, nhưng 1 lần crawl 50 trang x ~10 chunk là
    500 lời gọi HTTP nối đuôi). Giờ embed song song có giới hạn
    (_EMBED_CONCURRENCY) + upsert OpenSearch gộp 1 lần bulk thay vì N lần
    index_chunk() tuần tự. Qdrant đã upsert theo lô từ trước (qc.upsert_chunks
    nhận cả list `points`), không cần đổi."""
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

    # Giai đoạn A remediation (knowledge-w1-master-execution-plan-v1.0.md §A,
    # "Phát hiện phụ") -- xoá trước, luôn luôn, cùng lý do
    # knowledge_sync.py::handle_content_changed() đã làm từ đầu (xem docstring
    # module đó): nếu chunk_id() theo (document_id, chunk_index) và lần chạy
    # mới cho ÍT chunk hơn lần trước (đổi chunker, hoặc sửa ngắn 1 file demo),
    # upsert thuần để lại chunk thừa từ lần trước -- mồ côi, vẫn retrievable
    # được. Phát hiện thật khi re-seed sau khi đổi chunker ở Giai đoạn A: 3
    # bài demo tồn dư 5 chunk/bài từ chunker cũ dù chunker mới chỉ còn sinh 2.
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
        # 3 tài liệu demo (seed_data/kb/*.md) không đi qua knowledge-service
        # nên không có khái niệm fin/copilot_enabled thật -- luôn bật cả 2 để
        # pipeline khách hàng (fin) lẫn Copilot demo đều dùng được, đúng vai
        # trò "vài đoạn KB giả để chứng minh pipeline chạy" của chúng.
        fin_enabled=True,
        copilot_enabled=True,
        title=meta["title"],
    )
    for chunk in chunks:
        chunk.id = chunk_id(document_id, chunk.chunk_index)

    await ingest_chunks(chunks)
    return chunks


async def seed_kb() -> int:
    """Seeds all demo KB documents. Returns the total chunk count."""
    await qc.ensure_collection(COLLECTION_NAME)
    await osc.ensure_index(COLLECTION_NAME)

    total = 0
    for path in sorted(_KB_DIR.glob("*.md")):
        chunks = await seed_document(path)
        total += len(chunks)
    return total
