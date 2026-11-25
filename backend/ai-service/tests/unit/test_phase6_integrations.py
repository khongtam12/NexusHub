"""Unit tests for Phase 6 Auto-Discovery Integrations (SecretBox, SSRF, OpenAPI, MCP, Guard, TenantTools)."""

from __future__ import annotations

from unittest.mock import AsyncMock
from uuid import uuid4

import pytest

from app.application.conversations import tenant_tools
from app.application.conversations.widget_identity import VerifiedCustomer
from app.application.integrations.openapi_discovery import parse_openapi_spec
from app.domain.deployment import DeploymentMode, RuntimeDeploymentContext
from app.domain.external_tool_guard import (
    ClarifyToolParamsError,
    ExternalToolGuardError,
    validate_tool_arguments,
    verify_and_format_tool_output,
)
from app.domain.integrations import (
    IntegrationAuthType,
    IntegrationKind,
    OpenApiExecutionSpec,
    TenantIntegration,
    TenantTool,
    ToolIdentityPolicy,
)
from app.infrastructure.http.external_http_executor import (
    ExternalHttpError,
    resolve_and_pin_url,
)
from app.infrastructure.security.secret_box import (
    SecretBoxError,
    decrypt_secret,
    encrypt_secret,
    secret_hint,
)


def test_secret_box_round_trip_and_aad_isolation():
    master = "super-secret-master-key-for-phase-6-tests"
    token = encrypt_secret("my-tenant-bearer-token-1234567890", aad="tenant-a:int-1", master_key=master)
    assert token.startswith("v1:")
    assert "my-tenant-bearer-token" not in token
    assert decrypt_secret(token, aad="tenant-a:int-1", master_key=master) == "my-tenant-bearer-token-1234567890"
    assert secret_hint("my-tenant-bearer-token-1234567890") == "••••7890"

    with pytest.raises(SecretBoxError):
        decrypt_secret(token, aad="tenant-b:int-1", master_key=master)
    with pytest.raises(SecretBoxError):
        encrypt_secret("secret", master_key="short")


@pytest.mark.asyncio
@pytest.mark.parametrize(
    "bad_url",
    [
        "http://127.0.0.1:8099/orders/A02",
        "http://localhost:8099/openapi.json",
        "https://127.0.0.1/orders/A02",
        "https://10.0.0.5/internal",
        "https://192.168.1.10/admin",
        "https://169.254.169.254/latest/meta-data/",
        "https://user:pass@1.1.1.1/orders",
        "ftp://1.1.1.1/file",
    ],
)
async def test_ssrf_guard_blocks_private_loopback_and_non_https_in_prod(bad_url: str):
    with pytest.raises(ExternalHttpError) as exc:
        await resolve_and_pin_url(bad_url, allow_localhost_dev=False)
    assert exc.value.code in {"SSRF_BLOCKED", "INVALID_URL"}


@pytest.mark.asyncio
async def test_ssrf_guard_allows_only_localhost_when_dev_flag_enabled():
    pinned = await resolve_and_pin_url("http://127.0.0.1:8099/openapi.json", allow_localhost_dev=True)
    assert pinned.dial_url == "http://127.0.0.1:8099/openapi.json"
    assert pinned.host_header == "127.0.0.1:8099"

    # Even in dev mode, RFC1918 and cloud metadata must stay blocked!
    for forbidden in ("http://169.254.169.254/latest/meta-data/", "https://10.0.0.1/api", "https://192.168.1.1/api"):
        with pytest.raises(ExternalHttpError) as exc:
            await resolve_and_pin_url(forbidden, allow_localhost_dev=True)
        assert exc.value.code == "SSRF_BLOCKED"


def test_openapi_parser_imports_get_only_and_hides_customer_ref():
    spec = {
        "openapi": "3.0.3",
        "servers": [{"url": "https://api.shop.example.com"}],
        "paths": {
            "/orders/{orderCode}": {
                "get": {
                    "operationId": "getOrderByCode",
                    "summary": "Check order status",
                    "parameters": [
                        {"name": "orderCode", "in": "path", "required": True, "schema": {"type": "string"}},
                        {"name": "customerRef", "in": "query", "required": True, "schema": {"type": "string"}},
                    ],
                },
                "delete": {
                    "operationId": "deleteOrder",
                    "summary": "Cancel order",
                },
            },
            "/store/hours": {
                "get": {
                    "operationId": "getStoreHours",
                    "summary": "Store hours",
                    "parameters": [
                        {"name": "city", "in": "query", "required": False, "schema": {"type": "string", "enum": ["hcm", "hn"]}},
                    ],
                }
            },
        },
    }
    result = parse_openapi_spec(spec)
    assert result.resolved_base_url == "https://api.shop.example.com"
    assert len(result.tools) == 2
    assert len(result.skipped) == 1
    assert "DELETE" in result.skipped[0].reason

    order_tool = next(t for t in result.tools if t.code == "get_order_by_code")
    assert order_tool.identity_policy == ToolIdentityPolicy.VERIFIED_CUSTOMER
    assert order_tool.identity_param_name == "customerRef"
    assert "customerRef" not in order_tool.router_param_schema["properties"]
    assert "orderCode" in order_tool.router_param_schema["properties"]

    hours_tool = next(t for t in result.tools if t.code == "get_store_hours")
    assert hours_tool.identity_policy == ToolIdentityPolicy.PUBLIC_READ
    assert hours_tool.identity_param_name is None


