from __future__ import annotations

import logging
from typing import Any
from uuid import UUID, uuid4

from app.application.conversations.tracing import now
from app.bot_version import BotVersionConfig
from app.domain.models.entities import VisibilityMode
from app.infrastructure.http import platform_gateway
from app.infrastructure.http.process_event_gateway import ProcessEventType, emit_event
from app.infrastructure.persistence import analytics_store

logger = logging.getLogger(__name__)

MAX_CLARIFICATION_ATTEMPTS = 2

REASONS = {
    "unanswerable": "Không tìm thấy câu trả lời đáng tin cậy trong tài liệu.",
    "no_chunks_retrieved": "Không tìm thấy tài liệu liên quan đến câu hỏi.",
    "guardrail_pre_blocked": "Câu hỏi bị chặn bởi bộ lọc an toàn đầu vào.",
    "all_chunks_flagged_injection": "Tài liệu tìm thấy có dấu hiệu prompt injection.",
    "empty_draft": "Không thể tạo bản nháp từ tài liệu tìm thấy.",
    "tier_a_failed": "Bản nháp không đạt kiểm chứng Tier A.",
    "no_supported_sentences": "Bản nháp không được tài liệu nguồn hỗ trợ.",
    "conflicting_claim": "Tài liệu nguồn chứa thông tin mâu thuẫn.",
    "all_tasks_escalated": "Tất cả tác vụ cần chuyển tiếp cho nhân viên.",
}


async def ask_clarification(
    *,
    conversation_id: str,
    bot_version: BotVersionConfig,
    turn_raw_text: str,
    task_summaries: list[dict[str, Any]],
    turn_id: UUID,
    tenant_id: UUID,
) -> bool:
    from app.infrastructure.http import process_event_gateway

    count = await process_event_gateway.increment_clarification_count(conversation_id)
    if count > MAX_CLARIFICATION_ATTEMPTS:
        await process_event_gateway.reset_clarification_count(conversation_id)
        return False

    suggestions = list(dict.fromkeys(
        summary.get("query", "").strip() for summary in task_summaries if summary.get("query", "").strip()
    ))[:4]
    remaining = MAX_CLARIFICATION_ATTEMPTS - count
    suffix = f" Bạn còn {remaining} lần làm rõ." if remaining else " Đây là lần làm rõ cuối trước khi chuyển nhân viên."
    if suggestions:
        content = (
            f"Tôi chưa tìm được câu trả lời chính xác cho: \"{turn_raw_text}\".{suffix}\n\n"
            "Bạn có thể hỏi cụ thể hơn về một trong các chủ đề sau:\n"
            + "\n".join(f"• {item}" for item in suggestions)
        )
    else:
        content = f"Tôi chưa tìm được câu trả lời chính xác cho câu hỏi của bạn.{suffix} Bạn có thể mô tả cụ thể hơn không?"

    await emit_event(conversation_id, ProcessEventType.FAILED, data={"reason": "clarification_requested"})
    await platform_gateway.send_message({
        "conversation_id": conversation_id,
        "direction": "OUTBOUND",
        "sender_type": "BOT",
        "sender_id": str(bot_version.id),
        "message_type": "TEXT",
        "content": content,
    })
    logger.info("clarification sent attempt=%d conversation_id=%s", count, conversation_id)
    return True


async def handoff(
    *,
    turn_id: UUID,
    tenant_id: UUID,
    bot_version: BotVersionConfig,
    conversation_id: str,
    turn_raw_text: str,
    reason: str,
    task_summaries: list[dict[str, Any]],
) -> None:
    await emit_event(conversation_id, ProcessEventType.FAILED, data={"reason": reason})
    friendly_reason = REASONS.get(reason, reason)
    lines = [
        "🚨 [YÊU CẦU BÀN GIAO CHO NHÂN VIÊN]",
        f"👤 Khách hỏi: \"{turn_raw_text}\"",
        f"📝 Lý do bàn giao: {friendly_reason}",
        "",
        "🔍 Chi tiết phân tích của AI:",
    ]
    for summary in task_summaries:
        status = "Chuyển tiếp cho người" if summary["status"] == "ESCALATED" else "Đã trả lời"
        detail = REASONS.get(summary.get("reason"), summary.get("reason") or "")
        lines.append(f"• Ý định \"{summary['query']}\": {status}" + (f" ({detail})" if detail else ""))
    lines.append(f"\n🤖 Bot Version: {bot_version.id}")

    response = await platform_gateway.send_message({
        "conversation_id": conversation_id,
        "direction": "INTERNAL",
        "sender_type": "BOT",
        "sender_id": str(bot_version.id),
        "message_type": "TEXT",
        "content": "\n".join(lines),
    })
    await analytics_store.record_handoff(analytics_store.HandoffRecord(
        id=uuid4(), turn_id=turn_id, conversation_id=conversation_id, tenant_id=tenant_id,
        query=turn_raw_text, reason=reason,
        handoff_message_id=(response.get("data") or {}).get("id"), created_at=now(),
    ))
    if bot_version.visibility_mode == VisibilityMode.LIVE:
        await platform_gateway.update_conversation_status(
            conversation_id, {"toStatus": "PENDING_AGENT", "trigger": "LOW_AI_CONFIDENCE", "reason": reason}
        )
