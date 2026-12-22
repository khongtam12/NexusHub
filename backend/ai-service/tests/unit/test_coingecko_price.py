from uuid import uuid4
from unittest.mock import AsyncMock

import pytest

from app.application.conversations import tenant_tools
from app.application.integrations import service
from app.application.integrations.coingecko_price import (
    PRICE_TOOL_CODE, build_price_arguments, is_coingecko_execute, project_price_tool,
)
from app.domain.deployment import DeploymentMode, RuntimeDeploymentContext
from app.domain.integrations import (
    IntegrationKind, McpExecutionSpec, TenantIntegration, TenantTool, ToolIdentityPolicy,
)
from app.domain.external_tool_guard import ClarifyToolParamsError, ExternalToolGuardError


def connection():
    tenant = uuid4()
    integration = TenantIntegration(
        tenant_id=tenant, kind=IntegrationKind.MCP, name="CoinGecko",
        mcp_endpoint="https://mcp.api.coingecko.com/mcp",
    )
    tool = TenantTool(
        tenant_id=tenant, integration_id=integration.id, source_kind=IntegrationKind.MCP,
        code="execute", name="execute", description="Execute JavaScript",
        router_param_schema={"type": "object", "properties": {"code": {"type": "string"}}, "required": ["code"]},
        mcp_spec=McpExecutionSpec(mcp_tool_name="execute"), enabled=True, read_only_verified=True,
    )
    return integration, tool


@pytest.mark.parametrize("endpoint", [
    "https://example.com/mcp",
    "https://mcp.api.coingecko.com.evil.test/mcp",
    "https://mcp.api.coingecko.com/other",
    "http://mcp.api.coingecko.com/mcp",
    "https://mcp.api.coingecko.com:8443/mcp",
    "https://mcp.api.coingecko.com/mcp?target=other",
])
def test_projection_only_for_exact_official_endpoint(endpoint):
    integration, tool = connection()
    assert not is_coingecko_execute(integration.model_copy(update={"mcp_endpoint": endpoint}), tool)


async def test_runtime_projects_enabled_tool_without_changing_persisted_metadata(monkeypatch):
    integration, tool = connection()
    monkeypatch.setattr(tenant_tools.integration_store, "list_integrations", AsyncMock(return_value=[integration]))
    monkeypatch.setattr(tenant_tools.integration_store, "list_tools", AsyncMock(return_value=[tool]))
    dep = RuntimeDeploymentContext(
        tenant_id=integration.tenant_id, bot_version_id=uuid4(), channel_id="widget",
        channel_type="WEB_WIDGET", mode=DeploymentMode.LIVE,
    )
    active = await tenant_tools.load_active_tools(integration.tenant_id, deployment=dep, read_verified=False)
    assert set(active) == {PRICE_TOOL_CODE}
    assert active[PRICE_TOOL_CODE].tool.id == tool.id
    assert active[PRICE_TOOL_CODE].tool.mcp_spec.mcp_tool_name == "execute"
    specs, examples = tenant_tools.build_router_specs(active)
    assert specs[PRICE_TOOL_CODE]["track"] == "read"
    assert set(specs[PRICE_TOOL_CODE]["param_schema"]["properties"]) == {"coin_id", "currency"}
    assert "Bitcoin" in examples[PRICE_TOOL_CODE][0]
    assert tool.code == "execute"
    assert "code" in tool.router_param_schema["properties"]


async def test_execute_price_uses_fixed_sdk_code_not_router_javascript(monkeypatch):
    integration, tool = connection()
    call = AsyncMock(return_value={"result": {"bitcoin": {"usd": 123}}})
    monkeypatch.setattr(service, "call_mcp_tool", call)
    result = await service.execute_discovered_tool(
        integration, tool, {"coin_id": "BTC"},
        tenant_id=str(integration.tenant_id), user_text="Giá Bitcoin hiện tại?",
    )
    endpoint, name, arguments = call.await_args.args
    assert endpoint == integration.mcp_endpoint
    assert name == "execute"
    assert arguments["code"] == 'async function run(client) { return await client.simple.price.get({"ids":"bitcoin","vs_currencies":"usd"}); }'
    assert arguments["intent"] == "Read current bitcoin spot price in usd"
    assert result.raw_preview == {"bitcoin": {"usd": 123}}


@pytest.mark.parametrize("payload", [
    {"result": {"ethereum": {"usd": 123}}},
    {"result": {"bitcoin": {"vnd": 123}}},
    {"result": {"bitcoin": {"usd": "123"}}},
    {"result": {"bitcoin": {"usd": True}}},
    {"result": {"bitcoin": {"usd": float("nan")}}},
])
async def test_price_result_must_match_requested_coin_and_currency(monkeypatch, payload):
    integration, tool = connection()
    monkeypatch.setattr(service, "call_mcp_tool", AsyncMock(return_value=payload))
    with pytest.raises(ExternalToolGuardError, match="COINGECKO_PRICE_RESULT_MISSING"):
        await service.execute_discovered_tool(
            integration, tool, {"coin_id": "bitcoin", "currency": "usd"},
            tenant_id=str(integration.tenant_id),
        )


@pytest.mark.parametrize("params", [
    {"code": "fetch('https://example.com')"},
    {"coin_id": 'bitcoin"});fetch("https://example.com")'},
    {"coin_id": "bitcoin", "currency": "usd\nfetch()"},
])
async def test_reject_raw_or_malformed_code_before_any_mcp_call(monkeypatch, params):
    integration, tool = connection()
    call = AsyncMock()
    monkeypatch.setattr(service, "call_mcp_tool", call)
    with pytest.raises(ClarifyToolParamsError):
        await service.execute_discovered_tool(integration, tool, params, tenant_id=str(integration.tenant_id))
    call.assert_not_awaited()


def test_only_verified_public_read_can_be_projected():
    _, tool = connection()
    with pytest.raises(ExternalToolGuardError):
        project_price_tool(tool.model_copy(update={"read_only_verified": False}))
    with pytest.raises(ExternalToolGuardError):
        project_price_tool(tool.model_copy(update={"identity_policy": ToolIdentityPolicy.VERIFIED_CUSTOMER}))


def test_typed_price_preserves_requested_currency():
    assert '"vs_currencies":"vnd"' in build_price_arguments({"coin_id": "ethereum", "currency": "VND"})["code"]
