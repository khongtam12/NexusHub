"""Staff Copilot READ/ACTION tools executed internally against backend microservices."""

from __future__ import annotations

import logging

import httpx

from app.application.tools.registry import (
    ToolAudience,
    ToolContext,
    ToolExecutionResult,
    ToolRegistry,
    ToolSpec,
    ToolTrack,
)
from app.infrastructure.http import platform_gateway

logger = logging.getLogger(__name__)

_PRIORITIES: dict[str, str] = {
    "LOW": "Thấp",
    "NORMAL": "Bình thường",
    "HIGH": "Cao",
    "URGENT": "Khẩn cấp",
}

_STATUSES: dict[str, str] = {
    "SUBMITTED": "Đã tiếp nhận",
    "IN_PROGRESS": "Đang xử lý",
    "WAITING_ON_CUSTOMER": "Chờ khách phản hồi",
    "RESOLVED": "Đã giải quyết",
}


_CHANNELS: dict[str, str] = {
    "WEB_WIDGET": "Web Widget",
    "FB_MESSENGER": "Messenger",
    "INSTAGRAM": "Instagram",
    "TELEGRAM": "Telegram",
    "ZALO_BOT": "Zalo",
    "EMAIL": "Email",
}


async def _list_my_assigned_tickets(ctx: ToolContext) -> ToolExecutionResult:
    tool_name = "list_my_assigned_tickets"
    try:
        response = await platform_gateway.list_copilot_my_assigned_tickets(
            str(ctx.tenant_id),
            ctx.user_id or "",
        )
    except httpx.HTTPError:
        return ToolExecutionResult(
            tool=tool_name,
            confident=False,
            suggestion="Hiện chưa tra cứu được danh sách phiếu. Vui lòng thử lại.",
        )

    if response.status_code == 403:
        return ToolExecutionResult(
            tool=tool_name,
            confident=False,
            suggestion="Bạn không có quyền xem danh sách phiếu được giao trong workspace này.",
        )
    if response.status_code != 200:
        return ToolExecutionResult(
            tool=tool_name,
            confident=False,
            suggestion="Hiện chưa tra cứu được danh sách phiếu. Vui lòng thử lại.",
        )

    try:
        data = response.json()
        total_count = data["totalCount"]
        items = data["items"]
        if (type(total_count) is not int or not isinstance(items, list)
                or total_count < len(items) or bool(total_count) != bool(items)
                or any(not isinstance(t, dict) or not all(isinstance(t.get(k), str)
                       for k in ("title", "status", "priority")) or not isinstance(t.get("number"), (int, str))
                       for t in items)):
            raise ValueError("Invalid ticket list")
    except (KeyError, ValueError, TypeError):
        return ToolExecutionResult(tool=tool_name, confident=False,
                                   suggestion="Hiện chưa tra cứu được danh sách phiếu. Vui lòng thử lại.")
    if total_count == 0:
        return ToolExecutionResult(
            tool=tool_name,
            confident=True,
            suggestion="Bạn không có phiếu chưa hoàn tất nào được giao trong workspace này.",
            data={"totalCount": 0, "items": []},
        )

    rows = []
    for t in items:
        channel_raw = t.get("channelType")
        channel_part = f" · {_CHANNELS.get(str(channel_raw).upper(), channel_raw)}" if isinstance(channel_raw, str) and channel_raw else ""
        rows.append(
            f"#{t['number']} · {t['title']}{channel_part} · {_STATUSES.get(t['status'], t['status'])} · "
            f"Ưu tiên: {_PRIORITIES.get(t['priority'], t['priority'])}"
        )
    header = f"Bạn đang phụ trách {total_count} phiếu chưa hoàn tất. {len(rows)} phiếu cập nhật gần nhất:"
    return ToolExecutionResult(
        tool=tool_name,
        confident=True,
        suggestion="\n".join([header, *rows]),
        data={"totalCount": total_count, "items": items},
    )


