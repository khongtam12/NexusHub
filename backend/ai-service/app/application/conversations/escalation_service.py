from __future__ import annotations

import logging
from typing import Any
from uuid import UUID, uuid4

from app.application.conversations.tracing import now
from app.application import deployment_control
from app.bot_version import BotVersionConfig
from app.infrastructure.http import platform_gateway
from app.infrastructure.http.process_event_gateway import ProcessEventType, emit_event
from app.infrastructure.persistence import analytics_store, conversation_state_store, handoff_store
from app.infrastructure.persistence.patches import TurnPatch
from app.domain.deployment import DeploymentMode, RuntimeDeploymentContext
from app.domain.conversation.models import TurnStatus
from app.domain.analytics import HandoffRecord, HandoffTask

logger = logging.getLogger(__name__)


def handoff_tasks_from(task_summaries: list[dict[str, Any]]) -> list[HandoffTask]:
    tasks = []
    for summary in task_summaries:
        query = str(summary.get("query") or "").strip()
        if query:
            tasks.append(HandoffTask(query=query, reason=summary.get("reason")))
    return tasks

async def _handoff_settings(tenant_id: UUID, bot_version_id: UUID | None = None):
    try:
        return await handoff_store.get(tenant_id, bot_version_id)
    except Exception:
        logger.exception("cannot load handoff settings; using safe runtime defaults tenant_id=%s", tenant_id)
        from app.domain.handoff import HandoffSettings
        return HandoffSettings(tenant_id=tenant_id)

REASONS = {
    "protected_tool_params": "Yêu cầu cần dữ liệu đã được che; chuyển nhân viên, không yêu cầu khách gửi lại.",
    "missing_tool_params": "Chưa đủ thông tin để xác định yêu cầu.",
    "unknown_tool": "Không có công cụ phù hợp với yêu cầu.",
    "router_output_invalid": "Không xác thực được kế hoạch xử lý.",
    "coverage_output_invalid": "Không xác định được các ý đã được bao phủ.",
    "unanswerable": "Không tìm thấy câu trả lời đáng tin cậy trong tài liệu.",
    "no_chunks_retrieved": "Không tìm thấy tài liệu liên quan đến câu hỏi.",
    "guardrail_pre_blocked": "Câu hỏi bị chặn bởi bộ lọc an toàn đầu vào.",
    "all_chunks_flagged_injection": "Tài liệu tìm thấy có dấu hiệu prompt injection.",
    "empty_draft": "Không thể tạo bản nháp từ tài liệu tìm thấy.",
    "tier_a_failed": "Bản nháp không đạt kiểm chứng Tier A.",
    "no_supported_sentences": "Bản nháp không được tài liệu nguồn hỗ trợ.",
    "conflicting_claim": "Tài liệu nguồn chứa thông tin mâu thuẫn.",
    "all_tasks_escalated": "Tất cả tác vụ cần chuyển tiếp cho nhân viên.",
    "policy_unavailable": "Không thể xác minh chính sách an toàn của doanh nghiệp; chuyển tiếp cho nhân viên hỗ trợ.",
}


