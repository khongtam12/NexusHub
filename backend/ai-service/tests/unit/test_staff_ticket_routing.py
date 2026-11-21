from unittest.mock import AsyncMock
from uuid import uuid4

import pytest

from app.api.contracts.knowledge_ai import CopilotSuggestRequest
from app.api.routers import knowledge_ai
from app.application.knowledge import copilot_router


@pytest.mark.parametrize("intent,tool", [
    (copilot_router.Intent.DETAILS, "get_current_conversation_ticket_details"),
    (copilot_router.Intent.UNSUPPORTED, None),
])
async def test_scoped_routing_never_generates_ticket_data(monkeypatch, intent, tool):
    monkeypatch.setattr(copilot_router, "choose", AsyncMock(return_value=intent))
    knowledge = AsyncMock()
    monkeypatch.setattr(knowledge_ai.copilot, "suggest", knowledge)
    result = await knowledge_ai.copilot_suggest_endpoint(
        CopilotSuggestRequest(query="Ai đang phụ trách phiếu này?", conversation_id=uuid4()), str(uuid4()))
    assert result.tool == tool
    knowledge.assert_not_awaited()


async def test_without_conversation_keeps_knowledge_path(monkeypatch):
    choose = AsyncMock()
    monkeypatch.setattr(copilot_router, "choose", choose)
    monkeypatch.setattr(knowledge_ai.copilot, "suggest", AsyncMock(
        return_value=knowledge_ai.copilot.CopilotSuggestion(confident=True, suggestion="Info")))
    result = await knowledge_ai.copilot_suggest_endpoint(CopilotSuggestRequest(query="Help"), str(uuid4()))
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
        CopilotSuggestRequest(query=query, conversation_id=uuid4()), str(tenant))
    choose.assert_awaited_once_with(query)
    knowledge.assert_awaited_once_with(query, tenant)
    assert result.tool is None and result.confident
    assert result.citations[0].document_id == document