async def _get_current_conversation_ticket_details(ctx: ToolContext) -> ToolExecutionResult:
    tool_name = "get_current_conversation_ticket_details"
    try:
        response = await platform_gateway.get_copilot_conversation_ticket_details(
            str(ctx.tenant_id),
            ctx.user_id or "",
            str(ctx.conversation_id),
        )
    except httpx.HTTPError:
        return ToolExecutionResult(
            tool=tool_name,
            confident=False,
            suggestion="Hiện chưa tra cứu được phiếu. Vui lòng thử lại.",
        )

    if response.status_code in (403, 404):
        return ToolExecutionResult(
            tool=tool_name,
            confident=False,
            suggestion="Bạn không có quyền xem phiếu hoặc hội thoại không còn khả dụng.",
        )
    if response.status_code == 204:
        return ToolExecutionResult(
            tool=tool_name,
            confident=True,
            suggestion="Cuộc trò chuyện này chưa có phiếu hỗ trợ.",
        )
    if response.status_code != 200:
        return ToolExecutionResult(
            tool=tool_name,
            confident=False,
            suggestion="Hiện chưa tra cứu được phiếu. Vui lòng thử lại.",
        )

    data = response.json()
    number = data["number"]
    status = _STATUSES.get(data["status"], data["status"])
    priority = _PRIORITIES.get(data["priority"], data["priority"])
    assignee_id = data.get("assigneeId")
    owner = assignee_id if assignee_id else "Chưa phân công"
    return ToolExecutionResult(
        tool=tool_name,
        confident=True,
        suggestion=(
            f"Phiếu #{number} · Trạng thái: {status} · Ưu tiên: {priority} · "
            f"Người phụ trách hội thoại: {owner}."
        ),
        data={"number": number, "status": data["status"], "priority": data["priority"], "assigneeId": assignee_id},
    )


_PRIORITY_TARGETS = ("LOW", "NORMAL", "HIGH", "URGENT")
_STATUS_TARGETS = ("IN_PROGRESS", "WAITING_ON_CUSTOMER", "RESOLVED")
_ACTION_FIELDS: dict[str, tuple[str, tuple[str, ...], dict[str, str], str]] = {
    # tool name -> (ticket field, allowed targets, display labels, field label)
    "update_ticket_priority": ("priority", _PRIORITY_TARGETS, _PRIORITIES, "mức ưu tiên"),
    "update_ticket_status": ("status", _STATUS_TARGETS, _STATUSES, "trạng thái"),
}


async def _propose_ticket_update(tool_name: str, ctx: ToolContext) -> ToolExecutionResult:
    """Build a confirmation proposal only. The write happens in the client, through the gateway."""
    field, targets, labels, field_label = _ACTION_FIELDS[tool_name]
    target = (ctx.value or "").strip().upper()
    if target not in targets:
        options = ", ".join(labels[t] for t in targets)
        return ToolExecutionResult(
            tool=tool_name,
            confident=False,
            suggestion=f"Bạn muốn đổi {field_label} của phiếu thành gì? Các lựa chọn: {options}.",
        )
    try:
        response = await platform_gateway.get_copilot_conversation_ticket_details(
            str(ctx.tenant_id), ctx.user_id or "", str(ctx.conversation_id),
        )
    except httpx.HTTPError:
        return ToolExecutionResult(tool=tool_name, confident=False,
                                   suggestion="Hiện chưa tra cứu được phiếu. Vui lòng thử lại.")
    if response.status_code in (403, 404):
        return ToolExecutionResult(tool=tool_name, confident=False,
                                   suggestion="Bạn không có quyền xem phiếu hoặc hội thoại không còn khả dụng.")
    if response.status_code == 204:
        return ToolExecutionResult(
            tool=tool_name, confident=False,
            suggestion=f"Cuộc trò chuyện này chưa có phiếu hỗ trợ nên chưa thể đổi {field_label}.",
        )
    try:
        if response.status_code != 200:
            raise ValueError("unexpected status")
        data = response.json()
        ticket_id, number, current = data["id"], data["number"], data[field]
        if not isinstance(ticket_id, str) or not ticket_id or not isinstance(current, str) \
                or not isinstance(number, (int, str)):
            raise ValueError("invalid ticket details")
    except (KeyError, ValueError, TypeError):
        return ToolExecutionResult(tool=tool_name, confident=False,
                                   suggestion="Hiện chưa tra cứu được phiếu. Vui lòng thử lại.")
    if current == target:
        return ToolExecutionResult(
            tool=tool_name, confident=True,
            suggestion=f"Phiếu #{number} đã ở {field_label} {labels.get(target, target)}, không cần thay đổi.",
        )
    note = (" Hội thoại cũng sẽ được đánh dấu đã giải quyết."
            if field == "status" and target == "RESOLVED" else "")
    logger.info("copilot_action_proposed tool=%s tenant=%s user=%s conversation=%s ticket=%s from=%s to=%s",
                tool_name, ctx.tenant_id, ctx.user_id, ctx.conversation_id, ticket_id, current, target)
    return ToolExecutionResult(
        tool=tool_name,
        confident=True,
        suggestion=(
            f"Đổi {field_label} phiếu #{number}: {labels.get(current, current)} → {labels.get(target, target)}."
            f"{note} Bấm xác nhận để thực hiện."
        ),
        data={"proposal": {
            "action": "update_ticket",
            "ticketId": ticket_id,
            "number": number,
            "field": field,
            "from": current,
            "to": target,
        }},
    )


