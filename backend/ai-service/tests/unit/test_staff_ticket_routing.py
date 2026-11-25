from unittest.mock import AsyncMock
from uuid import uuid4
import asyncio

import httpx
import pytest

from app.api.contracts.knowledge_ai import CopilotSuggestRequest
from app.api.routers import knowledge_ai
from app.application.knowledge import copilot_router
from app.application.tools import copilot_tools
from app.infrastructure.llm.errors import LLMProviderUnavailable


def _json_response(status_code: int, payload: dict | None = None) -> httpx.Response:
    req = httpx.Request("GET", "http://conversation-service/test")
    if payload is None:
        return httpx.Response(status_code, request=req)
    return httpx.Response(status_code, json=payload, request=req)


async def test_backend_executes_ticket_details_tool_internally(monkeypatch):
    monkeypatch.setattr(copilot_router, "choose", AsyncMock(return_value=copilot_router.Intent.DETAILS))
    knowledge = AsyncMock()
    monkeypatch.setattr(knowledge_ai.copilot, "suggest", knowledge)
    get_details = AsyncMock(return_value=_json_response(200, {
        "number": 42, "status": "IN_PROGRESS", "priority": "HIGH", "assigneeId": "agent-1",
    }))
    monkeypatch.setattr(copilot_tools.platform_gateway, "get_copilot_conversation_ticket_details", get_details)

    tenant_id, conv_id = str(uuid4()), uuid4()
    result = await knowledge_ai.copilot_suggest_endpoint(
        CopilotSuggestRequest(query="Ai đang phụ trách phiếu này?", conversation_id=conv_id),
        x_tenant_id=tenant_id,
        x_user_id="user-1",
    )
    assert result.tool == "get_current_conversation_ticket_details"
    assert result.confident is True
    assert "#42" in (result.suggestion or "")
    assert "Đang xử lý" in (result.suggestion or "")
    assert "Cao" in (result.suggestion or "")
    assert result.tool_data and result.tool_data["assigneeId"] == "agent-1"
    get_details.assert_awaited_once_with(tenant_id, "user-1", str(conv_id))
    knowledge.assert_not_awaited()


async def test_backend_executes_my_assigned_tickets_tool_internally(monkeypatch):
    monkeypatch.setattr(copilot_router, "choose", AsyncMock(return_value=copilot_router.Intent.MINE))
    knowledge = AsyncMock()
    monkeypatch.setattr(knowledge_ai.copilot, "suggest", knowledge)
    list_mine = AsyncMock(return_value=_json_response(200, {"totalCount": 0, "items": []}))
    monkeypatch.setattr(copilot_tools.platform_gateway, "list_copilot_my_assigned_tickets", list_mine)

    tenant_id = str(uuid4())
    result = await knowledge_ai.copilot_suggest_endpoint(
        CopilotSuggestRequest(query="Tôi đang phụ trách những phiếu nào?", inbox=True),
        x_tenant_id=tenant_id,
        x_user_id="user-1",
    )
    assert result.tool == "list_my_assigned_tickets"
    assert result.confident is True
    assert "không có phiếu chưa hoàn tất" in (result.suggestion or "")
    list_mine.assert_awaited_once_with(tenant_id, "user-1")
    knowledge.assert_not_awaited()


@pytest.mark.parametrize("payload", [{}, {"totalCount": "0", "items": []}, {"totalCount": 1, "items": []}])
async def test_invalid_ticket_list_is_not_an_empty_inbox(monkeypatch, payload):
    monkeypatch.setattr(copilot_router, "choose", AsyncMock(return_value=copilot_router.Intent.MINE))
    monkeypatch.setattr(copilot_tools.platform_gateway, "list_copilot_my_assigned_tickets",
                        AsyncMock(return_value=_json_response(200, payload)))
    result = await knowledge_ai.copilot_suggest_endpoint(
        CopilotSuggestRequest(query="Các phiếu của tôi?", inbox=True),
        x_tenant_id=str(uuid4()), x_user_id="user-1")
    assert not result.confident and not result.tool_data


async def test_backend_handles_403_permission_denied_for_my_assigned_tickets(monkeypatch):
    monkeypatch.setattr(copilot_router, "choose", AsyncMock(return_value=copilot_router.Intent.MINE))
    monkeypatch.setattr(
        copilot_tools.platform_gateway,
        "list_copilot_my_assigned_tickets",
        AsyncMock(return_value=_json_response(403)),
    )
    result = await knowledge_ai.copilot_suggest_endpoint(
        CopilotSuggestRequest(query="Các phiếu của tôi?", inbox=True),
        x_tenant_id=str(uuid4()),
        x_user_id="user-1",
    )
    assert result.tool == "list_my_assigned_tickets"
    assert result.confident is False
    assert "không có quyền" in (result.suggestion or "")


async def test_details_tool_without_open_conversation_prompts_user(monkeypatch):
    monkeypatch.setattr(copilot_router, "choose", AsyncMock(return_value=copilot_router.Intent.DETAILS))
    result = await knowledge_ai.copilot_suggest_endpoint(
        CopilotSuggestRequest(query="Phiếu này ưu tiên mức nào?", inbox=True),
        x_tenant_id=str(uuid4()),
        x_user_id="user-1",
    )
    assert result.tool == "get_current_conversation_ticket_details"
    assert result.confident is False
    assert "mở cuộc trò chuyện" in (result.suggestion or "")


