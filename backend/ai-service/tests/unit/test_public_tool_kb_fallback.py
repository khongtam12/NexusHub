"""Unit tests for PUBLIC_READ empty-result detection and safe Knowledge Base fallback."""

from __future__ import annotations

import asyncio
from contextlib import ExitStack
import json
from types import SimpleNamespace
from unittest.mock import AsyncMock, patch
from uuid import uuid4

from app.application.conversations import pipeline_runner, tenant_tools
from app.application.conversations.models import TaskOutcome
from app.domain.channels import ChannelType
from app.domain.conversation.models import TaskStatus, Track
from app.domain.deployment import DeploymentMode, RuntimeDeploymentContext
from app.domain.integrations import (
    IntegrationKind,
    McpExecutionSpec,
    TenantIntegration,
    TenantTool,
    ToolIdentityPolicy,
)
from app.domain.pipeline.contracts import (
    CitationForAssembly,
    Coverage,
    CoverageStatus,
    GuardrailPreOutput,
    PolicyAction,
    RouteResult,
    RoutedTask,
    Signals,
    TaskResultForAssembly,
)


def _make_active_tool(*, code: str = "search_shop_policies_and_faqs", policy: ToolIdentityPolicy = ToolIdentityPolicy.PUBLIC_READ):
    tenant_id = uuid4()
    integration = TenantIntegration(
        tenant_id=tenant_id,
        kind=IntegrationKind.MCP,
        name="Shop MCP",
        mcp_endpoint="https://example.com/mcp",
        enabled=True,
    )
    tool = TenantTool(
        tenant_id=tenant_id,
        integration_id=integration.id,
        source_kind=IntegrationKind.MCP,
        code=code,
        name=code,
        description="Search shop policies and FAQs",
        identity_policy=policy,
        mcp_spec=McpExecutionSpec(mcp_tool_name=code, raw_input_schema={"type": "object", "properties": {"query": {"type": "string"}}}),
        enabled=True,
    )
    return tenant_tools.ActiveTenantTool(integration=integration, tool=tool)


def test_is_empty_public_payload_deterministic():
    assert tenant_tools._is_empty_public_payload([], []) is True
    assert tenant_tools._is_empty_public_payload({}, {}) is True
    assert tenant_tools._is_empty_public_payload({"results": [], "total": 0}, {"total": 0}) is True
    assert tenant_tools._is_empty_public_payload({"content": []}, {"content": []}) is True
    assert tenant_tools._is_empty_public_payload("No matching policies found", "No matching policies found") is True
    assert tenant_tools._is_empty_public_payload({"status": "discontinued"}, {"status": "discontinued"}) is False


def test_public_read_uses_redacted_task_intent_but_authorizes_original_utterance():
    entry = _make_active_tool(code="current_weather")
    original = "So sánh thời tiết Hà Nội và TP.HCM, email alice@example.test"
    outcome = SimpleNamespace(formatted_text="15,1°C", raw_preview={"temperature": 15.1})
    execute = AsyncMock(return_value=outcome)
    summarize = AsyncMock(return_value=(True, "Hà Nội 15,1°C"))
    with (
        patch.object(tenant_tools.integration_service, "execute_discovered_tool", new=execute),
        patch.object(tenant_tools, "save_entity_refs", new=AsyncMock()),
        patch.object(tenant_tools, "summarize_public_reply_with_status", new=summarize),
    ):
        result = asyncio.run(tenant_tools.lookup(
            entry, grant=None, scope=(str(entry.tool.tenant_id), "widget", "conv", "contact"),
            params={"query": "Hà Nội"}, text=original,
            task_query="Thời tiết Hà Nội alice@example.test",
        ))
    assert result == ("ok", "Hà Nội 15,1°C", False)
    assert execute.await_args.kwargs["user_text"] == original
    assert summarize.await_args.kwargs["question"] == "Thời tiết Hà Nội [EMAIL]"
    assert "TP.HCM" not in summarize.await_args.kwargs["question"]


