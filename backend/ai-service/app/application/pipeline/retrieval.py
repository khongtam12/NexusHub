
from __future__ import annotations

import asyncio
import logging
import re
from datetime import datetime, timezone

from app.application.ports.pipeline import EmbeddingTask, get_pipeline_dependencies
from app.application.knowledge.indexer import SEARCH_INDEX_NAME, VECTOR_COLLECTION_NAME
from app.config.settings import settings
from app.domain.pipeline.contracts import RetrievalInput, RetrievalOutput, RetrievedChunk
from app.domain.knowledge.models import MediaReference
from app.domain.knowledge.access import KnowledgeScope
from app.domain.channels import KnowledgeAudience
from app.domain.pipeline.query_rewrite import build_retrieval_queries
from app.infrastructure.http.plan_entitlements import is_knowledge_over_quota

RRF_K = 60
CANDIDATE_LIMIT = 20
RERANK_CANDIDATES = 12
RESULT_LIMIT = 5
MMR_LAMBDA = 0.70
CONTEXT_EXPANSION_LIMIT = 2
CONTEXT_SCORE_DISCOUNT = 0.001
logger = logging.getLogger(__name__)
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
    return AUTHORITY_BONUS.get(authority_level or "", 0.0)


def _rank_candidates(candidates: list[dict], raw_scores: list[float]) -> list[tuple[dict, float, float]]:
    ranked = [
        (candidate, raw_score, raw_score + _authority_bonus(candidate.get("authority_level")))
        for candidate, raw_score in zip(candidates, raw_scores, strict=True)
    ]
    return sorted(ranked, key=lambda item: item[2], reverse=True)


def _content_terms(content: str) -> set[str]:
    return set(re.findall(r"\w+", content.lower(), flags=re.UNICODE))


def _lexical_similarity(left: str, right: str) -> float:
    left_terms = _content_terms(left)
    right_terms = _content_terms(right)
    union = left_terms | right_terms
    return len(left_terms & right_terms) / len(union) if union else 0.0


def _select_diverse_candidates(
    ranked: list[tuple[dict, float, float]], limit: int
) -> list[tuple[dict, float, float]]:
    remaining = list(ranked)
    selected: list[tuple[dict, float, float]] = []

    while remaining and len(selected) < limit:
        if not selected:
            selected.append(remaining.pop(0))
            continue

        def mmr_score(candidate: tuple[dict, float, float]) -> float:
            max_similarity = max(
                _lexical_similarity(candidate[0]["content"], chosen[0]["content"])
                for chosen in selected
            )
            return MMR_LAMBDA * candidate[2] - (1 - MMR_LAMBDA) * max_similarity

        best = max(remaining, key=mmr_score)
        selected.append(best)
        remaining.remove(best)

    # Preserve descending relevance order for downstream consumers while the
    # selected set itself remains diversity-aware.
    return sorted(selected, key=lambda item: item[2], reverse=True)


def _eligible_section_context(
    primary: list[tuple[dict, float, float]], fetched: list[dict], limit: int
) -> list[tuple[dict, float, str]]:
    by_id = {item["id"]: item for item in fetched}
    primary_ids = {item[0]["id"] for item in primary}
    seen_ids = set(primary_ids)
    context: list[tuple[dict, float, str]] = []

    for item, _raw_score, score in primary:
        for field in ("previous_chunk_id", "next_chunk_id"):
            neighbour_id = item.get(field)
            neighbour = by_id.get(neighbour_id)
            if (
                neighbour is None
                or neighbour_id in seen_ids
                or neighbour.get("tenant_id") != item.get("tenant_id")
                or neighbour.get("document_id") != item.get("document_id")
                or neighbour.get("section_path", []) != item.get("section_path", [])
            ):
                continue
            context.append((neighbour, score - CONTEXT_SCORE_DISCOUNT, item["id"]))
            seen_ids.add(neighbour_id)
            if len(context) >= limit:
                return context
    return context