def test_tool_guard_blocks_hallucinated_code_forbidden_identity_and_ownership_mismatch():
    tenant_id = uuid4()
    tool = TenantTool(
        tenant_id=tenant_id,
        integration_id=uuid4(),
        source_kind=IntegrationKind.OPENAPI,
        code="get_order_by_code",
        name="Order lookup",
        description="Lookup order",
        identity_policy=ToolIdentityPolicy.VERIFIED_CUSTOMER,
        identity_param_name="customerRef",
        allowed_channels=["WEB_WIDGET"],
        router_param_schema={
            "type": "object",
            "properties": {"orderCode": {"type": "string"}},
            "required": ["orderCode"],
            "additionalProperties": False,
        },
        openapi_spec=OpenApiExecutionSpec(
            path_template="/orders/{orderCode}",
            path_params=["orderCode"],
            query_params=[],
        ),
        enabled=True,
    )

    # LLM trying to pass customerRef directly is blocked
    with pytest.raises(ExternalToolGuardError) as exc:
        validate_tool_arguments(tool, {"orderCode": "A02", "customerRef": "victim"}, user_text="Đơn A02 tới đâu?")
    assert exc.value.code == "FORBIDDEN_IDENTITY_PARAM"

    # LLM hallucinating A99 when customer asked A02 triggers clarify
    with pytest.raises(ClarifyToolParamsError):
        validate_tool_arguments(tool, {"orderCode": "A99"}, user_text="Đơn A02 tới đâu?")

    # Valid code passes
    assert validate_tool_arguments(tool, {"orderCode": "A02"}, user_text="Đơn A02 tới đâu?") == {"orderCode": "A02"}

    # Ownership mismatch in response is blocked
    with pytest.raises(ExternalToolGuardError) as exc:
        verify_and_format_tool_output(
            tool,
            {"tenantId": str(tenant_id), "customerRef": "other-user", "orderCode": "A02", "status": "SHIPPED"},
            tenant_id=str(tenant_id),
            verified_customer_ref="shopper1",
            requested_params={"orderCode": "A02"},
        )
    assert exc.value.code == "OWNERSHIP_MISMATCH"

    # Wrong orderCode returned by upstream is blocked
    with pytest.raises(ExternalToolGuardError) as exc:
        verify_and_format_tool_output(
            tool,
            {"tenantId": str(tenant_id), "customerRef": "shopper1", "orderCode": "A01", "status": "SHIPPED"},
            tenant_id=str(tenant_id),
            verified_customer_ref="shopper1",
            requested_params={"orderCode": "A02"},
        )
    assert exc.value.code == "ORDER_CODE_MISMATCH"

    # Valid response formats with UTC+7 timestamp
    reply = verify_and_format_tool_output(
        tool,
        {
            "tenantId": str(tenant_id),
            "customerRef": "shopper1",
            "orderCode": "A02",
            "status": "SHIPPED",
            "updatedAt": "2026-01-01T12:00:00Z",
        },
        tenant_id=str(tenant_id),
        verified_customer_ref="shopper1",
        requested_params={"orderCode": "A02"},
    )
    assert "Đơn A02: đã gửi hàng." in reply
    assert "19:00 01/01/2026 (UTC+7)" in reply


