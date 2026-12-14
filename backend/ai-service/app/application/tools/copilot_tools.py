"""Staff Copilot READ/ACTION tools executed internally against backend microservices."""

from __future__ import annotations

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
    return registry


copilot_tool_registry = build_copilot_tool_registry()

