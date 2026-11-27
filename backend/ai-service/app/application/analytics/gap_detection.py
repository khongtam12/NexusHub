
from __future__ import annotations

import asyncio
import json
import logging
from datetime import datetime, timedelta, timezone
from uuid import UUID

import httpx

from app.application.analytics.gap_clustering import GapItem, best_match, cluster, mean_vector, weighted_mean
from app.config.settings import settings
from app.infrastructure.llm import gateway as llm_gateway
from app.infrastructure.persistence import analytics_store, gap_detection_store
from app.domain.analytics import HandoffRecord
from app.infrastructure.http import platform_gateway as external_services
from app.infrastructure.http import knowledge_gateway as knowledge_service
from app.application.pipeline import retrieval
from app.domain.pipeline._shared import parse_ts
from app.domain.pipeline.contracts import RetrievalInput
from app.domain.knowledge.access import KnowledgeScope
from seed_data.confidence_thresholds import CONFIDENCE_THRESHOLDS_DEFAULT_CONSERVATIVE

logger = logging.getLogger(__name__)

_MAX_SAMPLE_QUERIES = 10
_MAX_TOPIC_LENGTH = 200
_EMBED_CONCURRENCY = 8
_TOPIC_SCHEMA = {
    "type": "object",
    "properties": {"topic": {"type": "string"}},
    "required": ["topic"],
    "additionalProperties": False,
}
_TOPIC_PROMPT = (
    "Bạn đặt tên chủ đề cho một nhóm câu hỏi khách hàng mà kho tri thức chưa trả lời được.\n"
    "Viết MỘT cụm danh từ ngắn (tối đa 8 từ) mô tả chung nhóm câu hỏi, dùng cùng ngôn ngữ với câu hỏi.\n"
    "Không trả lời câu hỏi, không thêm dấu ngoặc kép hay dấu chấm cuối.\n\n"
    "Câu hỏi:\n{questions}"
)
# docs/knowledge-completion-plan.md D2/D3.
REPLY_GRACE = timedelta(hours=2)
REPLY_DEADLINE = timedelta(hours=48)


def _now() -> datetime:
    return datetime.now(timezone.utc)


async def _find_agent_reply(handoff: HandoffRecord) -> str | None:

    messages = await external_services.list_recent_messages(handoff.conversation_id, limit=30)
    candidates = []
    for m in messages:
        if m.get("sender_type") != "AGENT" or m.get("direction") != "OUTBOUND":
            continue
        created_at_raw = m.get("created_at")
        if not created_at_raw:
            continue
        created_at = parse_ts(created_at_raw)
        if created_at > handoff.created_at:
            candidates.append((created_at, m.get("content")))
    if not candidates:
        return None
    candidates.sort(key=lambda pair: pair[0])
    return candidates[0][1]


async def _oracle_check(query: str, tenant_id: UUID) -> bool:

    output = await retrieval.run(
        RetrievalInput(
            query=query,
            tenant_id=tenant_id,
            visibility_allowed=KnowledgeScope.CUSTOMER_FIN.visibility,
            owner_id=None,
            now_ts=_now().isoformat(),
            max_reformulate=0,
        )
    )
    if not output.chunks:
        return False
    threshold = CONFIDENCE_THRESHOLDS_DEFAULT_CONSERVATIVE["ANSWERABILITY"]
    return output.chunks[0].rerank_score >= threshold


async def run(tenant_id: UUID) -> dict:
    now = _now()
    # Handoff mới hơn REPLY_GRACE chưa xét: nhân viên có thể chưa kịp trả lời.
    handoffs = await analytics_store.list_unprocessed_handoffs(
        tenant_id, created_before=now - REPLY_GRACE
    )

    gap_items: list[tuple[HandoffRecord, str]] = []
    processed = 0
    waiting = 0
    for handoff in handoffs:
        agent_reply = await _find_agent_reply(handoff)
        if not agent_reply:
            # Chưa có reply: còn trong hạn thì để lần chạy sau xét lại; quá hạn
            # thì bỏ hẳn — không có câu trả lời thật để đối chiếu nên không
            # tính là gap.
            if now - handoff.created_at < REPLY_DEADLINE:
                waiting += 1
                continue
            await analytics_store.mark_handoff_processed(handoff.id)
            processed += 1
            continue
        if await _oracle_check(agent_reply, tenant_id):
            await analytics_store.mark_handoff_processed(handoff.id)
            processed += 1
            continue
        gap_items.append((handoff, handoff.query.strip()))

    summary = await _record_gaps(tenant_id, gap_items)
    # Handoff gap chỉ đánh dấu sau khi ghi gợi ý xong: lỗi giữa chừng thì lần
    # sau xét lại, và bước so trùng sẽ gộp thay vì tạo bản sao.
    for handoff, _query in gap_items:
        await analytics_store.mark_handoff_processed(handoff.id)
        processed += 1

    return {
        "handoffsProcessed": processed,
        "handoffsWaitingForReply": waiting,
        "suggestionsCreated": summary["created"],
        "suggestionsMerged": summary["merged"],
        "clustersSkippedAsDismissed": summary["skipped"],
    }