async def ask_clarification(
    *,
    conversation_id: str,
    bot_version: BotVersionConfig,
    turn_raw_text: str,
    task_summaries: list[dict[str, Any]],
    turn_id: UUID,
    tenant_id: UUID,
    deployment: RuntimeDeploymentContext,
) -> bool:
    from app.infrastructure.http import process_event_gateway

    settings = await _handoff_settings(tenant_id, bot_version.id)
    max_attempts = settings.max_clarification_attempts
    count = await process_event_gateway.increment_clarification_count(conversation_id)
    if count > max_attempts:
        await process_event_gateway.reset_clarification_count(conversation_id)
        return False

    suggestions = list(dict.fromkeys(
        summary.get("query", "").strip() for summary in task_summaries if summary.get("query", "").strip()
    ))[:4]
    remaining = max_attempts - count
    suffix = f" Bạn còn {remaining} lần làm rõ." if remaining else " Đây là lần làm rõ cuối trước khi chuyển nhân viên."
    if suggestions:
        content = (
            f"Tôi chưa tìm được câu trả lời chính xác cho: \"{turn_raw_text}\".{suffix}\n\n"
            "Bạn có thể hỏi cụ thể hơn về một trong các chủ đề sau:\n"
            + "\n".join(f"• {item}" for item in suggestions)
        )
    else:
        content = f"Tôi chưa tìm được câu trả lời chính xác cho câu hỏi của bạn.{suffix} Bạn có thể mô tả cụ thể hơn không?"

    current_mode = await deployment_control.resolve_mode(
        tenant_id, bot_version.id, deployment.channel_type, deployment.channel_id
    )
    if current_mode == DeploymentMode.OFF:
        logger.info("clarification suppressed by kill switch conversation_id=%s", conversation_id)
        await conversation_state_store.update_turn(
            turn_id, tenant_id, TurnPatch(status=TurnStatus.CANCELLED, ended_at=now())
        )
        return True
    await emit_event(conversation_id, ProcessEventType.FAILED, data={"reason": "clarification_requested"})
    response = await platform_gateway.send_message({
        "tenant_id": str(tenant_id),
        "conversation_id": conversation_id,
        "direction": (
            "OUTBOUND"
            if deployment.customer_visible and current_mode == DeploymentMode.LIVE
            else "INTERNAL"
        ),
        "sender_type": "BOT",
        "sender_id": str(bot_version.id),
        "message_type": "TEXT",
        "content": content,
    })
    await conversation_state_store.update_turn(
        turn_id,
        tenant_id,
        TurnPatch(
            status=TurnStatus.AWAITING_INFO,
            outbound_message_id=(response.get("data") or {}).get("id"),
            ended_at=now(),
        ),
    )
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
    deployment: RuntimeDeploymentContext,
) -> None:
    current_mode = await deployment_control.resolve_mode(
        tenant_id, bot_version.id, deployment.channel_type, deployment.channel_id
    )
    if current_mode == DeploymentMode.OFF:
        logger.info("handoff note suppressed by kill switch conversation_id=%s", conversation_id)
        await conversation_state_store.update_turn(
            turn_id, tenant_id, TurnPatch(status=TurnStatus.CANCELLED, ended_at=now())
        )
        return
    if deployment.customer_visible and current_mode == DeploymentMode.LIVE:
        current = await platform_gateway.get_conversation(conversation_id, str(tenant_id))
        current_status = (current.get("data") or {}).get("status")
        if current_status in {"PENDING_AGENT", "AGENT_HANDLED"}:
            logger.info(
                "duplicate handoff suppressed conversation_id=%s status=%s",
                conversation_id, current_status,
            )
            await conversation_state_store.update_turn(
                turn_id, tenant_id,
                TurnPatch(status=TurnStatus.HANDOFF_PENDING, ended_at=now()),
            )
            return
    await emit_event(conversation_id, ProcessEventType.FAILED, data={"reason": reason})
    friendly_reason = REASONS.get(reason, reason)
    handoff_tasks = handoff_tasks_from(task_summaries)
    settings = await _handoff_settings(tenant_id, bot_version.id)
    if not settings.attach_conversation_summary:
        task_summaries = []
    lines = [
        "🚨 [YÊU CẦU BÀN GIAO CHO NHÂN VIÊN]",
        f"👤 Khách hỏi: \"{turn_raw_text}\"",
        f"📝 Lý do bàn giao: {friendly_reason}",
        "",
        "🔍 Chi tiết phân tích của AI:",
    ]
    if not settings.attach_conversation_summary:
        lines = lines[:3]
    for summary in task_summaries:
        status = "Chuyển tiếp cho người" if summary["status"] == "ESCALATED" else "Đã trả lời"
        detail = REASONS.get(summary.get("reason"), summary.get("reason") or "")
        lines.append(f"• Ý định \"{summary['query']}\": {status}" + (f" ({detail})" if detail else ""))
    lines.append(f"\n🤖 Bot Version: {bot_version.id}")

    response = await platform_gateway.send_message({
        "tenant_id": str(tenant_id),
        "conversation_id": conversation_id,
        "direction": "INTERNAL",
        "sender_type": "BOT",
        "sender_id": str(bot_version.id),
        "message_type": "TEXT",
        "content": "\n".join(lines),
    })
    await analytics_store.record_handoff(HandoffRecord(
        id=uuid4(), turn_id=turn_id, conversation_id=conversation_id, tenant_id=tenant_id,
        query=turn_raw_text, reason=reason, tasks=handoff_tasks,
        handoff_message_id=(response.get("data") or {}).get("id"), created_at=now(),
    ))
    await conversation_state_store.update_turn(
        turn_id,
        tenant_id,
        TurnPatch(
            status=TurnStatus.HANDOFF_PENDING,
            outbound_message_id=(response.get("data") or {}).get("id"),
            ended_at=now(),
        ),
    )
    if deployment.customer_visible and current_mode == DeploymentMode.LIVE:
        # Change ownership first so another AI turn cannot race the public notice.
        await platform_gateway.update_conversation_status(
            conversation_id, {"toStatus": "PENDING_AGENT", "trigger": "LOW_AI_CONFIDENCE", "reason": reason}
        )
        if settings.customer_message_enabled:
            await platform_gateway.send_message({
                "tenant_id": str(tenant_id),
                "conversation_id": conversation_id,
                "direction": "OUTBOUND",
                "sender_type": "BOT",
                "sender_id": str(bot_version.id),
                "message_type": "TEXT",
                "content": settings.customer_message,
                "payload": {"handoffNotice": True, "reason": reason},
            })
