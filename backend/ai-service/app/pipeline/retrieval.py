"""api-contract-v0.1.md §4.4 — Retrieval / RAG (track = info).

ACL/effective_to filtering is pre-filter at the index layer (Qdrant/OpenSearch
payload filter) — never fetch-then-filter in Python (§6.1).

Hybrid fusion: Reciprocal Rank Fusion, k=60 (Milestone.md mục 1d) — combines
the two independently-pre-filtered ranked lists by chunk id (both legs
return the same chunk id string, set by app/ingestion/seed.py). Reranking
via `llm_gateway.score_pairs()` (whichever provider `ROLE_CONFIG[RERANKER]`
names — currently Cohere `rerank-v4.0-pro`, Milestone.md mục 1d) narrows
the fused candidates down to the top-N actually returned as
`RetrievalOutput.chunks`. This module never hardcodes the reranker provider.
"""

from __future__ import annotations

from app.clients import llm_gateway
from app.clients import opensearch as osc
from app.clients import qdrant as qc
from app.ingestion.seed import COLLECTION_NAME
from app.schemas.pipeline_io import RetrievalInput, RetrievalOutput, RetrievedChunk

RRF_K = 60
CANDIDATE_LIMIT = 20  # each leg (Qdrant, OpenSearch) contributes up to this many before fusion
RERANK_CANDIDATES = 10  # fused candidates handed to the reranker
RESULT_LIMIT = 5  # final chunks returned after rerank


def _rrf_fuse(*ranked_lists: list[dict]) -> list[dict]:
    scores: dict[str, float] = {}
    payloads: dict[str, dict] = {}
    for ranked in ranked_lists:
        for rank, item in enumerate(ranked, start=1):
            item_id = item["id"]
            scores[item_id] = scores.get(item_id, 0.0) + 1 / (RRF_K + rank)
            payloads.setdefault(item_id, item)
    return [payloads[item_id] for item_id in sorted(scores, key=lambda i: scores[i], reverse=True)]


async def run(data: RetrievalInput) -> RetrievalOutput:
    query_vector = await llm_gateway.embed_text(data.query, llm_gateway.EmbeddingTaskType.QUERY)
    owner_id = str(data.owner_id) if data.owner_id else None

    vector_results = await qc.search(
        COLLECTION_NAME,
        query_vector,
        tenant_id=str(data.tenant_id),
        visibility_allowed=data.visibility_allowed,
        now_ts=data.now_ts,
        owner_id=owner_id,
        limit=CANDIDATE_LIMIT,
        channel=data.channel,
    )
    bm25_results = await osc.search(
        COLLECTION_NAME,
        data.query,
        tenant_id=str(data.tenant_id),
        visibility_allowed=data.visibility_allowed,
        now_ts=data.now_ts,
        owner_id=owner_id,
        limit=CANDIDATE_LIMIT,
        channel=data.channel,
    )

    candidates = _rrf_fuse(vector_results, bm25_results)[:RERANK_CANDIDATES]
    scores = await llm_gateway.score_pairs(data.query, [c["content"] for c in candidates])

    reranked = sorted(zip(candidates, scores), key=lambda pair: pair[1], reverse=True)
    top = reranked[:RESULT_LIMIT]

    chunks = [
        RetrievedChunk(
            chunk_id=item["id"],
            document_id=item["document_id"],
            content=item["content"],
            rerank_score=score,
            authority_level=item["authority_level"],
            effective_from=item["effective_from"],
            effective_to=item.get("effective_to"),
        )
        for item, score in top
    ]

    return RetrievalOutput(chunks=chunks, reformulate_count=0)