def _context_allowed(item: dict, data: RetrievalInput, profile: str | None, versions: dict[str, str] | None) -> bool:
    if item.get("tenant_id") != str(data.tenant_id):
        return False
    if item.get("visibility") not in {v.value for v in data.visibility_allowed}:
        return False
    if data.owner_id is not None and item.get("owner_id") != str(data.owner_id):
        return False
    if data.audience is not None and item.get(f"{data.audience.value}_enabled") is not True:
        return False
    if profile is not None and item.get("embedding_profile_id") != profile:
        return False
    if versions is not None:
        if versions.get(str(item.get("document_id"))) != item.get("index_version") or str(item.get("document_id")) not in versions:
            return False
    elif item.get("is_active") is False:
        return False
    try:
        now = data.now_ts
        if now.tzinfo is None:
            now = now.replace(tzinfo=timezone.utc)
        for field, future in (("effective_from", True), ("effective_to", False)):
            value = item.get(field)
            if value:
                date = datetime.fromisoformat(str(value).replace("Z", "+00:00"))
                if date.tzinfo is None:
                    date = date.replace(tzinfo=timezone.utc)
                if (future and date > now) or (not future and date < now):
                    return False
    except (TypeError, ValueError):
        return False
    return True


async def _expand_section_context(primary: list[tuple[dict, float, float]], data: RetrievalInput, profile: str | None, versions: dict[str, str] | None) -> list[tuple[dict, float, str]]:
    neighbour_ids = [
        neighbour_id
        for item, _raw_score, _score in primary
        for neighbour_id in (item.get("previous_chunk_id"), item.get("next_chunk_id"))
        if neighbour_id
    ]
    if not neighbour_ids:
        return []
    try:
        fetched = await get_pipeline_dependencies().vector_search.get_by_ids(
            VECTOR_COLLECTION_NAME, list(dict.fromkeys(neighbour_ids))
        )
    except Exception:
        logger.warning("context expansion skipped because neighbour lookup failed", exc_info=True)
        return []
    return _eligible_section_context(primary, [item for item in fetched if _context_allowed(item, data, profile, versions)], CONTEXT_EXPANSION_LIMIT)


