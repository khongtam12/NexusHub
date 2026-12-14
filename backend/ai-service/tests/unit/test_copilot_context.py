import json
from types import SimpleNamespace
from unittest.mock import AsyncMock
from uuid import uuid4

import httpx
import pytest

from app.application.knowledge import copilot, copilot_context as context


TENANT = uuid4()
CONVERSATION = uuid4()


def response(status, body=None):
    return httpx.Response(status, json=body, request=httpx.Request("GET", "http://stub.invalid"))


def row(mid, text, *, internal=False, direction="INBOUND", sender="CUSTOMER"):
    return {"tenant_id": str(TENANT), "conversation_id": str(CONVERSATION), "id": mid,
            "content": text, "is_internal": internal, "direction": direction, "sender_type": sender}


def setup(monkeypatch, *, meta=None, rows=None, ticket=None):
    gateway = context.platform_gateway
    monkeypatch.setattr(gateway, "get_copilot_conversation_context", AsyncMock(return_value=meta if meta is not None else response(200, {"crmAllowed": False})))
    monkeypatch.setattr(gateway, "list_copilot_recent_messages", AsyncMock(return_value=response(200, {"data": {"data": rows if rows is not None else [row("a", "Hỏi báo giá")]}})))
    monkeypatch.setattr(gateway, "get_copilot_conversation_ticket_details", AsyncMock(return_value=ticket if ticket is not None else response(204)))
    monkeypatch.setattr(gateway, "get_contact", AsyncMock())
    generate = AsyncMock(return_value=SimpleNamespace(text=json.dumps({"items": [
        {"section": "request", "text": "Hỏi báo giá", "refs": ["m1"]},
        {"section": "next_step", "text": "Không được đưa vào kết quả", "refs": ["invented"]},
    ]})))
    monkeypatch.setattr(context, "get_pipeline_dependencies", lambda: SimpleNamespace(llm=SimpleNamespace(generate_draft=generate)))
    return gateway, generate


@pytest.mark.asyncio
@pytest.mark.parametrize("status", [403, 404, 503])
async def test_denial_and_unavailable_fail_closed_before_context_reads(monkeypatch, status):
    gateway, generate = setup(monkeypatch, meta=response(status))
    with pytest.raises(context.ConversationDenied if status in (403, 404) else context.ContextUnavailable):
        await context.run("summarize_conversation", TENANT, "agent", CONVERSATION)
    gateway.list_copilot_recent_messages.assert_not_called()
    gateway.get_contact.assert_not_called()
    gateway.get_copilot_conversation_ticket_details.assert_not_called()
    generate.assert_not_called()


@pytest.mark.asyncio
async def test_rejects_mismatched_message_scope(monkeypatch):
    gateway, generate = setup(monkeypatch, rows=[{**row("a", "wrong tenant"), "tenant_id": str(uuid4())}])
    with pytest.raises(context.ContextUnavailable):
        await context.run("summarize_conversation", TENANT, "agent", CONVERSATION)
    gateway.get_contact.assert_not_called()
    generate.assert_not_called()


@pytest.mark.asyncio
async def test_summary_succeeds_without_crm_and_filters_unrecognized_references(monkeypatch):
    gateway, generate = setup(monkeypatch, ticket=response(403))
    result = await context.run("summarize_conversation", TENANT, "agent", CONVERSATION)
    gateway.get_contact.assert_not_called()
    gateway.list_copilot_recent_messages.assert_awaited_once_with(str(TENANT), "agent", str(CONVERSATION))
    assert result["confident"] is True
    assert result["unavailable_sources"] == ["crm", "ticket"]
    assert result["conversation_sources"] == [{"kind": "message", "id": "a", "label": "Tin nhắn 1"}]
    assert "Không được đưa vào kết quả" not in result["suggestion"]
    prompt = json.loads(generate.await_args.args[0])
    assert prompt["crm"] is None


@pytest.mark.asyncio
async def test_missing_info_uses_crm_presence_only_and_current_ticket(monkeypatch):
    contact_id = str(uuid4())
    gateway, generate = setup(monkeypatch, meta=response(200, {"crmAllowed": True, "contactId": contact_id}),
                              ticket=response(200, {"number": 123, "status": "SUBMITTED", "priority": "NORMAL"}))
    gateway.get_contact.return_value = {"id": contact_id, "email": "person@example.invalid", "companyId": "company", "phone": None}
    generate.return_value = SimpleNamespace(text='{"items":[{"section":"missing","text":"Thiếu số điện thoại","refs":["m1","crm","ticket"]}]}')
    result = await context.run("missing_info_check", TENANT, "agent", CONVERSATION)
    prompt = json.loads(generate.await_args.args[0])
    assert prompt["crm"] == {"has_email": True, "has_phone": False, "has_linked_company": True}
    assert "person@example.invalid" not in generate.await_args.args[0]
    assert result["unavailable_sources"] == []
    assert [item["kind"] for item in result["conversation_sources"]] == ["message", "crm", "ticket"]


@pytest.mark.asyncio
async def test_draft_never_loads_crm_or_ticket_and_excludes_internal_messages(monkeypatch):
    gateway, generate = setup(monkeypatch, meta=response(200, {"crmAllowed": True, "contactId": str(uuid4())}), rows=[
        row("earlier", "Xin chào"),
        row("internal-marked", "private-marked", internal=True, direction="OUTBOUND", sender="AGENT"),
        row("internal-direction", "private-direction", direction="INTERNAL", sender="AGENT"),
        row("latest", "Xin giá, email person@example.invalid"),
    ])
    draft = AsyncMock(return_value=copilot.CopilotSuggestion(confident=True, suggestion="Cảm ơn bạn đã liên hệ."))
    draft = AsyncMock(return_value=copilot.CopilotSuggestion(
        confident=True,
        suggestion="Cảm ơn bạn đã liên hệ.",
        citations=[copilot.CopilotCitation(chunk_id=uuid4(), document_id=uuid4())],
    ))
    monkeypatch.setattr(copilot, "suggest", draft)
    result = await context.run("draft_reply", TENANT, "agent", CONVERSATION)
    from app.api.contracts.knowledge_ai import CopilotSuggestResponse
    validated = CopilotSuggestResponse.model_validate(result)
    assert len(validated.citations) == 1
    gateway.get_contact.assert_not_called()
    gateway.get_copilot_conversation_ticket_details.assert_not_called()
    generate.assert_not_called()
    assert draft.await_args.args[0] == "Xin giá, email [EMAIL]"
    assert draft.await_args.kwargs["customer_draft"] is True
    assert [m.content for m in draft.await_args.kwargs["recent_messages"]] == ["Xin chào"]
    assert result["confident"] is True


@pytest.mark.asyncio
async def test_customer_draft_enforces_fin_audience_and_public_visibility(monkeypatch):
    from app.domain.channels import KnowledgeAudience
    from app.domain.knowledge.access import KnowledgeScope

    run_mock = AsyncMock(return_value=SimpleNamespace(chunks=[]))
    monkeypatch.setattr(copilot.retrieval, "run", run_mock)
    await copilot.suggest("Chính sách hoàn tiền?", TENANT, customer_draft=True)
    req = run_mock.await_args.args[0]
    assert req.audience == KnowledgeAudience.FIN
    assert req.visibility_allowed == KnowledgeScope.CUSTOMER_FIN.visibility
