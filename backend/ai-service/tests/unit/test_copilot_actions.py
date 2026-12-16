"""Copilot ACTION intents only build proposals; the staff client performs the confirmed write."""

import json
from types import SimpleNamespace
from unittest.mock import AsyncMock
from uuid import uuid4

import httpx
import pytest

from app.api.contracts.knowledge_ai import CopilotSuggestRequest
from app.api.routers import knowledge_ai
from app.application.knowledge import copilot_context as context
from app.application.knowledge import copilot_router
from app.application.tools import copilot_tools

TENANT = uuid4()
CONVERSATION = uuid4()


def _response(status: int, body: dict | None = None) -> httpx.Response:
    return httpx.Response(status, json=body, request=httpx.Request("GET", "http://stub.invalid"))


def _ticket(**overrides) -> httpx.Response:
    body = {"id": "ticket-uuid", "number": 7, "status": "IN_PROGRESS", "priority": "NORMAL", "assigneeId": None}
    return _response(200, {**body, **overrides})


async def _suggest(monkeypatch, route: copilot_router.Route, *, conversation=CONVERSATION):
    monkeypatch.setattr(copilot_router, "choose", AsyncMock(return_value=route))
    knowledge = AsyncMock()
    monkeypatch.setattr(knowledge_ai.copilot, "suggest", knowledge)
    result = await knowledge_ai.copilot_suggest_endpoint(
        CopilotSuggestRequest(query="Nâng phiếu này lên khẩn cấp", inbox=True, conversation_id=conversation),
        x_tenant_id=str(TENANT), x_user_id="agent-1",
    )
    knowledge.assert_not_awaited()
    return result


# --- ticket priority / status -------------------------------------------------------------------

async def test_priority_change_returns_proposal_without_writing(monkeypatch):
    details = AsyncMock(return_value=_ticket())
    monkeypatch.setattr(copilot_tools.platform_gateway, "get_copilot_conversation_ticket_details", details)

    result = await _suggest(monkeypatch, copilot_router.Route(copilot_router.Intent.PRIORITY, "URGENT"))

    assert result.tool == "update_ticket_priority" and result.confident
    assert result.tool_data == {"proposal": {
        "action": "update_ticket", "ticketId": "ticket-uuid", "number": 7,
        "field": "priority", "from": "NORMAL", "to": "URGENT",
    }}
    assert "Bình thường → Khẩn cấp" in (result.suggestion or "")
    details.assert_awaited_once_with(str(TENANT), "agent-1", str(CONVERSATION))


async def test_resolving_ticket_warns_conversation_will_be_resolved(monkeypatch):
    monkeypatch.setattr(copilot_tools.platform_gateway, "get_copilot_conversation_ticket_details",
                        AsyncMock(return_value=_ticket()))
    result = await _suggest(monkeypatch, copilot_router.Route(copilot_router.Intent.STATUS, "RESOLVED"))
    assert result.tool_data["proposal"]["field"] == "status"
    assert result.tool_data["proposal"]["to"] == "RESOLVED"
    assert "đánh dấu đã giải quyết" in (result.suggestion or "")


@pytest.mark.parametrize(("intent", "value"), [
    (copilot_router.Intent.PRIORITY, None),
    (copilot_router.Intent.PRIORITY, "RESOLVED"),  # a status is not a priority
    (copilot_router.Intent.STATUS, "URGENT"),
    (copilot_router.Intent.STATUS, "SUBMITTED"),
])
async def test_missing_or_mismatched_target_asks_instead_of_guessing(monkeypatch, intent, value):
    details = AsyncMock()
    monkeypatch.setattr(copilot_tools.platform_gateway, "get_copilot_conversation_ticket_details", details)
    result = await _suggest(monkeypatch, copilot_router.Route(intent, value))
    assert not result.confident and not result.tool_data
    assert "Các lựa chọn" in (result.suggestion or "")
    details.assert_not_awaited()