async def run(data: RetrievalInput) -> RetrievalOutput:
    # Even a misconfigured caller cannot turn fin_enabled into permission
    # to send internal material to a customer. Apply before both search paths.
    if data.audience == KnowledgeAudience.FIN:
        data = data.model_copy(update={"visibility_allowed": [
            v for v in data.visibility_allowed if v in KnowledgeScope.CUSTOMER_FIN.visibility
        ]})
    if not data.visibility_allowed:
        return RetrievalOutput(chunks=[], reformulate_count=0, knowledge_generation_id=data.knowledge_generation_id)
    if await is_knowledge_over_quota(str(data.tenant_id)):
        logger.info("Skipping knowledge retrieval for tenant_id=%s because knowledge storage is OVER_QUOTA", data.tenant_id)
        return RetrievalOutput(chunks=[], reformulate_count=0, knowledge_generation_id=data.knowledge_generation_id)
    dependencies = get_pipeline_dependencies()
    retrieval_queries = build_retrieval_queries(data.query, data.max_reformulate)

    async def _load_generation():
        store = dependencies.knowledge_generations
        if data.knowledge_generation_id is not None:
            generation = None if store is None else await store.get_generation(
                str(data.tenant_id), dependencies.embedding_profile_id, str(data.knowledge_generation_id)
            )
            if generation is None:
                raise ValueError("Pinned knowledge generation is not available")
            return generation
        if store is None:
            return None
        return await store.get_active(str(data.tenant_id), dependencies.embedding_profile_id)

    owner_id = str(data.owner_id) if data.owner_id else None
    visibility_values = [value.value for value in data.visibility_allowed]
    now_iso = data.now_ts.isoformat()

    async def _vector_path(embedding: asyncio.Task) -> list[dict]:
        generation = await generation_task
        query_vector = await embedding
        return await dependencies.vector_search.search(
            VECTOR_COLLECTION_NAME, query_vector, tenant_id=str(data.tenant_id),
            visibility_allowed=visibility_values,
            now_ts=now_iso, owner_id=owner_id,
            limit=CANDIDATE_LIMIT, audience=data.audience,
            embedding_profile_id=dependencies.embedding_profile_id,
            document_versions=generation.document_versions if generation is not None else None,
        )

    async def _lexical_path(query: str) -> list[dict]:
        generation = await generation_task
        return await dependencies.lexical_search.search(
            SEARCH_INDEX_NAME, query, tenant_id=str(data.tenant_id),
            visibility_allowed=visibility_values,
            now_ts=now_iso, owner_id=owner_id,
            limit=CANDIDATE_LIMIT, audience=data.audience,
            document_versions=generation.document_versions if generation is not None else None,
        )

    mode = (settings.retrieval_mode or "hybrid_rerank").strip().lower()
    if mode not in {"hybrid_rerank", "bm25_only", "vector_only"}:
        logger.warning("Unknown RETRIEVAL_MODE=%r; falling back to hybrid_rerank", mode)
        mode = "hybrid_rerank"

    # Resolve one shared snapshot while embeddings are already in flight.
    # BM25 only waits for the snapshot, not for the embedding provider.
    generation_task = asyncio.create_task(_load_generation())
    embeddings: list[asyncio.Task[list[float]]] = []
    searches: list[asyncio.Task[list[dict]]] = []
    if mode in {"hybrid_rerank", "vector_only"}:
        embeddings = [
            asyncio.create_task(dependencies.llm.embed_text(query, EmbeddingTask.QUERY))
            for query in retrieval_queries
        ]
    if mode == "hybrid_rerank":
        searches = [
            asyncio.create_task(path)
            for query, embedding in zip(retrieval_queries, embeddings, strict=True)
            for path in (_vector_path(embedding), _lexical_path(query))
        ]
    elif mode == "vector_only":
        searches = [asyncio.create_task(_vector_path(embedding)) for embedding in embeddings]
    else:  # bm25_only
        searches = [asyncio.create_task(_lexical_path(query)) for query in retrieval_queries]

    tasks = [generation_task, *embeddings, *searches]
    try:
        # Include embeddings so a provider error surfaces even while Mongo is pending.
        await asyncio.gather(*tasks)
    finally:
        pending = [task for task in tasks if not task.done()]
        if pending:
            for task in pending:
                task.cancel()
            await asyncio.gather(*pending, return_exceptions=True)
    generation = generation_task.result()
    document_versions = generation.document_versions if generation is not None else None

    if mode == "hybrid_rerank":
        candidates = _rrf_fuse(*(search.result() for search in searches))[:RERANK_CANDIDATES]
    else:
        # Single-engine ablation modes: preserve native score order without cross-engine RRF
        seen_ids: set[str] = set()
        candidates = []
        for search in searches:
            for item in search.result():
                item_id = item["id"]
                if item_id not in seen_ids:
                    seen_ids.add(item_id)
                    candidates.append(item)
        candidates.sort(key=lambda c: float(c.get("score") or 0.0), reverse=True)
        candidates = candidates[:RERANK_CANDIDATES]

    if not candidates:
        # Both the original and any permitted rewrite have already been
        # searched. Do not call a reranker with an empty document list or
        # repeat identical retrieval requests as a synthetic retry.
        return RetrievalOutput(
            chunks=[],
            reformulate_count=len(retrieval_queries) - 1,
            knowledge_generation_id=generation.id if generation else None,
        )

    if mode == "hybrid_rerank":
        scores = await dependencies.llm.score_pairs(data.query, [c["content"] for c in candidates])
    elif mode == "vector_only":
        scores = [max(0.0, min(1.0, float(c.get("score") or 0.0))) for c in candidates]
    else:  # bm25_only — smooth monotonic normalization to [0, 1)
        scores = [
            (raw / (raw + 4.0)) if (raw := max(0.0, float(c.get("score") or 0.0))) > 0.0 else 0.0
            for c in candidates
        ]

    reranked = _rank_candidates(candidates, scores)
    top = _select_diverse_candidates(reranked, RESULT_LIMIT)
    context = await _expand_section_context(top, data, dependencies.embedding_profile_id, document_versions)

    result_items = [
        (item, score, False, None)
        for item, _raw_score, score in top
    ] + [
        (item, score, True, context_of_chunk_id)
        for item, score, context_of_chunk_id in context
    ]
    result_items.sort(key=lambda item: item[1], reverse=True)

    chunks = [
        RetrievedChunk(
            chunk_id=item["id"],
            document_id=item["document_id"],
            source_content_id=item.get("source_content_id"),
            source_version=item.get("source_version"),
            title=item.get("title"),
            content=item["content"],
            rerank_score=score,
            authority_level=item["authority_level"],
            effective_from=item["effective_from"],
            effective_to=item.get("effective_to"),
            section_path=item.get("section_path", []),
            section_title=item.get("section_title"),
            previous_chunk_id=item.get("previous_chunk_id"),
            next_chunk_id=item.get("next_chunk_id"),
            is_contextual=is_contextual,
            context_of_chunk_id=context_of_chunk_id,
            media_references=[MediaReference(**reference) for reference in item.get("media_references", [])],
            index_version=item.get("index_version"),
        )
        for item, score, is_contextual, context_of_chunk_id in result_items
    ]

    return RetrievalOutput(
        chunks=chunks,
        reformulate_count=len(retrieval_queries) - 1,
        knowledge_generation_id=generation.id if generation else None,
    )
