"""Scoped intent selection for the staff inbox. The model never supplies a record ID."""
import asyncio
import json
import logging
import re
from dataclasses import dataclass
from enum import Enum
from time import perf_counter

from app.application.ports.pipeline import get_pipeline_dependencies
from app.application.tools import ToolAudience, copilot_tool_registry
from app.domain.pipeline.guardrail_pre import redact_pii

logger = logging.getLogger(__name__)
ROUTER_TIMEOUT_SECONDS = 20

_DISQUALIFY_TERMS = (
    " và ", " rồi ", " đồng thời ", " sau đó ",
    "tạo ", "đóng ", "xóa ", "xoá ", "cập nhật", "chuyển ", "đổi ", "sửa ",
    "đã đóng", "đã giải quyết", "đã hoàn tất", "lịch sử", "tất cả", "toàn bộ", "cả workspace",
    "phiếu này", "cuộc trò chuyện này", "hội thoại này", "ai đang phụ trách", "ai phụ trách",
)

_MY_ASSIGNED_PATTERNS = (
    re.compile(
        r"^(?:hiện(?:\s+tại)?\s+)?(?:tôi|mình|em)\s+đang\s+(?:phụ\s+trách|xử\s+lý|đảm\s+nhận|chịu\s+trách\s+nhiệm)\s+"
        r"(?:những\s+|nhưng\s+|các\s+)?(?:phiếu|ticket)(?:\s+(?:hỗ\s+trợ|chưa\s+hoàn\s+tất|đang\s+mở))?\s+nào$"
    ),
    re.compile(
        r"^(?:cho\s+(?:tôi|mình)\s+xem\s+|liệt\s+kê\s+)?(?:danh\s+sách\s+)?(?:những\s+|nhưng\s+|các\s+)?"
        r"(?:phiếu|ticket)(?:\s+(?:hỗ\s+trợ|chưa\s+hoàn\s+tất|đang\s+mở))?\s+"
        r"(?:(?:mà\s+)?(?:tôi|mình|em)\s+đang\s+(?:phụ\s+trách|xử\s+lý|đảm\s+nhận|chịu\s+trách\s+nhiệm)|(?:đang\s+)?được\s+giao\s+cho\s+(?:tôi|mình|em)|của\s+(?:tôi|mình))$"
    ),
    re.compile(
        r"^(?:những\s+|nhưng\s+|các\s+)?(?:phiếu|ticket)(?:\s+(?:hỗ\s+trợ|chưa\s+hoàn\s+tất|đang\s+mở))?\s+nào\s+"
        r"(?:đang\s+)?(?:được\s+giao\s+cho|thuộc\s+về)\s+(?:tôi|mình|em)$"
    ),
)


class Intent(str, Enum):
    INFO = "knowledge"
    DETAILS = "get_current_conversation_ticket_details"
    MINE = "list_my_assigned_tickets"
    SUMMARIZE = "summarize_conversation"
    MISSING_INFO = "missing_info_check"
    DRAFT_REPLY = "draft_reply"
    PRIORITY = "update_ticket_priority"
    STATUS = "update_ticket_status"
    NOTE = "add_summary_note"
    CREATE_TICKET = "create_ticket_from_conversation"
    UNSUPPORTED = "unsupported"


# Values the router may extract for an ACTION; each tool accepts only its own subset.
ACTION_VALUES = ("LOW", "NORMAL", "HIGH", "URGENT", "IN_PROGRESS", "WAITING_ON_CUSTOMER", "RESOLVED")
NO_VALUE = "NONE"


@dataclass(frozen=True)
class Route:
    intent: Intent | str
    value: str | None = None


CONVERSATION_INTENTS = {
    Intent.SUMMARIZE: (
        "Summarize the currently open conversation for staff: customer request, known facts and suggested next step. "
        "Examples: 'Khách này đang cần gì?', 'Tóm tắt đoạn chat giúp tôi'."
    ),
    Intent.MISSING_INFO: (
        "Identify information needed to resolve the current customer's request, not a general policy question. "
        "Examples: 'Còn thiếu gì để xử lý yêu cầu này?', 'Tôi cần hỏi thêm khách thông tin gì?'."
    ),
    Intent.DRAFT_REPLY: (
        "Write a draft reply for the current customer to be reviewed by staff. Never send a message. "
        "Examples: 'Soạn giúp tôi câu trả lời cho khách', 'Viết nháp phản hồi khách này'. "
        "An explicit request to send or publish is an unsupported write, not a draft."
    ),
}