def test_lookup_returns_empty_without_llm_when_payload_is_empty():
    entry = _make_active_tool(policy=ToolIdentityPolicy.PUBLIC_READ)
    outcome = SimpleNamespace(
        formatted_text="[]",
        raw_preview=[],
        status_code=200,
        elapsed_ms=50,
        ownership_verified=False,
    )
    with (
        patch.object(tenant_tools, "load_entity_refs", new=AsyncMock(return_value=[])),
        patch.object(tenant_tools, "save_entity_refs", new=AsyncMock()),
        patch.object(tenant_tools.integration_service, "execute_discovered_tool", new=AsyncMock(return_value=outcome)),
        patch.object(tenant_tools.llm_gateway, "generate_draft", new=AsyncMock()) as mock_llm,
    ):
        state, msg, is_private = asyncio.run(
            tenant_tools.lookup(
                entry,
                grant=None,
                scope=(str(entry.tool.tenant_id), "WEB_WIDGET", "conv-1", "contact-1"),
                params={"query": "Gói Scale"},
                text="Gói Scale có bao nhiêu chỗ và giá bao nhiêu?",
            )
        )
    assert state == "empty"
    assert is_private is False
    assert "chưa thấy dữ liệu" in msg.lower()
    mock_llm.assert_not_awaited()


def test_lookup_returns_empty_when_llm_marks_irrelevant_domain():
    entry = _make_active_tool(policy=ToolIdentityPolicy.PUBLIC_READ)
    outcome = SimpleNamespace(
        formatted_text="Allbirds wool runners return policy",
        raw_preview=[{"title": "Shoe Return Policy", "body": "30 days for shoes"}],
        status_code=200,
        elapsed_ms=80,
        ownership_verified=False,
    )
    llm_json = json.dumps({"has_relevant_data": False, "reply": "Hiện tại mình chưa thấy dữ liệu phù hợp."})
    with (
        patch.object(tenant_tools, "load_entity_refs", new=AsyncMock(return_value=[])),
        patch.object(tenant_tools, "save_entity_refs", new=AsyncMock()),
        patch.object(tenant_tools.integration_service, "execute_discovered_tool", new=AsyncMock(return_value=outcome)),
        patch.object(tenant_tools.llm_gateway, "generate_draft", new=AsyncMock(return_value=llm_json)),
    ):
        state, _, is_private = asyncio.run(
            tenant_tools.lookup(
                entry,
                grant=None,
                scope=(str(entry.tool.tenant_id), "WEB_WIDGET", "conv-1", "contact-1"),
                params={"query": "Gói Scale"},
                text="Gói Scale có bao nhiêu chỗ?",
            )
        )
    assert state == "empty"
    assert is_private is False


def test_lookup_keeps_ok_for_authoritative_negative_fact():
    entry = _make_active_tool(policy=ToolIdentityPolicy.PUBLIC_READ)
    outcome = SimpleNamespace(
        formatted_text="Gói Scale đã ngừng bán",
        raw_preview={"plan": "Scale", "status": "discontinued"},
        status_code=200,
        elapsed_ms=70,
        ownership_verified=False,
    )
    llm_json = json.dumps({"has_relevant_data": True, "reply": "Hiện tại gói Scale đã ngừng cung cấp."})
    with (
        patch.object(tenant_tools, "load_entity_refs", new=AsyncMock(return_value=[])),
        patch.object(tenant_tools, "save_entity_refs", new=AsyncMock()),
        patch.object(tenant_tools.integration_service, "execute_discovered_tool", new=AsyncMock(return_value=outcome)),
        patch.object(tenant_tools.llm_gateway, "generate_draft", new=AsyncMock(return_value=llm_json)),
    ):
        state, reply, is_private = asyncio.run(
            tenant_tools.lookup(
                entry,
                grant=None,
                scope=(str(entry.tool.tenant_id), "WEB_WIDGET", "conv-1", "contact-1"),
                params={"query": "Gói Scale"},
                text="Hôm nay gói Scale còn bán không?",
            )
        )
    assert state == "ok"
    assert is_private is False
    assert "ngừng cung cấp" in reply