@pytest.mark.asyncio
async def test_tenant_tools_requires_verified_customer_and_respects_channel_mode(monkeypatch):
    tenant_id = uuid4()
    int_id = uuid4()
    integration = TenantIntegration(
        id=int_id,
        tenant_id=tenant_id,
        kind=IntegrationKind.OPENAPI,
        name="Shop API",
        base_url="https://api.shop.example.com",
        auth_type=IntegrationAuthType.NONE,
        enabled=True,
    )
    private_tool = TenantTool(
        tenant_id=tenant_id,
        integration_id=int_id,
        source_kind=IntegrationKind.OPENAPI,
        code="get_order_by_code",
        name="Order",
        description="Order status",
        identity_policy=ToolIdentityPolicy.VERIFIED_CUSTOMER,
        identity_param_name="customerRef",
        allowed_channels=["WEB_WIDGET"],
        router_param_schema={"type": "object", "properties": {"orderCode": {"type": "string"}}, "required": ["orderCode"]},
        openapi_spec=OpenApiExecutionSpec(path_template="/orders/{orderCode}", path_params=["orderCode"]),
        enabled=True,
    )
    public_tool = TenantTool(
        tenant_id=tenant_id,
        integration_id=int_id,
        source_kind=IntegrationKind.OPENAPI,
        code="get_store_hours",
        name="Hours",
        description="Store hours",
        identity_policy=ToolIdentityPolicy.PUBLIC_READ,
        allowed_channels=["WEB_WIDGET", "FACEBOOK"],
        router_param_schema={"type": "object", "properties": {}},
        openapi_spec=OpenApiExecutionSpec(path_template="/store/hours"),
        enabled=True,
    )

    monkeypatch.setattr(tenant_tools.integration_store, "list_integrations", AsyncMock(return_value=[integration]))
    monkeypatch.setattr(tenant_tools.integration_store, "list_tools", AsyncMock(return_value=[private_tool, public_tool]))

    # SHADOW mode exposes zero tools
    shadow_dep = RuntimeDeploymentContext(
        tenant_id=tenant_id, bot_version_id=uuid4(), channel_type="WEB_WIDGET", channel_id="ch-1", mode=DeploymentMode.SHADOW
    )
    assert await tenant_tools.load_active_tools(tenant_id, deployment=shadow_dep, read_verified=True) == {}

    # FACEBOOK LIVE exposes public_tool only, never VERIFIED_CUSTOMER tool
    fb_dep = RuntimeDeploymentContext(
        tenant_id=tenant_id, bot_version_id=uuid4(), channel_type="FACEBOOK", channel_id="ch-fb", mode=DeploymentMode.LIVE
    )
    fb_tools = await tenant_tools.load_active_tools(tenant_id, deployment=fb_dep, read_verified=True)
    assert list(fb_tools.keys()) == ["get_store_hours"]

    # Unverified guest calling VERIFIED_CUSTOMER tool gets login_required with 0 HTTP calls
    mock_exec = AsyncMock()
    monkeypatch.setattr(tenant_tools.integration_service, "execute_discovered_tool", mock_exec)
    monkeypatch.setattr(tenant_tools, "resolve_widget_identity", AsyncMock(return_value=None))

    entry = tenant_tools.ActiveTenantTool(integration=integration, tool=private_tool)
    state, msg, is_private = await tenant_tools.lookup(
        entry,
        grant=None,
        scope=(str(tenant_id), "ch-1", "conv-1", "contact-1"),
        params={"orderCode": "A02"},
        text="Đơn A02 tới đâu?",
    )
    assert state == "login_required"
    assert is_private is False
    assert "đăng nhập" in msg.lower()
    mock_exec.assert_not_called()

    # Verified customer triggers execution with server-resolved customer_ref
    monkeypatch.setattr(
        tenant_tools,
        "resolve_widget_identity",
        AsyncMock(return_value=VerifiedCustomer(str(tenant_id), "shopper1")),
    )
    mock_exec.return_value = tenant_tools.integration_service.ToolExecutionOutcome(
        formatted_text="Đơn A02: đã gửi hàng.",
        raw_preview={},
        status_code=200,
        elapsed_ms=25,
        ownership_verified=True,
    )
    state, msg, is_private = await tenant_tools.lookup(
        entry,
        grant=("grant-id", "msg-1"),
        scope=(str(tenant_id), "ch-1", "conv-1", "contact-1"),
        params={"orderCode": "A02"},
        text="Đơn A02 tới đâu?",
    )
    assert state == "ok"
    assert is_private is True
    assert "A02" in msg
    assert mock_exec.await_args.kwargs["verified_customer_ref"] == "shopper1"