# Proposal-only actions built from the open conversation. Staff confirms; the client performs the write.
CONVERSATION_ACTIONS = {
    Intent.NOTE: (
        "Propose saving a summary of the currently open conversation as an internal note. "
        "Examples: 'Ghi tóm tắt hội thoại vào note', 'Lưu tóm tắt này thành ghi chú nội bộ'."
    ),
    Intent.CREATE_TICKET: (
        "Propose creating a ticket for the currently open conversation, prefilled from its summary. "
        "Examples: 'Tạo phiếu cho hội thoại này', 'Chuyển cuộc trò chuyện này thành ticket'."
    ),
}


def _match_obvious_my_assigned_tickets(query: str) -> Intent | None:
    normalized = re.sub(r"[?!.,;:]+", " ", query.strip().lower())
    normalized = re.sub(r"\s+", " ", normalized).strip()
    if not normalized or len(normalized) > 120:
        return None
    padded = f" {normalized} "
    if any(term in padded for term in _DISQUALIFY_TERMS):
        return None
    if any(pattern.match(normalized) for pattern in _MY_ASSIGNED_PATTERNS):
        return Intent.MINE
    return None


async def choose(query: str) -> Route:
    start = perf_counter()
    fast_intent = _match_obvious_my_assigned_tickets(query)
    if fast_intent is not None:
        logger.info("copilot_router outcome=%s source=fast_path latency_ms=%.1f", fast_intent.value, (perf_counter() - start) * 1000)
        return Route(fast_intent)

    schema = copilot_tool_registry.build_router_schema(audience=ToolAudience.COPILOT)
    options = schema["properties"]["intent"]["enum"]
    options.extend(intent.value for intent in (*CONVERSATION_INTENTS, *CONVERSATION_ACTIONS))
    allowed = set(options)
    # Every property is required so the schema also satisfies strict structured-output providers.
    schema["properties"]["value"] = {"type": "string", "enum": [*ACTION_VALUES, NO_VALUE]}
    schema["required"] = ["intent", "value"]
    schema["additionalProperties"] = False
    context_instructions = "\n".join(f"- {intent.value}: {description}" for intent, description in CONVERSATION_INTENTS.items())
    action_instructions = "\n".join(f"- {intent.value}: {description}" for intent, description in CONVERSATION_ACTIONS.items())
    prompt = json.dumps({
        "instruction": copilot_tool_registry.build_router_instruction(audience=ToolAudience.COPILOT)
        + "\nThese read-only intents are also supported, but only for the currently open conversation:\n"
        + context_instructions
        + "\nThese proposal-only actions are also supported for the currently open conversation; staff confirms them:\n"
        + action_instructions
        + "\nSet value only for update_ticket_priority or update_ticket_status, to the target the staff stated; "
        "otherwise set value to NONE. Never guess a target that was not stated."
        + "\nIf a question is ambiguous, targets another conversation or combines a read with a write, choose unsupported. "
        "A general question about policy remains knowledge unless the agent asks to draft a reply for the current customer.",
        "question": redact_pii(query)[0],
    }, ensure_ascii=False)
    outcome = "error"
    try:
        raw = await asyncio.wait_for(
            get_pipeline_dependencies().llm.route_call(prompt, schema),
            timeout=ROUTER_TIMEOUT_SECONDS,
        )
        parsed = json.loads(raw)
        raw_intent = str(parsed["intent"])
        if raw_intent not in allowed:
            raise ValueError(f"Unsupported router intent: {raw_intent}")
        intent: Intent | str = Intent(raw_intent) if raw_intent in Intent._value2member_map_ else raw_intent
        raw_value = parsed.get("value")
        value = raw_value if isinstance(raw_value, str) and raw_value in ACTION_VALUES else None
        outcome = raw_intent
        return Route(intent, value)
    except Exception as exc:
        logger.warning(
            "copilot_router failed error=%s latency_ms=%.1f",
            type(exc).__name__,
            (perf_counter() - start) * 1000,
            exc_info=True,
        )
        raise
    finally:
        logger.info("copilot_router outcome=%s source=llm latency_ms=%.1f", outcome, (perf_counter() - start) * 1000)