def _run_pipeline_with_read_tool(*, tool_policy: ToolIdentityPolicy, tool_state: str, tool_msg: str, kb_done: bool):
    tenant_id = uuid4()
    bot_version = SimpleNamespace(
        id=uuid4(),
        policy_rules=[],
        handoff_rules=[],
        instructions="Be helpful",
        persona="Fin AI",
    )
    entry = _make_active_tool(policy=tool_policy)
    entry.tool.tenant_id = tenant_id
    entry.integration.tenant_id = tenant_id

    routed = RoutedTask(
        id="t1",
        task=entry.tool.code,
        query="Thong tin goi Scale",
        track=Track.READ,
        params={"query": "Scale"},
        depends_on=[],
        missing_params=[],
        confidence=0.9,
    )
    route_res = RouteResult(tasks=[routed], signals=Signals(sentiment=0.0, urgency="LOW"))
    kb_outcome = TaskOutcome(
        result=TaskResultForAssembly(
            task_id=uuid4(),
            status=TaskStatus.DONE.value if kb_done else TaskStatus.ESCALATED.value,
            result_or_hedge="Theo bảng giá LumaDesk Orbit, gói Scale có 25 chỗ và giá $199/tháng." if kb_done else "",
            citations=[CitationForAssembly(source_id=uuid4(), chunk_id=uuid4(), title="lumadesk-orbit-pricing")] if kb_done else [],
        ),
        reason=None if kb_done else "unanswerable",
        sources=[],
    )
    deployment = RuntimeDeploymentContext(
        tenant_id=tenant_id,
        bot_version_id=bot_version.id,
        channel_id="ch-1",
        channel_type=ChannelType.WEB_WIDGET,
        mode=DeploymentMode.LIVE,
    )

    async def _passthrough_traced(fn, **_kwargs):
        return await fn()

    async def _fake_assemble(inp):
        return SimpleNamespace(final_text=inp.tasks[0].result_or_hedge, attachments=[])

    mock_kb = AsyncMock(return_value=kb_outcome)
    mock_send = AsyncMock(return_value={"data": {"id": "out-1"}})
    fake_conversation = {
        "data": {
            "tenantId": str(tenant_id),
            "channelId": "ch-1",
            "contactId": "contact-1",
            "status": "BOT_HANDLED",
            "assignedAgentId": None,
        }
    }
    patches = [
        patch.object(pipeline_runner, "_traced", side_effect=_passthrough_traced),
        patch.object(pipeline_runner, "ensure_mode_ownership", new=AsyncMock(return_value=True)),
        patch.object(pipeline_runner.deployment_control, "resolve_mode", new=AsyncMock(return_value=DeploymentMode.LIVE)),
        patch.object(pipeline_runner.conversation_state_store, "update_turn", new=AsyncMock()),
        patch.object(pipeline_runner.conversation_state_store, "list_open_tasks", new=AsyncMock(return_value=[])),
        patch.object(pipeline_runner.conversation_state_store, "create_task", new=AsyncMock()),
        patch.object(pipeline_runner.conversation_state_store, "update_task", new=AsyncMock()),
        patch.object(
            pipeline_runner.guardrail_pre,
            "run",
            new=AsyncMock(return_value=GuardrailPreOutput(passed=True, redacted_text="Gói Scale bao nhiêu chỗ?", pii_flags=[])),
        ),
        patch.object(pipeline_runner.tenant_tools, "load_active_tools", new=AsyncMock(return_value={entry.tool.code: entry})),
        patch.object(pipeline_runner.tenant_tools, "load_entity_refs", new=AsyncMock(return_value=[])),
        patch.object(pipeline_runner.tenant_tools, "lookup", new=AsyncMock(return_value=(tool_state, tool_msg, tool_policy == ToolIdentityPolicy.VERIFIED_CUSTOMER))),
        patch.object(pipeline_runner.tenant_tools, "still_authorized", new=AsyncMock(return_value=True)),
        patch.object(pipeline_runner.router, "route", new=AsyncMock(return_value=route_res)),
        patch.object(pipeline_runner.router, "check_coverage", new=AsyncMock(return_value=Coverage(uncovered_spans=[], status=CoverageStatus.COMPLETE))),
        patch.object(pipeline_runner.policy, "check_pre", new=AsyncMock(return_value=SimpleNamespace(action=PolicyAction.ALLOW))),
        patch.object(pipeline_runner.policy, "check_post", new=AsyncMock(return_value=SimpleNamespace(action=PolicyAction.ALLOW))),
        patch.object(pipeline_runner.assembler, "run", side_effect=_fake_assemble),
        patch.object(pipeline_runner, "_process_info_task", new=mock_kb),
        patch.object(pipeline_runner.external_services, "get_conversation", new=AsyncMock(return_value=fake_conversation)),
        patch.object(pipeline_runner.external_services, "send_message", new=mock_send),
        patch.object(pipeline_runner, "emit_event", new=AsyncMock()),
    ]
    with ExitStack() as stack:
        for p in patches:
            stack.enter_context(p)
        asyncio.run(
            pipeline_runner.run_pipeline(
                turn_id=uuid4(),
                tenant_id=tenant_id,
                bot_version=bot_version,
                conversation_id="conv-1",
                contact_id="contact-1",
                turn_raw_text="Gói Scale bao nhiêu chỗ?",
                deployment=deployment,
                inbound_message_id="msg-1",
            )
        )
    return mock_kb, mock_send


