"""OpenSearch client — api-contract-v0.1.md §4.4, BM25 leg of hybrid
retrieval. Same pre-filter rule as Qdrant applies here (§6.1).

Vietnamese tokenization (Milestone.md mục 1d): pre-tokenize with
`underthesea.word_tokenize(text, format="text")` — it joins Vietnamese
compound words with "_" ("Quảng Trị" -> "Quảng_Trị"), so a plain
`whitespace` analyzer over the pre-segmented text treats each compound word
as one BM25 term instead of wrongly splitting it. Both indexed content and
incoming queries must go through the same tokenization, or terms won't
match.

Signature note: same extension as app/clients/qdrant.py — `search()`
originally only took `tenant_id`, missing `visibility_allowed`/`now_ts`
needed for the mandatory pre-filter (§6.1).
"""

from __future__ import annotations

from typing import Any

from opensearchpy import AsyncOpenSearch, helpers
from underthesea import word_tokenize

from app.config import settings

client = AsyncOpenSearch(hosts=[settings.opensearch_url])


async def close() -> None:
    """Called from app.main's lifespan on shutdown (Giai đoạn B.2,
    phase4-orchestrator-plan-v0.1.md) — same reasoning as qdrant.py::close."""
    await client.close()

_INDEX_BODY = {
    "settings": {"analysis": {"analyzer": {"vi_pretokenized": {"type": "whitespace"}}}},
    "mappings": {
        "properties": {
            # Raw text, kept verbatim for citation/display (Citation.quoted_span
            # must read like Vietnamese, not "miễn_phí" with underscores) — not
            # the field BM25 matches against.
            "content": {"type": "text", "index": False},
            # What search() actually matches on. Both this and the query go
            # through the same tokenize() so terms line up.
            "content_tokenized": {"type": "text", "analyzer": "vi_pretokenized"},
            # Giai đoạn A2 -- for citation display only, same reasoning as
            # `content` above; not matched against.
            "title": {"type": "text", "index": False},
            # Giai đoạn D8 -- URL trang gốc, chỉ để hiển thị citation; keyword
            # (không phân tích) vì nó là định danh, không phải văn bản tìm kiếm.
            "external_ref": {"type": "keyword", "index": False},
            "tenant_id": {"type": "keyword"},
            "visibility": {"type": "keyword"},
            "owner_id": {"type": "keyword"},
            "document_id": {"type": "keyword"},
            "chunk_index": {"type": "integer"},
            # B1.4 -- trước B1 field này phụ thuộc dynamic mapping (không
            # khai tường minh), rủi ro suy sai kiểu nếu chunk đầu tiên nạp
            # vào index có giá trị bất thường. Khai cứng cùng effective_to.
            "effective_from": {"type": "date"},
            "effective_to": {"type": "date"},
            "authority_level": {"type": "keyword"},
            # B0.5 -- thiếu 2 field này trước B0 là lý do copilot_enabled
            # không có tác dụng gì (chunk payload chưa từng mang cờ kênh).
            "fin_enabled": {"type": "boolean"},
            "copilot_enabled": {"type": "boolean"},
        }
    },
}


def tokenize(text: str) -> str:
    return word_tokenize(text, format="text")


async def ensure_index(index: str) -> None:
    """Create the index with the Vietnamese-analyzer mapping if missing
    (idempotent) — used by the seed script, task 2.4."""
    if not await client.indices.exists(index=index):
        await client.indices.create(index=index, body=_INDEX_BODY)


async def index_chunk(index: str, chunk_id: str, payload: dict[str, Any]) -> None:
    """`payload["content"]` must be raw (untokenized) text — this derives
    `content_tokenized` for matching and stores both."""
    body = {**payload, "content_tokenized": tokenize(payload["content"])}
    await client.index(index=index, id=chunk_id, body=body, refresh=True)


async def bulk_index_chunks(index: str, payloads: dict[str, dict[str, Any]]) -> None:
    """Same per-chunk shape as index_chunk() (derives content_tokenized per
    chunk), but as 1 bulk request instead of N sequential ones. Giai đoạn A3
    (knowledge-w1-master-execution-plan-v1.0.md) -- ingest_chunks()
    (app/ingestion/seed.py) calls this once per document/content instead of
    index_chunk() in a loop; a 50-page crawl x ~10 chunks/page used to be 500
    sequential index requests."""
    actions = (
        {
            "_op_type": "index",
            "_index": index,
            "_id": chunk_id,
            "_source": {**payload, "content_tokenized": tokenize(payload["content"])},
        }
        for chunk_id, payload in payloads.items()
    )
    await helpers.async_bulk(client, actions, refresh=True)


async def delete_by_document(index: str, document_id: str) -> None:
    """Epic 2 (knowledge-epic2-ai-sync-plan-v0.1.md §3.4) -- xoá mọi chunk
    của 1 document. Idempotent: không lỗi nếu document chưa từng được index."""
    await client.delete_by_query(
        index=index, body={"query": {"term": {"document_id": document_id}}}, refresh=True
    )


def _visibility_filter(
    tenant_id: str,
    visibility_allowed: list[str],
    now_ts: str,
    owner_id: str | None,
    channel: str | None,
) -> list[dict]:
    filters: list[dict] = [
        {"term": {"tenant_id": tenant_id}},
        {"terms": {"visibility": visibility_allowed}},
        {
            "bool": {
                "should": [
                    {"bool": {"must_not": {"exists": {"field": "effective_to"}}}},
                    {"range": {"effective_to": {"gte": now_ts}}},
                ],
                "minimum_should_match": 1,
            }
        },
        # B1.4 (knowledge-b1-backend-prep-plan-v0.1.md §5) -- effective_from
        # luôn có mặt trong payload (không nullable), nên đây là range đơn
        # giản, đối xứng effective_to ở trên nhưng không cần nhánh "OR chưa
        # có field".
        {"range": {"effective_from": {"lte": now_ts}}},
    ]
    if owner_id is not None:
        filters.append({"term": {"owner_id": owner_id}})
    # B0.5 -- channel=None (gap_detection.py's oracle test, cố ý bỏ qua ACL
    # VÀ cờ kênh -- một content quên bật Fin không phải "lỗ hổng tri thức")
    # giữ nguyên hành vi trước B0: không lọc theo kênh.
    if channel is not None:
        filters.append({"term": {f"{channel}_enabled": True}})
    return filters


async def search(
    index: str,
    query: str,
    tenant_id: str,
    visibility_allowed: list[str],
    now_ts: str,
    owner_id: str | None = None,
    limit: int = 10,
    channel: str | None = None,
) -> list[dict]:
    body = {
        "query": {
            "bool": {
                "must": {"match": {"content_tokenized": tokenize(query)}},
                "filter": _visibility_filter(tenant_id, visibility_allowed, now_ts, owner_id, channel),
            }
        },
        "size": limit,
    }
    response = await client.search(index=index, body=body)
    return [
        {
            "id": hit["_id"],
            "score": hit["_score"],
            **{k: v for k, v in hit["_source"].items() if k != "content_tokenized"},
        }
        for hit in response["hits"]["hits"]
    ]