def test_router_includes_tools_without_examples_coerces_scalars_and_formats_list_with_ids():
    from app.application.pipeline import router
    from app.application.pipeline.router_validation import validate_plan
    from app.domain.context import ConversationMessage
    from app.domain.pipeline.contracts import RouterInput
    import json

    bot_id = uuid4()
    router_input = RouterInput(
        redacted_text="Xem chi tiết nhà hàng Sakura Quận 1 cho 4 người",
        open_tasks=[],
        bot_version_id=bot_id,
        router_examples=[],
        tool_tracks={"check_availability": "read"},
        tool_descriptions={"check_availability": "Kiểm tra bàn trống nhà hàng"},
        tool_param_schemas={
            "check_availability": {
                "type": "object",
                "properties": {
                    "restaurant_id": {"type": "string"},
                    "booking_pax": {"type": "integer"},
                },
                "required": ["restaurant_id", "booking_pax"],
            }
        },
        recent_messages=[
            ConversationMessage(role="USER", content="Bên mình có những nhà hàng nào?"),
            ConversationMessage(role="ASSISTANT", content="- Sakura Quận 1 (ID: BOARD_001) — address: 12 Lê Lợi"),
        ],
    )
    prompt = router._build_route_prompt(router_input, {})
    assert "check_availability [read]" in prompt
    assert "Sakura Quận 1 (ID: BOARD_001)" in prompt

    raw_plan = json.dumps(
        {
            "tasks": [
                {
                    "id": "t1",
                    "track": "read",
                    "task": "check_availability",
                    "query": "Kiểm tra bàn trống Sakura Quận 1",
                    "params": [
                        {"key": "restaurant_id", "value": "BOARD_001"},
                        {"key": "booking_pax", "value": "4"},
                    ],
                    "depends_on": [],
                }
            ],
            "signals": {"sentiment": 0.0, "urgency": "LOW"},
        }
    )
    plan = validate_plan(raw_plan, router_input)
    assert plan.tasks[0].task == "check_availability"

    tool = TenantTool(
        tenant_id=uuid4(),
        integration_id=uuid4(),
        source_kind=IntegrationKind.OPENAPI,
        code="check_availability",
        name="Check",
        description="Check",
        identity_policy=ToolIdentityPolicy.PUBLIC_READ,
        router_param_schema=router_input.tool_param_schemas["check_availability"],
        openapi_spec=OpenApiExecutionSpec(
            path_template="/restaurants/{restaurant_id}/availability/check",
            path_params=["restaurant_id"],
            query_params=["booking_pax"],
        ),
        enabled=True,
    )
    assert validate_tool_arguments(tool, {"restaurant_id": "BOARD_001", "booking_pax": "4"}) == {
        "restaurant_id": "BOARD_001",
        "booking_pax": 4,
    }

    formatted = verify_and_format_tool_output(
        tool,
        [{"id": "6d7d07a3-a1cd-4f3f-8588-9c8110876212", "name": "Sakura Quận 1", "address": "12 Lê Lợi", "amount": 500000}],
        tenant_id=str(tool.tenant_id),
    )
    assert "Sakura Quận 1" in formatted
    assert "6d7d07a3-a1cd-4f3f-8588-9c8110876212" not in formatted
    assert "amount" not in formatted

    from app.domain.external_tool_guard import extract_entity_refs, sanitize_public_payload

    sanitized = sanitize_public_payload(
        {"id": "6d7d07a3-a1cd-4f3f-8588-9c8110876212", "name": "Sakura Quận 1", "amount": 500000, "api_token": "x"}
    )
    assert "id" not in sanitized
    assert "api_token" not in sanitized
    assert sanitized["amount"] == 500000
    assert sanitized["name"] == "Sakura Quận 1"

    refs = extract_entity_refs(
        [{"id": "6d7d07a3-a1cd-4f3f-8588-9c8110876212", "name": "Sakura Quận 1", "address": "12 Lê Lợi"}]
    )
    assert refs == [{"label": "Sakura Quận 1 (12 Lê Lợi)", "id": "6d7d07a3-a1cd-4f3f-8588-9c8110876212"}]