async def test_unsupported_intent_returns_guidance_without_knowledge(monkeypatch):
    monkeypatch.setattr(copilot_router, "choose", AsyncMock(return_value=copilot_router.Intent.UNSUPPORTED))
    knowledge = AsyncMock()
    monkeypatch.setattr(knowledge_ai.copilot, "suggest", knowledge)
    result = await knowledge_ai.copilot_suggest_endpoint(
        CopilotSuggestRequest(query="An đang phụ trách phiếu nào?", inbox=True),
        x_tenant_id=str(uuid4()),
        x_user_id="user-1",
    )
    assert result.tool is None and not result.confident
    knowledge.assert_not_awaited()


async def test_without_conversation_or_inbox_keeps_knowledge_path(monkeypatch):
    choose = AsyncMock()
    monkeypatch.setattr(copilot_router, "choose", choose)
    monkeypatch.setattr(knowledge_ai.copilot, "suggest", AsyncMock(
        return_value=knowledge_ai.copilot.CopilotSuggestion(confident=True, suggestion="Info")))
    result = await knowledge_ai.copilot_suggest_endpoint(
        CopilotSuggestRequest(query="Help"),
        x_tenant_id=str(uuid4()),
        x_user_id="user-1",
    )
    assert result.suggestion == "Info" and result.tool is None
    choose.assert_not_awaited()


async def test_inbox_knowledge_question_preserves_citations_without_ticket_tool(monkeypatch):
    tenant, chunk, document = uuid4(), uuid4(), uuid4()
    query = "Mức ưu tiên cao nghĩa là gì?"
    choose = AsyncMock(return_value=copilot_router.Intent.INFO)
    knowledge = AsyncMock(return_value=knowledge_ai.copilot.CopilotSuggestion(
        confident=True, suggestion="Hướng dẫn từ tài liệu",
        citations=[{"chunk_id": chunk, "document_id": document}]))
    monkeypatch.setattr(copilot_router, "choose", choose)
    monkeypatch.setattr(knowledge_ai.copilot, "suggest", knowledge)
    result = await knowledge_ai.copilot_suggest_endpoint(
        CopilotSuggestRequest(query=query, conversation_id=uuid4()),
        x_tenant_id=str(tenant),
        x_user_id="user-1",
    )
    choose.assert_awaited_once_with(query)
    knowledge.assert_awaited_once_with(query, tenant)
    assert result.tool is None and result.confident
    assert result.citations[0].document_id == document


@pytest.mark.parametrize("query", [
    "Tôi đang phụ trách những phiếu nào?",
    "Hiện tôi đang phụ trách những phiếu nào?",
    "Tôi đang chịu trách nhiệm những phiếu nào",
    "tôi đang đảm nhận nhưng phiếu nào",
    "Các phiếu tôi đang phụ trách",
    "Danh sách phiếu được giao cho tôi",
])
async def test_fast_path_routes_clear_my_assigned_ticket_queries_without_llm(monkeypatch, query):
    route_call = AsyncMock(side_effect=AssertionError("LLM should not be called on fast path"))
    monkeypatch.setattr(
        copilot_router,
        "get_pipeline_dependencies",
        lambda: type("D", (), {"llm": type("L", (), {"route_call": route_call})()})(),
    )
    assert await copilot_router.choose(query) == copilot_router.Intent.MINE
    route_call.assert_not_awaited()


@pytest.mark.parametrize("query", [
    "Phiếu này ai phụ trách?",
    "An đang phụ trách phiếu nào?",
    "Tôi đang phụ trách những phiếu nào và đóng phiếu #12",
    "Lịch sử các phiếu đã đóng của tôi",
    "Mức ưu tiên cao nghĩa là gì?",
])
async def test_fast_path_defers_ambiguous_or_other_queries_to_llm(monkeypatch, query):
    route_call = AsyncMock(return_value='{"intent":"unsupported"}')
    monkeypatch.setattr(
        copilot_router,
        "get_pipeline_dependencies",
        lambda: type("D", (), {"llm": type("L", (), {"route_call": route_call})()})(),
    )
    assert await copilot_router.choose(query) == copilot_router.Intent.UNSUPPORTED
    route_call.assert_awaited_once()


@pytest.mark.parametrize("exc", [asyncio.TimeoutError(), LLMProviderUnavailable("router")])
async def test_router_unavailable_or_timeout_returns_clear_message(monkeypatch, exc):
    monkeypatch.setattr(copilot_router, "choose", AsyncMock(side_effect=exc))
    result = await knowledge_ai.copilot_suggest_endpoint(
        CopilotSuggestRequest(query="Phiếu này ưu tiên mức nào?", conversation_id=uuid4()),
        x_tenant_id=str(uuid4()),
        x_user_id="user-1",
    )
    assert result.tool is None and not result.confident
    assert "phản hồi chậm" in (result.suggestion or "")