async def _propose_priority_update(ctx: ToolContext) -> ToolExecutionResult:
    return await _propose_ticket_update("update_ticket_priority", ctx)


async def _propose_status_update(ctx: ToolContext) -> ToolExecutionResult:
    return await _propose_ticket_update("update_ticket_status", ctx)


def build_copilot_tool_registry() -> ToolRegistry:
    registry = ToolRegistry()
    registry.register(
        ToolSpec(
            name="list_my_assigned_tickets",
            track=ToolTrack.READ,
            audience=ToolAudience.COPILOT,
            description=(
                "Use for the signed-in staff member's own open assigned tickets across the workspace, "
                "regardless of the open chat."
            ),
            routing_examples=(
                "Tôi đang phụ trách những phiếu nào?",
                "Hiện tôi đang phụ trách những phiếu nào?",
                "Tìm cuộc trò chuyện có ticket tôi đảm nhận",
                "Hiện tôi có ticket nào?",
            ),
            handler=_list_my_assigned_tickets,
            requires_conversation=False,
            requires_user=True,
        )
    )
    registry.register(
        ToolSpec(
            name="get_current_conversation_ticket_details",
            track=ToolTrack.READ,
            audience=ToolAudience.COPILOT,
            description=(
                "Use only for actual priority, assignee, number or status of the ticket "
                "in the currently open chat."
            ),
            routing_examples=(
                "Phiếu này ưu tiên mức nào?",
                "Ai đang phụ trách cuộc trò chuyện này?",
            ),
            handler=_get_current_conversation_ticket_details,
            requires_conversation=True,
            requires_user=True,
        )
    )
    registry.register(
        ToolSpec(
            name="update_ticket_priority",
            track=ToolTrack.ACTION,
            audience=ToolAudience.COPILOT,
            description=(
                "Propose changing the priority of the ticket in the currently open chat; staff confirms it. "
                "Set value to LOW, NORMAL, HIGH or URGENT, or NONE when the target is not stated."
            ),
            routing_examples=(
                "Nâng phiếu này lên khẩn cấp",
                "Đổi mức ưu tiên phiếu thành thấp",
            ),
            handler=_propose_priority_update,
            requires_conversation=True,
            requires_user=True,
        )
    )
    registry.register(
        ToolSpec(
            name="update_ticket_status",
            track=ToolTrack.ACTION,
            audience=ToolAudience.COPILOT,
            description=(
                "Propose changing the status of the ticket in the currently open chat; staff confirms it. "
                "Set value to IN_PROGRESS, WAITING_ON_CUSTOMER or RESOLVED, or NONE when the target is not stated."
            ),
            routing_examples=(
                "Chuyển phiếu sang chờ khách phản hồi",
                "Đánh dấu phiếu này đã giải quyết",
            ),
            handler=_propose_status_update,
            requires_conversation=True,
            requires_user=True,
        )
    )
    return registry


copilot_tool_registry = build_copilot_tool_registry()

