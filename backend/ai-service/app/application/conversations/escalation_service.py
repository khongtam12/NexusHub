from __future__ import annotations

import logging
from typing import Any
from uuid import UUID, uuid4

from app.application.conversations.language import localize_system_message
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

_DEFAULT_HANDOFF_TITLE = "Hội thoại cần nhân viên hỗ trợ"
_DEFAULT_NEXT_STEP = "Xem các tin nhắn trước và tiếp tục hỗ trợ từ thông tin khách đã cung cấp."
_HANDOFF_COPY = {
    "customer_requested_human": (
        "Khách muốn gặp nhân viên",
        "Xem nội dung khách đã cung cấp. Chỉ hỏi thêm nếu chưa rõ khách cần hỗ trợ gì.",
    ),
    "protected_tool_params": (
        "Yêu cầu cần được xác minh",
        "Kiểm tra thông tin theo quy trình nội bộ; không yêu cầu khách gửi lại dữ liệu nhạy cảm qua chat.",
    ),
    "max_clarification_exceeded": (
        "Fin chưa xác định rõ yêu cầu",
        "Đọc các trao đổi trước và chỉ hỏi lại những thông tin còn thiếu.",
    ),
    "no_chunks_retrieved": (
        "Fin chưa tìm thấy tài liệu phù hợp",
        "Kiểm tra tài liệu hoặc nguồn nội bộ trước khi trả lời khách.",
    ),
    "conflicting_claim": (
        "Thông tin trong tài liệu chưa thống nhất",
        "Đối chiếu nguồn chính thức trước khi xác nhận với khách.",
    ),
    "router_output_invalid": (
        "Fin chưa xác định được cách xử lý yêu cầu",
        "Xem từng ý khách muốn hỏi và tra cứu thông tin bằng nguồn phù hợp.",
    ),
    "coverage_output_invalid": (
        "Fin chưa kiểm tra được mức độ đầy đủ của câu trả lời",
        "Đối chiếu từng câu hỏi của khách với dữ liệu đã tra cứu trước khi phản hồi.",
    ),
}
_UNVERIFIED_ANSWER = frozenset({"unanswerable", "empty_draft", "tier_a_failed", "no_supported_sentences"})
_REVIEW_REASONS = frozenset({
    "guardrail_pre_blocked", "all_chunks_flagged_injection", "injection_detected", "policy_unavailable",
})


def _format_handoff_note(reason: str, customer_text: str, *, include_summary: bool) -> str:
    # Use the upstream handoff reason; customer text is only a display excerpt.
    needs_review = reason in _REVIEW_REASONS or reason.startswith(("policy_pre_", "policy_post_"))
    if needs_review:
        title = "Yêu cầu cần được xem xét"
        next_step = "Xem nội dung hội thoại và áp dụng quy định hỗ trợ của workspace trước khi phản hồi."
    elif reason in _UNVERIFIED_ANSWER:
        title = "Fin chưa xác minh được câu trả lời"
        next_step = "Kiểm tra nguồn chính thức trước khi trả lời khách."
    else:
        title, next_step = _HANDOFF_COPY.get(reason, (_DEFAULT_HANDOFF_TITLE, _DEFAULT_NEXT_STEP))

    lines = [title]
    if include_summary:
        customer_text = " ".join(customer_text.split())
        if customer_text:
            excerpt = customer_text if len(customer_text) <= 500 else customer_text[:499].rstrip() + "…"
            lines.append(f"Tin nhắn của khách: “{excerpt}”")
    lines.append(f"Gợi ý tiếp nhận: {next_step}")
    return "\n\n".join(lines)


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
    en_suffix = (
        f" You have {remaining} clarification attempt(s) left."
        if remaining
        else " This is the final clarification before I transfer you to a support agent."
    )
    if suggestions:
        vi_content = (
            f"Tôi chưa tìm được câu trả lời chính xác cho: \"{turn_raw_text}\".{suffix}\n\n"
            "Bạn có thể hỏi cụ thể hơn về một trong các chủ đề sau:\n"
            + "\n".join(f"• {item}" for item in suggestions)
        )
        en_content = (
            f"I couldn't find an exact answer for: \"{turn_raw_text}\".{en_suffix}\n\n"
            "Could you be more specific about one of these topics:\n"
            + "\n".join(f"• {item}" for item in suggestions)
        )
    else:
        vi_content = f"Tôi chưa tìm được câu trả lời chính xác cho câu hỏi của bạn.{suffix} Bạn có thể mô tả cụ thể hơn không?"
        en_content = f"I couldn't find an exact answer to your question.{en_suffix} Could you share a bit more detail?"

    content = await localize_system_message(
        customer_text=turn_raw_text,
        vi_text=vi_content,
        en_fallback=en_content,
    )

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


_ZERO_LLM_HANDOFF_REASONS = frozenset({"AI_QUOTA_EXCEEDED", "AI_QUOTA_UNAVAILABLE"})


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
    skip_llm_localization: bool = False,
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
    live_handoff = deployment.customer_visible and current_mode == DeploymentMode.LIVE
    if live_handoff:
        # Only the request that acquires human ownership writes the handoff note/notice.
        if not await platform_gateway.request_ai_handoff(conversation_id, str(tenant_id), reason):
            logger.info(
                "duplicate or superseded handoff suppressed conversation_id=%s",
                conversation_id,
            )
            await conversation_state_store.update_turn(
                turn_id, tenant_id,
                TurnPatch(status=TurnStatus.HANDOFF_PENDING, ended_at=now()),
            )
            return
    await emit_event(conversation_id, ProcessEventType.FAILED, data={"reason": reason})
    handoff_tasks = handoff_tasks_from(task_summaries)
    settings = await _handoff_settings(tenant_id, bot_version.id)

    response = await platform_gateway.send_message({
        "tenant_id": str(tenant_id),
        "conversation_id": conversation_id,
        "direction": "INTERNAL",
        "sender_type": "BOT",
        "sender_id": str(bot_version.id),
        "message_type": "TEXT",
        "content": _format_handoff_note(reason, turn_raw_text, include_summary=settings.attach_conversation_summary),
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
    if live_handoff:
        if settings.customer_message_enabled:
            if skip_llm_localization or reason in _ZERO_LLM_HANDOFF_REASONS:
                # Zero-LLM handoff path: never call localize_system_message when quota is exceeded/unavailable.
                localized_handoff_msg = (
                    (settings.customer_message or "").strip()
                    or "Cuộc hội thoại của bạn đang được chuyển cho nhân viên hỗ trợ. / Transferring you to a human support agent."
                )
            else:
                localized_handoff_msg = await localize_system_message(
                    customer_text=turn_raw_text,
                    vi_text=settings.customer_message,
                    en_fallback="I'm transferring your conversation to a human support agent who will assist you shortly.",
                )
            await platform_gateway.send_message({
                "tenant_id": str(tenant_id),
                "conversation_id": conversation_id,
                "direction": "OUTBOUND",
                "sender_type": "BOT",
                "sender_id": str(bot_version.id),
                "message_type": "TEXT",
                "content": localized_handoff_msg,
                "payload": {"handoffNotice": True, "reason": reason},
            })