@pytest.mark.asyncio
async def test_missing_params_generates_natural_clarify_reply_and_supports_multiturn_mention(monkeypatch):
    import json
    from app.application.pipeline import router
    from app.domain.context import ConversationMessage
    from app.domain.conversation.models import TaskStatus
    from app.domain.pipeline.contracts import OpenTask, RouterInput

    tenant_id = uuid4()
    int_id = uuid4()
    integration = TenantIntegration(
        id=int_id,
        tenant_id=tenant_id,
        kind=IntegrationKind.OPENAPI,
        name="Booking API",
        base_url="https://api.example.com",
        auth_type=IntegrationAuthType.NONE,
        enabled=True,
    )
    public_tool = TenantTool(
        tenant_id=tenant_id,
        integration_id=int_id,
        source_kind=IntegrationKind.OPENAPI,
        code="check_slots",
        name="Check availability",
        description="Kiểm tra lịch trống theo chi nhánh, ngày và số lượng",
        identity_policy=ToolIdentityPolicy.PUBLIC_READ,
        router_param_schema={
            "type": "object",
            "properties": {
                "branch_id": {"type": "string"},
                "booking_date": {"type": "string", "format": "date"},
                "party_size": {"type": "integer"},
            },
            "required": ["branch_id", "booking_date", "party_size"],
            "additionalProperties": False,
        },
        openapi_spec=OpenApiExecutionSpec(
            path_template="/branches/{branch_id}/slots",
            path_params=["branch_id"],
            query_params=["booking_date", "party_size"],
        ),
        enabled=True,
    )

    captured_prompts: list[str] = []

    async def fake_generate_draft(prompt: str, schema: dict) -> str:
        captured_prompts.append(prompt)
        return json.dumps(
            {"reply": "Bạn muốn kiểm tra lịch trống cho chi nhánh nào và vào ngày nào ạ?"},
            ensure_ascii=False,
        )

    monkeypatch.setattr(tenant_tools.llm_gateway, "generate_draft", fake_generate_draft)

    entry = tenant_tools.ActiveTenantTool(integration=integration, tool=public_tool)
    state, msg, is_private = await tenant_tools.lookup(
        entry,
        grant=None,
        scope=(str(tenant_id), "ch-1", "conv-1", "contact-1"),
        params={"party_size": "4"},
        text="Kiểm tra giúp mình còn chỗ cho 4 người không?",
        entity_refs=[{"label": "Cơ sở Quận 1", "id": "b-001"}],
    )
    assert state == "clarify"
    assert is_private is False
    assert "chi nhánh" in msg.lower()
    assert captured_prompts
    prompt_used = captured_prompts[0]
    assert '"field": "branch_id"' in prompt_used
    assert '"is_internal_id": true' in prompt_used
    assert '"field": "booking_date"' in prompt_used
    assert "Cơ sở Quận 1" in prompt_used
    assert "b-001" not in prompt_used
    assert '["party_size"]' in prompt_used

    # Router prompt exposes NEEDS_INFO open task with collected & missing params
    open_task_id = uuid4()
    router_input = RouterInput(
        redacted_text="Ngày 2026-12-01 ở Cơ sở Quận 1 nhé",
        open_tasks=[
            OpenTask(
                id=open_task_id,
                status=TaskStatus.NEEDS_INFO,
                summary="Kiểm tra lịch trống cho 4 người",
                tool_code="check_slots",
                collected_params={"party_size": "4"},
                missing_params=["branch_id", "booking_date"],
            )
        ],
        bot_version_id=uuid4(),
        router_examples=[],
        tool_tracks={"check_slots": "read"},
        tool_descriptions={"check_slots": public_tool.description},
        tool_param_schemas={"check_slots": public_tool.router_param_schema},
        entity_refs=[{"label": "Cơ sở Quận 1", "id": "b-001"}],
    )
    route_prompt = router._build_route_prompt(router_input, {})
    assert str(open_task_id) in route_prompt
    assert "tool=check_slots" in route_prompt
    assert '"party_size": "4"' in route_prompt
    assert '["branch_id", "booking_date"]' in route_prompt

    # Fallback when LLM fails stays safe and never leaks raw schema field names
    monkeypatch.setattr(
        tenant_tools.llm_gateway,
        "generate_draft",
        AsyncMock(side_effect=RuntimeError("llm down")),
    )
    state_fb, msg_fb, _ = await tenant_tools.lookup(
        entry,
        grant=None,
        scope=(str(tenant_id), "ch-1", "conv-1", "contact-1"),
        params={},
        text="Kiểm tra chỗ trống",
    )
    assert state_fb == "clarify"
    assert msg_fb == tenant_tools._CLARIFY_MSG
    assert "branch_id" not in msg_fb

    # VERIFIED_CUSTOMER multi-turn mention check accepts customer's prior USER turn, rejects ASSISTANT-only text
    private_tool = TenantTool(
        tenant_id=tenant_id,
        integration_id=int_id,
        source_kind=IntegrationKind.OPENAPI,
        code="get_order_detail",
        name="Order detail",
        description="Tra cứu chi tiết đơn hàng",
        identity_policy=ToolIdentityPolicy.VERIFIED_CUSTOMER,
        identity_param_name="customerRef",
        router_param_schema={
            "type": "object",
            "properties": {
                "orderCode": {"type": "string"},
                "section": {"type": "string", "enum": ["shipping", "items"]},
            },
            "required": ["orderCode", "section"],
            "additionalProperties": False,
        },
        openapi_spec=OpenApiExecutionSpec(
            path_template="/orders/{orderCode}",
            path_params=["orderCode"],
            query_params=["section"],
        ),
        enabled=True,
    )
    private_entry = tenant_tools.ActiveTenantTool(integration=integration, tool=private_tool)
    monkeypatch.setattr(
        tenant_tools,
        "resolve_widget_identity",
        AsyncMock(return_value=VerifiedCustomer(str(tenant_id), "shopper1")),
    )
    mock_http_exec = AsyncMock(
        return_value=tenant_tools.integration_service.ToolExecutionOutcome(
            formatted_text="Đơn ORD-77: đang giao.",
            raw_preview={},
            status_code=200,
            elapsed_ms=20,
            ownership_verified=True,
        )
    )
    # Run real execute_discovered_tool validation? Patch execute_openapi_tool instead via execute_discovered_tool spy
    # Here we verify directly via validate_tool_arguments through tenant_tools.lookup with prior USER vs ASSISTANT turns.
    monkeypatch.setattr(
        tenant_tools.integration_service,
        "execute_discovered_tool",
        AsyncMock(
            side_effect=lambda integ, tool, params, **kw: (
                validate_tool_arguments(
                    tool,
                    params,
                    user_text=kw.get("user_text"),
                    enforce_mention_check=kw.get("enforce_mention_check", True),
                ),
                mock_http_exec.return_value,
            )[1]
        ),
    )

    # Prior USER message spoke ORD-77, current turn supplies section="shipping" -> succeeds
    ok_state, ok_msg, ok_priv = await tenant_tools.lookup(
        private_entry,
        grant=("g1", "m2"),
        scope=(str(tenant_id), "ch-1", "conv-1", "contact-1"),
        params={"orderCode": "ORD-77", "section": "shipping"},
        text="xem phần giao hàng",
        recent_messages=[
            ConversationMessage(role="USER", content="Kiểm tra đơn ORD-77 giúp mình"),
            ConversationMessage(role="ASSISTANT", content="Bạn muốn xem phần vận chuyển hay sản phẩm ạ?"),
        ],
    )
    assert ok_state == "ok"
    assert ok_priv is True
    assert "ORD-77" in ok_msg

    # Order code only appeared in ASSISTANT message (never spoken by customer) -> still rejected to clarify
    bad_state, _, bad_priv = await tenant_tools.lookup(
        private_entry,
        grant=("g1", "m2"),
        scope=(str(tenant_id), "ch-1", "conv-1", "contact-1"),
        params={"orderCode": "ORD-99", "section": "shipping"},
        text="xem phần giao hàng",
        recent_messages=[
            ConversationMessage(role="ASSISTANT", content="Ví dụ mã đơn là ORD-99"),
        ],
    )
    assert bad_state == "clarify"
    assert bad_priv is False


