
from __future__ import annotations

from app.domain.knowledge.access import KnowledgeScope

from datetime import datetime, timezone
from uuid import UUID

from app.infrastructure.persistence import analytics_store
from app.domain.analytics import HandoffRecord
from app.infrastructure.http import platform_gateway as external_services
from app.infrastructure.http import knowledge_gateway as knowledge_service
from app.application.pipeline import retrieval
from app.domain.pipeline._shared import parse_ts
from app.domain.pipeline.contracts import RetrievalInput
from seed_data.confidence_thresholds import CONFIDENCE_THRESHOLDS_DEFAULT_CONSERVATIVE

_MAX_SAMPLE_QUERIES = 5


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
    handoffs = await analytics_store.list_unprocessed_handoffs(tenant_id)

    gaps: dict[str, list[str]] = {}
    processed = 0
    for handoff in handoffs:
        processed += 1
        agent_reply = await _find_agent_reply(handoff)
        await analytics_store.mark_handoff_processed(handoff.id)
        if not agent_reply:
            continue
        if await _oracle_check(agent_reply, tenant_id):
            continue
        key = handoff.query.strip().lower()
        gaps.setdefault(key, []).append(handoff.query)

    created = 0
    for sample_queries in gaps.values():
        await knowledge_service.create_gap_suggestion(
            tenant_id=str(tenant_id),
            suggested_topic=sample_queries[0],
            sample_queries=sample_queries[:_MAX_SAMPLE_QUERIES],
            impact_score=len(sample_queries),
        )
        created += 1

    return {"handoffsProcessed": processed, "suggestionsCreated": created}