async def test_same_value_needs_no_proposal(monkeypatch):
    monkeypatch.setattr(copilot_tools.platform_gateway, "get_copilot_conversation_ticket_details",
                        AsyncMock(return_value=_ticket(priority="URGENT")))
    result = await _suggest(monkeypatch, copilot_router.Route(copilot_router.Intent.PRIORITY, "URGENT"))
    assert result.confident and not result.tool_data
    assert "không cần thay đổi" in (result.suggestion or "")


@pytest.mark.parametrize(("ticket_response", "expected"), [
    (_response(204), "chưa có phiếu"),
    (_response(403), "không có quyền"),
    (_response(404), "không có quyền"),
    (_response(500), "chưa tra cứu được"),
    (_response(200, {"number": 7, "status": "IN_PROGRESS", "priority": "NORMAL"}), "chưa tra cứu được"),
])
async def test_ticket_lookup_problems_never_produce_a_proposal(monkeypatch, ticket_response, expected):
    monkeypatch.setattr(copilot_tools.platform_gateway, "get_copilot_conversation_ticket_details",
                        AsyncMock(return_value=ticket_response))
    result = await _suggest(monkeypatch, copilot_router.Route(copilot_router.Intent.PRIORITY, "HIGH"))
    assert not result.confident and not result.tool_data
    assert expected in (result.suggestion or "")


async def test_ticket_action_without_open_conversation_does_not_look_up(monkeypatch):
    details = AsyncMock()
    monkeypatch.setattr(copilot_tools.platform_gateway, "get_copilot_conversation_ticket_details", details)
    result = await _suggest(monkeypatch, copilot_router.Route(copilot_router.Intent.PRIORITY, "HIGH"),
                            conversation=None)
    assert not result.confident and not result.tool_data
    details.assert_not_awaited()


# --- router -------------------------------------------------------------------------------------

def _router_llm(monkeypatch, payload: dict):
    route = AsyncMock(return_value=json.dumps(payload))
    monkeypatch.setattr(copilot_router, "get_pipeline_dependencies",
                        lambda: SimpleNamespace(llm=SimpleNamespace(route_call=route)))
    return route


async def test_router_extracts_action_value_with_strict_schema(monkeypatch):
    route = _router_llm(monkeypatch, {"intent": "update_ticket_priority", "value": "URGENT"})
    result = await copilot_router.choose("Nâng phiếu này lên khẩn cấp")
    assert result == copilot_router.Route(copilot_router.Intent.PRIORITY, "URGENT")
    _, schema = route.await_args.args
    assert schema["required"] == ["intent", "value"] and schema["additionalProperties"] is False
    assert {"update_ticket_priority", "update_ticket_status", "add_summary_note",
            "create_ticket_from_conversation"} <= set(schema["properties"]["intent"]["enum"])
    assert "NONE" in schema["properties"]["value"]["enum"]


async def test_router_drops_none_or_unknown_value(monkeypatch):
    _router_llm(monkeypatch, {"intent": "update_ticket_status", "value": "NONE"})
    assert (await copilot_router.choose("Đổi trạng thái phiếu")).value is None


# --- summary-based proposals --------------------------------------------------------------------

def _setup_summary(monkeypatch, *, ticket: httpx.Response | None = None, items: list[dict] | None = None):
    gateway = context.platform_gateway
    monkeypatch.setattr(gateway, "get_copilot_conversation_context",
                        AsyncMock(return_value=_response(200, {"crmAllowed": False})))
    monkeypatch.setattr(gateway, "list_copilot_recent_messages", AsyncMock(return_value=_response(200, {"data": {"data": [
        {"tenant_id": str(TENANT), "conversation_id": str(CONVERSATION), "id": "m-1", "content": "Tôi muốn đổi gói",
         "is_internal": False, "direction": "INBOUND", "sender_type": "CUSTOMER"},
    ]}})))
    monkeypatch.setattr(gateway, "get_copilot_conversation_ticket_details",
                        AsyncMock(return_value=ticket if ticket is not None else _response(204)))
    monkeypatch.setattr(gateway, "get_contact", AsyncMock())
    generate = AsyncMock(return_value=SimpleNamespace(text=json.dumps({"items": items if items is not None else [
        {"section": "request", "text": "Khách muốn đổi gói dịch vụ", "refs": ["m1"]},
        {"section": "next_step", "text": "Bạn nên xác nhận gói hiện tại", "refs": ["m1"]},
    ]})))
    monkeypatch.setattr(context, "get_pipeline_dependencies",
                        lambda: SimpleNamespace(llm=SimpleNamespace(generate_draft=generate)))
    return gateway, generate