def test_pipeline_keeps_safe_message_when_public_tool_empty_and_kb_unanswerable():
    mock_kb, mock_send = _run_pipeline_with_read_tool(
        tool_policy=ToolIdentityPolicy.PUBLIC_READ,
        tool_state="empty",
        tool_msg="Hiện tại mình chưa thấy dữ liệu phù hợp cho yêu cầu này.",
        kb_done=False,
    )
    mock_kb.assert_awaited_once()
    mock_send.assert_awaited_once()
    sent_text = mock_send.await_args.args[0]["content"]
    assert "chưa thấy dữ liệu" in sent_text.lower()


def test_pipeline_falls_back_to_kb_on_public_read_empty():
    mock_kb, mock_send = _run_pipeline_with_read_tool(
        tool_policy=ToolIdentityPolicy.PUBLIC_READ,
        tool_state="empty",
        tool_msg="Hiện tại mình chưa thấy dữ liệu phù hợp cho yêu cầu này.",
        kb_done=True,
    )
    mock_kb.assert_awaited_once()
    mock_send.assert_awaited_once()
    sent_text = mock_send.await_args.args[0]["content"]
    assert "25 chỗ" in sent_text


def test_pipeline_never_falls_back_to_kb_for_verified_customer_tool():
    mock_kb, _ = _run_pipeline_with_read_tool(
        tool_policy=ToolIdentityPolicy.VERIFIED_CUSTOMER,
        tool_state="empty",
        tool_msg="Mình chưa tra cứu được thông tin này lúc này.",
        kb_done=True,
    )
    mock_kb.assert_not_awaited()


def test_pipeline_never_falls_back_to_kb_when_public_tool_returns_ok():
    mock_kb, mock_send = _run_pipeline_with_read_tool(
        tool_policy=ToolIdentityPolicy.PUBLIC_READ,
        tool_state="ok",
        tool_msg="Gói Scale đã ngừng bán.",
        kb_done=True,
    )
    mock_kb.assert_not_awaited()
    sent_text = mock_send.await_args.args[0]["content"]
    assert "ngừng bán" in sent_text
