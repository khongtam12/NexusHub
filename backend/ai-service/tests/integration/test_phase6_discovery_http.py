"""Integration tests for Phase 6 OpenAPI & MCP auto-discovery and live execution against sandbox."""

from __future__ import annotations

import socket
import threading
import time
from uuid import uuid4

import pytest
import uvicorn

from app.application.integrations import service as integration_service
from app.application.integrations.mcp_client import discover_from_mcp
from app.application.integrations.openapi_discovery import discover_from_openapi
from app.config.settings import settings
from app.domain.external_tool_guard import ExternalToolGuardError
from app.domain.integrations import (
    IntegrationAuthType,
    IntegrationKind,
    TenantIntegration,
    TenantTool,
    ToolIdentityPolicy,
)
from app.infrastructure.http.external_http_executor import ExternalHttpError
from sandbox.order_api import create_app

KEY_A = "sandbox-key-tenant-a-0123456789abcdef"
KEY_B = "sandbox-key-tenant-b-fedcba9876543210"
TENANT_A = str(uuid4())
TENANT_B = str(uuid4())


@pytest.fixture(scope="module")
def sandbox_base_url():
    sock = socket.socket()
    sock.bind(("127.0.0.1", 0))
    port = sock.getsockname()[1]
    sock.close()

    app = create_app(KEY_A, KEY_B, tenant_a_id=TENANT_A, tenant_b_id=TENANT_B)
    server = uvicorn.Server(uvicorn.Config(app, host="127.0.0.1", port=port, log_level="error"))
    thread = threading.Thread(target=server.run, daemon=True)
    thread.start()
    deadline = time.time() + 5.0
    while not server.started and time.time() < deadline:
        time.sleep(0.05)
    assert server.started
    yield f"http://127.0.0.1:{port}"
    server.should_exit = True
    thread.join(timeout=5)


@pytest.mark.asyncio
async def test_openapi_end_to_end_discovery_and_execution(sandbox_base_url: str, monkeypatch):
    monkeypatch.setattr(settings, "integration_allow_localhost_dev", True)
    monkeypatch.setattr(settings.integration_master_key, "_secret_value", "phase6-integration-master-key-123456")

    discovery = await discover_from_openapi(
        spec_url=f"{sandbox_base_url}/openapi.json",
        base_url=sandbox_base_url,
    )
    codes = {t.code for t in discovery.tools}
    assert {"get_latest_order", "get_order_by_code", "get_store_hours"}.issubset(codes)

    int_a = TenantIntegration(
        tenant_id=uuid4() if False else TENANT_A,
        kind=IntegrationKind.OPENAPI,
        name="Sandbox OpenAPI",
        base_url=sandbox_base_url,
        spec_url=f"{sandbox_base_url}/openapi.json",
        enabled=True,
    )
    int_a = integration_service.apply_secret_update(
        int_a,
        auth_type=IntegrationAuthType.BEARER,
        auth_header_name="Authorization",
        secret_value=KEY_A,
    )

    order_draft = next(t for t in discovery.tools if t.code == "get_order_by_code")
    order_tool = TenantTool(
        tenant_id=int_a.tenant_id,
        integration_id=int_a.id,
        source_kind=IntegrationKind.OPENAPI,
        **order_draft.model_dump(),
        enabled=True,
    )
    outcome = await integration_service.execute_discovered_tool(
        int_a,
        order_tool,
        {"orderCode": "A02"},
        tenant_id=TENANT_A,
        verified_customer_ref="shopper1",
        user_text="Đơn A02 tới đâu rồi?",
    )
    assert outcome.status_code == 200
    assert outcome.ownership_verified is True
    assert "Đơn A02: đã gửi hàng." in outcome.formatted_text
    assert "19:00 01/01/2026 (UTC+7)" in outcome.formatted_text

    # Cross-tenant credential mismatch triggers OWNERSHIP_MISMATCH
    with pytest.raises(ExternalToolGuardError) as exc:
        await integration_service.execute_discovered_tool(
            int_a,
            order_tool,
            {"orderCode": "A02"},
            tenant_id=TENANT_B,
            verified_customer_ref="shopper1",
            user_text="Đơn A02 tới đâu?",
        )
    assert exc.value.code == "OWNERSHIP_MISMATCH"

    # Public tool executes without customerRef
    hours_draft = next(t for t in discovery.tools if t.code == "get_store_hours")
    hours_tool = TenantTool(
        tenant_id=int_a.tenant_id,
        integration_id=int_a.id,
        source_kind=IntegrationKind.OPENAPI,
        **hours_draft.model_dump(),
        enabled=True,
    )
    hours_out = await integration_service.execute_discovered_tool(
        int_a,
        hours_tool,
        {"city": "hcm"},
        tenant_id=TENANT_A,
        verified_customer_ref=None,
    )
    assert hours_out.ownership_verified is False
    assert "08:30 - 21:30" in hours_out.formatted_text


@pytest.mark.asyncio
async def test_mcp_end_to_end_discovery_filters_writes_and_executes_read(sandbox_base_url: str, monkeypatch):
    monkeypatch.setattr(settings, "integration_allow_localhost_dev", True)
    monkeypatch.setattr(settings.integration_master_key, "_secret_value", "phase6-integration-master-key-123456")

    endpoint = f"{sandbox_base_url}/mcp"
    discovery = await discover_from_mcp(
        endpoint,
        headers={"Authorization": f"Bearer {KEY_B}"},
    )
    codes = {t.code for t in discovery.tools}
    assert codes == {"mcp_get_order_status", "mcp_get_store_hours"}
    assert any(s.name == "mcp_cancel_order" for s in discovery.skipped)

    order_draft = next(t for t in discovery.tools if t.code == "mcp_get_order_status")
    assert order_draft.identity_policy == ToolIdentityPolicy.VERIFIED_CUSTOMER
    assert order_draft.identity_param_name == "customerRef"
    assert "customerRef" not in order_draft.router_param_schema["properties"]

    int_b = TenantIntegration(
        tenant_id=TENANT_B,
        kind=IntegrationKind.MCP,
        name="Sandbox MCP",
        mcp_endpoint=endpoint,
        enabled=True,
    )
    int_b = integration_service.apply_secret_update(
        int_b,
        auth_type=IntegrationAuthType.BEARER,
        auth_header_name="Authorization",
        secret_value=KEY_B,
    )
    mcp_tool = TenantTool(
        tenant_id=int_b.tenant_id,
        integration_id=int_b.id,
        source_kind=IntegrationKind.MCP,
        **order_draft.model_dump(),
        enabled=True,
    )
    # Tenant B's shopper1 order A02 is DELIVERED (proving tenant isolation!)
    outcome = await integration_service.execute_discovered_tool(
        int_b,
        mcp_tool,
        {"orderCode": "A02"},
        tenant_id=TENANT_B,
        verified_customer_ref="shopper1",
        user_text="Đơn A02 của mình giao chưa?",
    )
    assert "Đơn A02: đã giao." in outcome.formatted_text

    # When dev flag is False, localhost MCP must be blocked by SSRF guard
    monkeypatch.setattr(settings, "integration_allow_localhost_dev", False)
    with pytest.raises(ExternalHttpError) as exc:
        await discover_from_mcp(endpoint, headers={"Authorization": f"Bearer {KEY_B}"})
    assert exc.value.code == "SSRF_BLOCKED"