@pytest.mark.asyncio
async def test_entity_refs_mongodb_fallback_and_parent_list_auto_resolve(monkeypatch):
    import json
    from app.domain.external_tool_guard import extract_entity_refs

    # 1. extract_entity_refs supports wrapped dict payloads like {"data": [...]}
    wrapped = extract_entity_refs({"data": [{"id": "p-1", "name": "Áo khoác gió"}]})
    assert wrapped == [{"label": "Áo khoác gió", "id": "p-1"}]

    # 2. load_entity_refs falls back to MongoDB when Redis misses / is unavailable
    recovered_refs = [{"label": "Luân Restaurant (456 Le Loi)", "id": "66e0644f-d13d-4baa-9cc4-a3e2470a805d"}]
    monkeypatch.setattr(
        tenant_tools.Redis,
        "from_url",
        staticmethod(lambda *a, **kw: (_ for _ in ()).throw(OSError("redis unavailable"))),
    )
    monkeypatch.setattr(
        tenant_tools.conversation_state_store,
        "list_recent_entity_refs",
        AsyncMock(return_value=recovered_refs),
    )
    save_spy = AsyncMock()
    monkeypatch.setattr(tenant_tools, "save_entity_refs", save_spy)
    loaded = await tenant_tools.load_entity_refs(uuid4(), "conv-durable")
    assert loaded == recovered_refs
    save_spy.assert_awaited_once()

    # 3. Auto-resolve missing *_id by calling parent GET list endpoint when entity_refs is empty
    tenant_id = uuid4()
    int_id = uuid4()
    integration = TenantIntegration(
        id=int_id,
        tenant_id=tenant_id,
        kind=IntegrationKind.OPENAPI,
        name="SoKuCom API",
        base_url="https://api.example.com",
        auth_type=IntegrationAuthType.NONE,
        enabled=True,
    )
    list_tool = TenantTool(
        tenant_id=tenant_id,
        integration_id=int_id,
        source_kind=IntegrationKind.OPENAPI,
        code="read_restaurants_get",
        name="List restaurants",
        description="Danh sách nhà hàng",
        identity_policy=ToolIdentityPolicy.PUBLIC_READ,
        router_param_schema={"type": "object", "properties": {}, "required": []},
        openapi_spec=OpenApiExecutionSpec(path_template="/restaurants", path_params=[], query_params=[]),
        enabled=True,
    )
    detail_tool = TenantTool(
        tenant_id=tenant_id,
        integration_id=int_id,
        source_kind=IntegrationKind.OPENAPI,
        code="get_restaurant_get",
        name="Get restaurant",
        description="Chi tiết nhà hàng",
        identity_policy=ToolIdentityPolicy.PUBLIC_READ,
        router_param_schema={
            "type": "object",
            "properties": {"restaurant_id": {"type": "string"}},
            "required": ["restaurant_id"],
            "additionalProperties": False,
        },
        openapi_spec=OpenApiExecutionSpec(
            path_template="/restaurants/{restaurant_id}",
            path_params=["restaurant_id"],
            query_params=[],
        ),
        enabled=True,
    )
    avail_tool = TenantTool(
        tenant_id=tenant_id,
        integration_id=int_id,
        source_kind=IntegrationKind.OPENAPI,
        code="check_availability_get",
        name="Check availability",
        description="Kiểm tra bàn trống",
        identity_policy=ToolIdentityPolicy.PUBLIC_READ,
        router_param_schema={
            "type": "object",
            "properties": {
                "restaurant_id": {"type": "string"},
                "booking_date": {"type": "string", "format": "date"},
            },
            "required": ["restaurant_id", "booking_date"],
            "additionalProperties": False,
        },
        openapi_spec=OpenApiExecutionSpec(
            path_template="/restaurants/{restaurant_id}/availability/check",
            path_params=["restaurant_id"],
            query_params=["booking_date"],
        ),
        enabled=True,
    )
    siblings = {
        list_tool.code: tenant_tools.ActiveTenantTool(integration=integration, tool=list_tool),
        detail_tool.code: tenant_tools.ActiveTenantTool(integration=integration, tool=detail_tool),
        avail_tool.code: tenant_tools.ActiveTenantTool(integration=integration, tool=avail_tool),
    }

    list_payload = [
        {"board_code": "66e0644f-d13d-4baa-9cc4-a3e2470a805d", "board_name": "Luân Restaurant", "address": "456 Le Loi"},
        {"board_code": "509906f3-8b08-42d3-9cb3-d680b10cf834", "board_name": "Luân Restaurant2", "address": "149 QL13"},
    ]
    executed_calls: list[tuple[str, dict]] = []

    async def fake_execute(integ, tool, params, **kw):
        cleaned = validate_tool_arguments(tool, params)
        executed_calls.append((tool.code, cleaned))
        if tool.code == list_tool.code:
            return tenant_tools.integration_service.ToolExecutionOutcome(
                formatted_text="list",
                raw_preview=list_payload,
                status_code=200,
                elapsed_ms=15,
                ownership_verified=False,
            )
        if tool.code == detail_tool.code:
            return tenant_tools.integration_service.ToolExecutionOutcome(
                formatted_text="Luân Restaurant - 456 Le Loi",
                raw_preview={
                    "board_code": cleaned["restaurant_id"],
                    "board_name": "Luân Restaurant" if cleaned["restaurant_id"].startswith("66e") else "Luân Restaurant2",
                    "address": "456 Le Loi, District 1, HCM",
                    "phone": "0988888888",
                    "amount": 100000,
                },
                status_code=200,
                elapsed_ms=15,
                ownership_verified=False,
            )
        raise AssertionError(f"unexpected tool {tool.code}")

    monkeypatch.setattr(tenant_tools.integration_service, "execute_discovered_tool", fake_execute)
    monkeypatch.setattr(
        tenant_tools.llm_gateway,
        "generate_draft",
        AsyncMock(return_value=json.dumps({"reply": "Chi tiết Luân Restaurant: 456 Le Loi, SĐT 0988888888"}, ensure_ascii=False)),
    )

    # Exact match "Luân Restaurant" does NOT collide with "Luân Restaurant2"
    extracted_refs: list[dict[str, str]] = []
    resolved_params: dict[str, object] = {}
    state, reply, is_priv = await tenant_tools.lookup(
        siblings[detail_tool.code],
        grant=None,
        scope=(str(tenant_id), "ch-1", "conv-1", "contact-1"),
        params={},
        text="tôi muốn xem thông tin chi tiết nhà hàng Luân Restaurant",
        entity_refs=[],
        sibling_tools=siblings,
        extracted_refs_out=extracted_refs,
        resolved_params_out=resolved_params,
    )
    assert state == "ok"
    assert is_priv is False
    assert "456 Le Loi" in reply
    assert resolved_params == {"restaurant_id": "66e0644f-d13d-4baa-9cc4-a3e2470a805d"}
    assert len(extracted_refs) == 2
    assert executed_calls == [
        (list_tool.code, {}),
        (detail_tool.code, {"restaurant_id": "66e0644f-d13d-4baa-9cc4-a3e2470a805d"}),
    ]

    # Exact match "Luân Restaurant2" picks the second UUID
    resolved_params_2: dict[str, object] = {}
    state2, _, _ = await tenant_tools.lookup(
        siblings[detail_tool.code],
        grant=None,
        scope=(str(tenant_id), "ch-1", "conv-1", "contact-1"),
        params={},
        text="xem chi tiết Luân Restaurant2",
        entity_refs=[],
        sibling_tools=siblings,
        resolved_params_out=resolved_params_2,
    )
    assert state2 == "ok"
    assert resolved_params_2 == {"restaurant_id": "509906f3-8b08-42d3-9cb3-d680b10cf834"}

    # Tool missing BOTH restaurant_id and booking_date: auto-resolves restaurant_id, then only asks for booking_date
    clarify_prompts: list[str] = []

    async def capture_clarify(prompt: str, schema: dict) -> str:
        clarify_prompts.append(prompt)
        return json.dumps({"reply": "Bạn muốn kiểm tra bàn trống vào ngày nào ạ?"}, ensure_ascii=False)

    monkeypatch.setattr(tenant_tools.llm_gateway, "generate_draft", capture_clarify)
    resolved_avail: dict[str, object] = {}
    avail_state, avail_reply, _ = await tenant_tools.lookup(
        siblings[avail_tool.code],
        grant=None,
        scope=(str(tenant_id), "ch-1", "conv-1", "contact-1"),
        params={},
        text="kiểm tra bàn trống ở Luân Restaurant",
        entity_refs=[],
        sibling_tools=siblings,
        resolved_params_out=resolved_avail,
    )
    assert avail_state == "clarify"
    assert "ngày nào" in avail_reply.lower()
    assert resolved_avail == {"restaurant_id": "66e0644f-d13d-4baa-9cc4-a3e2470a805d"}
    assert '"field": "booking_date"' in clarify_prompts[0]
    assert '"field": "restaurant_id"' not in clarify_prompts[0]