async def test_summary_note_proposal_has_text_without_source_labels(monkeypatch):
    _setup_summary(monkeypatch)
    result = await context.run("add_summary_note", TENANT, "agent-1", CONVERSATION)
    proposal = result["tool_data"]["proposal"]
    assert result["confident"] and proposal["action"] == "add_internal_note"
    assert "• Khách muốn đổi gói dịch vụ" in proposal["text"]
    assert "[Tin nhắn" not in proposal["text"]


async def test_create_ticket_proposal_prefills_title_and_description(monkeypatch):
    _setup_summary(monkeypatch)
    result = await context.run("create_ticket_from_conversation", TENANT, "agent-1", CONVERSATION)
    proposal = result["tool_data"]["proposal"]
    assert proposal["action"] == "create_ticket"
    assert proposal["title"] == "Khách muốn đổi gói dịch vụ"
    assert "Bạn nên xác nhận gói hiện tại" in proposal["description"]


async def test_create_ticket_is_refused_when_ticket_exists_without_summarizing(monkeypatch):
    _, generate = _setup_summary(monkeypatch, ticket=_ticket())
    result = await context.run("create_ticket_from_conversation", TENANT, "agent-1", CONVERSATION)
    assert not result["confident"] and "tool_data" not in result
    assert "#7" in result["suggestion"]
    generate.assert_not_awaited()


async def test_create_ticket_is_refused_when_ticket_state_is_unknown(monkeypatch):
    _, generate = _setup_summary(monkeypatch, ticket=_response(503))
    result = await context.run("create_ticket_from_conversation", TENANT, "agent-1", CONVERSATION)
    assert not result["confident"] and "tool_data" not in result
    generate.assert_not_awaited()


async def test_no_proposal_when_summary_is_not_confident(monkeypatch):
    _setup_summary(monkeypatch, items=[])
    result = await context.run("add_summary_note", TENANT, "agent-1", CONVERSATION)
    assert not result["confident"] and "tool_data" not in result


async def test_long_title_is_truncated_to_ticket_limit(monkeypatch):
    _setup_summary(monkeypatch, items=[{"section": "request", "text": "x" * 470, "refs": ["m1"]}])
    result = await context.run("create_ticket_from_conversation", TENANT, "agent-1", CONVERSATION)
    assert len(result["tool_data"]["proposal"]["title"]) <= 200


async def test_endpoint_routes_note_action_through_conversation_context(monkeypatch):
    monkeypatch.setattr(copilot_router, "choose", AsyncMock(return_value=copilot_router.Route(copilot_router.Intent.NOTE)))
    run = AsyncMock(return_value={"tool": "add_summary_note", "confident": True, "suggestion": "ok",
                                  "tool_data": {"proposal": {"action": "add_internal_note", "text": "t"}}})
    monkeypatch.setattr(knowledge_ai.copilot_context, "run", run)
    result = await knowledge_ai.copilot_suggest_endpoint(
        CopilotSuggestRequest(query="Ghi tóm tắt vào note", inbox=True, conversation_id=CONVERSATION),
        x_tenant_id=str(TENANT), x_user_id="agent-1",
    )
    run.assert_awaited_once_with("add_summary_note", TENANT, "agent-1", CONVERSATION)
    assert result.tool_data == {"proposal": {"action": "add_internal_note", "text": "t"}}