async def _embed_all(texts: list[str]) -> list[list[float]]:
    semaphore = asyncio.Semaphore(_EMBED_CONCURRENCY)

    async def embed(text: str) -> list[float]:
        async with semaphore:
            return await llm_gateway.embed_text(text, llm_gateway.EmbeddingTaskType.QUERY)

    return list(await asyncio.gather(*(embed(text) for text in texts)))


async def _name_topic(queries: list[str]) -> str:
    fallback = queries[0][:_MAX_TOPIC_LENGTH]
    prompt = _TOPIC_PROMPT.format(questions="\n".join(f"- {q}" for q in queries[:_MAX_SAMPLE_QUERIES]))
    try:
        topic = str(json.loads(await llm_gateway.route_call(prompt, _TOPIC_SCHEMA)).get("topic") or "").strip()
    except Exception:
        logger.warning("Gap topic naming failed; using first question", exc_info=True)
        return fallback
    return topic[:_MAX_TOPIC_LENGTH] or fallback


async def _existing_vectors(tenant_id: UUID, suggestions: list[dict]) -> dict[str, dict]:
    """Vector đã lưu của các gợi ý; gợi ý chưa có (tạo trước GĐ3) thì embed câu
    hỏi mẫu một lần rồi lưu lại."""
    if not suggestions:
        return {}
    stored = await gap_detection_store.get_suggestion_vectors(tenant_id, [s["id"] for s in suggestions])
    for suggestion in suggestions:
        if suggestion["id"] in stored:
            continue
        samples = suggestion.get("sampleQueries") or [suggestion["suggestedTopic"]]
        vector = mean_vector(await _embed_all(samples[:_MAX_SAMPLE_QUERIES]))
        count = suggestion.get("questionCount") or len(samples)
        await gap_detection_store.save_suggestion_vector(tenant_id, suggestion["id"], vector, count)
        stored[suggestion["id"]] = {"vector": vector, "question_count": count}
    return stored


async def _record_gaps(tenant_id: UUID, gap_items: list[tuple[HandoffRecord, str]]) -> dict:
    summary = {"created": 0, "merged": 0, "skipped": 0}
    if not gap_items:
        return summary

    threshold = settings.gap_cluster_similarity_threshold
    vectors = await _embed_all([query for _handoff, query in gap_items])
    clusters = cluster(
        [GapItem(query=query, conversation_id=handoff.conversation_id, vector=vector)
         for (handoff, query), vector in zip(gap_items, vectors)],
        threshold,
    )

    tenant = str(tenant_id)
    new_suggestions = await knowledge_service.list_gap_suggestions(tenant, "NEW")
    dismissed = await knowledge_service.list_gap_suggestions(tenant, "DISMISSED")
    dismissed_ids = {s["id"] for s in dismissed}
    known = await _existing_vectors(tenant_id, new_suggestions + dismissed)
    candidates = {suggestion_id: entry["vector"] for suggestion_id, entry in known.items()}

    for gap_cluster in clusters:
        size = len(gap_cluster.items)
        match = best_match(gap_cluster.centroid, candidates, threshold)
        if match and match[0] in dismissed_ids:
            summary["skipped"] += 1
            continue
        if match:
            suggestion_id = match[0]
            try:
                merged = await knowledge_service.merge_gap_suggestion(
                    tenant, suggestion_id, gap_cluster.queries, size, gap_cluster.conversation_ids
                )
            except httpx.HTTPStatusError as error:
                if error.response.status_code != 409:
                    raise
                # Gợi ý vừa bị dismiss/promote giữa chừng → tạo gợi ý mới.
            else:
                entry = known[suggestion_id]
                vector = weighted_mean(entry["vector"], entry["question_count"], gap_cluster.centroid, size)
                count = merged.get("questionCount") or entry["question_count"] + size
                await gap_detection_store.save_suggestion_vector(tenant_id, suggestion_id, vector, count)
                known[suggestion_id] = {"vector": vector, "question_count": count}
                candidates[suggestion_id] = vector
                summary["merged"] += 1
                continue

        created = await knowledge_service.create_gap_suggestion(
            tenant_id=tenant,
            suggested_topic=await _name_topic(gap_cluster.queries),
            sample_queries=gap_cluster.queries[:_MAX_SAMPLE_QUERIES],
            question_count=size,
            conversation_ids=gap_cluster.conversation_ids,
        )
        await gap_detection_store.save_suggestion_vector(tenant_id, created["id"], gap_cluster.centroid, size)
        summary["created"] += 1
    return summary
