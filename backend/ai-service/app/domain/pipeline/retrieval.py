
from __future__ import annotations

from app.infrastructure.llm import gateway as llm_gateway
from app.infrastructure.search import opensearch as osc
from app.infrastructure.vector_store import qdrant as qc
from app.application.knowledge.indexer import SEARCH_INDEX_NAME, VECTOR_COLLECTION_NAME
from app.infrastructure.llm.routing import EMBEDDING_PROFILE
from app.schemas.pipeline import RetrievalInput, RetrievalOutput, RetrievedChunk

RRF_K = 60
CANDIDATE_LIMIT = 20
RERANK_CANDIDATES = 12
RESULT_LIMIT = 5
AUTHORITY_BONUS = {
    "OFFICIAL_POLICY": 0.04,
    "PRODUCT_DOC": 0.02,
    "FAQ": 0.01,
    "AGENT_TRANSCRIPT": 0.0,
    "EXTERNAL_CONTRIBUTED": 0.0,
}


def _rrf_fuse(*ranked_lists: list[dict]) -> list[dict]:
    scores: dict[str, float] = {}
    payloads: dict[str, dict] = {}
    for ranked in ranked_lists:
        for rank, item in enumerate(ranked, start=1):
            item_id = item["id"]
            scores[item_id] = scores.get(item_id, 0.0) + 1 / (RRF_K + rank)
            payloads.setdefault(item_id, item)
    return [payloads[item_id] for item_id in sorted(scores, key=lambda i: scores[i], reverse=True)]


def _authority_bonus(authority_level: str | None) -> float:
    """Prefer governed knowledge when relevance is otherwise close."""
    return AUTHORITY_BONUS.get(authority_level or "", 0.0)


def _rank_candidates(candidates: list[dict], raw_scores: list[float]) -> list[tuple[dict, float, float]]:
    """Sort reranked candidates using a small, auditable authority preference."""
    ranked = [
        (candidate, raw_score, raw_score + _authority_bonus(candidate.get("authority_level")))
        for candidate, raw_score in zip(candidates, raw_scores, strict=True)
    ]
    return sorted(ranked, key=lambda item: item[2], reverse=True)


async def run(data: RetrievalInput) -> RetrievalOutput:
    query_vector = await llm_gateway.embed_text(data.query, llm_gateway.EmbeddingTaskType.QUERY)
    owner_id = str(data.owner_id) if data.owner_id else None

    vector_results = await qc.search(
        VECTOR_COLLECTION_NAME,
        query_vector,
        tenant_id=str(data.tenant_id),
        visibility_allowed=data.visibility_allowed,
        now_ts=data.now_ts,
        owner_id=owner_id,
        limit=CANDIDATE_LIMIT,
        channel=data.channel,
        embedding_profile_id=EMBEDDING_PROFILE.profile_id,
    )
    bm25_results = await osc.search(
        SEARCH_INDEX_NAME,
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

    reranked = _rank_candidates(candidates, scores)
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
            section_path=item.get("section_path", []),
            section_title=item.get("section_title"),
            previous_chunk_id=item.get("previous_chunk_id"),
            next_chunk_id=item.get("next_chunk_id"),
        )
        for item, _raw_score, score in top
    ]

    return RetrievalOutput(chunks=chunks, reformulate_count=0)