@pytest.mark.asyncio
async def test_mcp_discovery_imports_unannotated_tools_as_unverified_and_skips_explicit_writes(monkeypatch):
    from app.application.integrations import mcp_client

    async def fake_rpc(endpoint, method, params, **kw):
        if method == "initialize":
            return {"protocolVersion": "2025-03-26"}, "sess-1"
        if method == "tools/list":
            return (
                {
                    "tools": [
                        {
                            "name": "list_tracks",
                            "description": "List tracks",
                            "inputSchema": {"type": "object", "properties": {}},
                            "annotations": {"readOnlyHint": True},
                        },
                        {
                            "name": "play_my_library",
                            "description": "Play user library (no annotations)",
                            "inputSchema": {"type": "object", "properties": {"mood": {"type": "string"}}},
                        },
                        {
                            "name": "delete_playlist",
                            "description": "Delete a playlist",
                            "inputSchema": {"type": "object", "properties": {}},
                            "annotations": {"destructiveHint": True},
                        },
                        {
                            "name": "create_playlist",
                            "description": "Create a playlist",
                            "inputSchema": {"type": "object", "properties": {}},
                            "annotations": {"readOnlyHint": False},
                        },
                    ]
                },
                "sess-1",
            )
        raise AssertionError(f"unexpected rpc method {method}")

    monkeypatch.setattr(mcp_client, "_rpc_call", fake_rpc)
    discovery = await mcp_client.discover_from_mcp("https://mcp.example.com/api/mcp")
    by_code = {t.code: t for t in discovery.tools}
    assert set(by_code.keys()) == {"list_tracks", "play_my_library"}
    assert by_code["list_tracks"].read_only_verified is True
    assert by_code["play_my_library"].read_only_verified is False
    skipped_names = {s.name for s in discovery.skipped}
    assert skipped_names == {"delete_playlist", "create_playlist"}
