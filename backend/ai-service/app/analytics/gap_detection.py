"""Epic 3 — Content Gap Detection, oracle test (design-criteria.md §9.2) —
knowledge-epic34-ai-persistence-plan-v0.1.md §3. Job chạy TAY qua route
FastAPI (`POST /internal/jobs/gap-detection`), không lập lịch tự động ở P1
(quyết định #3 đã chốt với người dùng, 2026-08-20).

Oracle test: lấy lời giải THẬT của agent sau 1 lượt handoff làm query, chạy
lại đúng bộ retrieval (bỏ ACL filter end-user — visibility_allowed mở rộng
PUBLIC+INTERNAL). Tìm thấy chunk đủ điểm ⇒ "retrieval hụt" (không phải lỗi
thiếu nội dung, bỏ qua). Không tìm thấy ⇒ "thiếu tri thức" ⇒ tạo/gộp gợi ý
gửi sang knowledge-service.

Gom nhóm gợi ý theo query đã chuẩn hoá (lowercase + strip) — KHÔNG phải
clustering ngữ nghĩa thật (vd theo cosine similarity embedding). Đơn giản
hoá có chủ đích cho P1: đủ gộp các câu hỏi trùng/gần trùng chữ, chưa gộp được
câu hỏi cùng ý nhưng khác chữ. Nâng cấp lên clustering ngữ nghĩa là việc của
sau, khi có đủ dữ liệu thật để biết heuristic đơn giản này có đủ dùng không.
"""

from __future__ import annotations

from datetime import datetime, timezone
from uuid import UUID

from app.clients import analytics_store, external_services, knowledge_service
from app.pipeline import retrieval
from app.pipeline._shared import parse_ts
from app.schemas.pipeline_io import RetrievalInput
from seed_data.confidence_thresholds import CONFIDENCE_THRESHOLDS_DEFAULT_CONSERVATIVE

_MAX_SAMPLE_QUERIES = 5


def _now() -> datetime:
    return datetime.now(timezone.utc)


async def _find_agent_reply(handoff: analytics_store.HandoffRecord) -> str | None:
    """Tin nhắn OUTBOUND đầu tiên của AGENT sau thời điểm handoff, trong
    30 tin gần nhất của conversation. Giới hạn đã biết: nếu agent trả lời
    sau hơn 30 tin nhắn khác chen giữa, job này bỏ lỡ — chấp nhận cho P1,
    không phải trường hợp phổ biến."""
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
    """True = tìm thấy trong KB (retrieval hụt, không phải thiếu tri thức).

    channel cố ý để None (không lọc theo kênh) -- cùng lý do đã bỏ ACL
    (visibility_allowed nới ra cả INTERNAL): đây là oracle test "tri thức có
    tồn tại trong KB hay không", không phải "Fin có thấy được nó ở cấu hình
    hiện tại". Quên bật finEnabled cho 1 bài viết là lỗi vận hành, không phải
    lỗ hổng tri thức -- không nên tạo ContentGapSuggestion cho trường hợp đó
    (knowledge-b0-index-sync-fix-plan-v0.1.md §4, mục B0.5)."""
    output = await retrieval.run(
        RetrievalInput(
            query=query,
            tenant_id=tenant_id,
            visibility_allowed=["PUBLIC", "INTERNAL"],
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
