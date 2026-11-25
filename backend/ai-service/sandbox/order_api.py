"""Local-only synthetic tenant Order + Store API (OpenAPI 3.x + MCP Streamable HTTP).

Not imported by the production application. Used for Phase 6 local E2E testing
of both OpenAPI auto-discovery (/openapi.json) and MCP auto-discovery (/mcp).
"""

from __future__ import annotations

import json
import os
from secrets import compare_digest
from typing import Any

from fastapi import FastAPI, Header, HTTPException, Request


def create_app(
    key_a: str,
    key_b: str,
    *,
    tenant_a_id: str = "a",
    tenant_b_id: str = "b",
) -> FastAPI:
    if not all(k.isascii() and len(k.strip()) >= 32 for k in (key_a, key_b)) or key_a == key_b:
        raise ValueError("Configure two distinct sandbox bearer tokens of at least 32 characters")

    app = FastAPI(
        title="NexusHub Demo Store & Order API",
        version="1.0.0",
        description="Synthetic tenant API exposing OpenAPI 3.x GET endpoints and an MCP /mcp endpoint.",
    )
    credentials = ((key_a, tenant_a_id), (key_b, tenant_b_id))
    rows = [
        (tenant_a_id, "shopper1", "A01", "PROCESSING", "2026-01-03T12:00:00Z"),
        (tenant_a_id, "shopper1", "A02", "SHIPPED", "2026-01-01T12:00:00Z"),
        (tenant_a_id, "shopper2", "A03", "CANCELLED", "2026-01-02T12:00:00Z"),
        (tenant_b_id, "shopper1", "A01", "SHIPPED", "2026-01-01T12:00:00Z"),
        (tenant_b_id, "shopper1", "A02", "DELIVERED", "2026-01-01T12:00:00Z"),
    ]
    branches = {
        "hcm": {"branch": "TP.HCM (Quận 1)", "hours": "08:30 - 21:30 (Thứ 2 - Chủ Nhật)", "hotline": "1900-1001"},
        "hn": {"branch": "Hà Nội (Cầu Giấy)", "hours": "09:00 - 21:00 (Thứ 2 - Chủ Nhật)", "hotline": "1900-1002"},
    }

    def _auth_tenant(authorization: str) -> str:
        tenant = next(
            (t for key, t in credentials if compare_digest(authorization.encode(), ("Bearer " + key).encode())),
            None,
        )
        if tenant is None:
            raise HTTPException(401, "Invalid bearer token")
        return tenant

    def _lookup_order(tenant: str, customer_ref: str, selector: str) -> dict[str, Any]:
        matches = [
            dict(tenantId=t, customerRef=c, orderCode=code, status=status, updatedAt=updated)
            for t, c, code, status, updated in rows
            if t == tenant and c == customer_ref and (selector == "latest" or code == selector)
        ]
        if not matches:
            raise HTTPException(404, "Order not found")
        return max(matches, key=lambda r: (r["updatedAt"], r["orderCode"]))

    @app.get(
        "/orders/latest",
        operation_id="get_latest_order",
        summary="Tra cứu đơn hàng gần nhất của khách",
        description="Lấy trạng thái đơn hàng cập nhật gần nhất của khách hàng đang đăng nhập.",
    )
    def read_latest(customerRef: str, authorization: str = Header(default="")):
        tenant = _auth_tenant(authorization)
        return _lookup_order(tenant, customerRef, "latest")

    @app.get(
        "/orders/{orderCode}",
        operation_id="get_order_by_code",
        summary="Tra cứu trạng thái đơn hàng theo mã",
        description="Tra cứu trạng thái hiện tại của một mã đơn hàng cụ thể thuộc khách hàng đang đăng nhập.",
    )
    def read_by_code(orderCode: str, customerRef: str, authorization: str = Header(default="")):
        tenant = _auth_tenant(authorization)
        return _lookup_order(tenant, customerRef, orderCode)

    @app.get(
        "/store/hours",
        operation_id="get_store_hours",
        summary="Tra cứu giờ mở cửa chi nhánh",
        description="Xem giờ mở cửa và hotline các chi nhánh cửa hàng (công khai, không cần đăng nhập).",
    )
    def store_hours(city: str = "hcm"):
        return branches.get(city.lower(), {"branches": list(branches.values())})

    @app.post("/mcp", include_in_schema=False)
    async def mcp_endpoint(request: Request, authorization: str = Header(default="")):
        tenant = _auth_tenant(authorization)
        body = await request.json()
        rpc_id = body.get("id")
        method = body.get("method")
        params = body.get("params") or {}

        if method == "initialize":
            return {
                "jsonrpc": "2.0",
                "id": rpc_id,
                "result": {
                    "protocolVersion": "2025-03-26",
                    "capabilities": {"tools": {}},
                    "serverInfo": {"name": "nexushub-sandbox-mcp", "version": "1.0.0"},
                },
            }
        if method == "tools/list":
            return {
                "jsonrpc": "2.0",
                "id": rpc_id,
                "result": {
                    "tools": [
                        {
                            "name": "mcp_get_order_status",
                            "description": "Tra cứu trạng thái đơn hàng theo mã hoặc đơn gần nhất của khách đã đăng nhập.",
                            "annotations": {"title": "Tra trạng thái đơn hàng (MCP)", "readOnlyHint": True},
                            "inputSchema": {
                                "type": "object",
                                "properties": {
                                    "orderCode": {"type": "string", "description": "Mã đơn hàng (vd A02) hoặc 'latest'"},
                                    "customerRef": {"type": "string"},
                                },
                                "required": ["orderCode", "customerRef"],
                            },
                        },
                        {
                            "name": "mcp_get_store_hours",
                            "description": "Xem giờ mở cửa và hotline của chi nhánh cửa hàng.",
                            "annotations": {"title": "Giờ mở cửa chi nhánh (MCP)", "readOnlyHint": True},
                            "inputSchema": {
                                "type": "object",
                                "properties": {
                                    "city": {"type": "string", "enum": ["hcm", "hn"]},
                                },
                            },
                        },
                        {
                            "name": "mcp_cancel_order",
                            "description": "Hủy đơn hàng (thao tác ghi - phải bị Phase 6 bỏ qua).",
                            "annotations": {"title": "Hủy đơn", "readOnlyHint": False, "destructiveHint": True},
                            "inputSchema": {
                                "type": "object",
                                "properties": {"orderCode": {"type": "string"}},
                                "required": ["orderCode"],
                            },
                        },
                    ]
                },
            }
        if method == "tools/call":
            name = params.get("name")
            args = params.get("arguments") or {}
            if name == "mcp_get_order_status":
                try:
                    data = _lookup_order(tenant, str(args.get("customerRef") or ""), str(args.get("orderCode") or "latest"))
                    return {
                        "jsonrpc": "2.0",
                        "id": rpc_id,
                        "result": {"content": [{"type": "text", "text": json.dumps(data)}]},
                    }
                except HTTPException as exc:
                    return {
                        "jsonrpc": "2.0",
                        "id": rpc_id,
                        "result": {"isError": True, "content": [{"type": "text", "text": str(exc.detail)}]},
                    }
            if name == "mcp_get_store_hours":
                city = str(args.get("city") or "hcm").lower()
                data = branches.get(city, {"branches": list(branches.values())})
                return {
                    "jsonrpc": "2.0",
                    "id": rpc_id,
                    "result": {"content": [{"type": "text", "text": json.dumps(data, ensure_ascii=False)}]},
                }
            return {
                "jsonrpc": "2.0",
                "id": rpc_id,
                "error": {"code": -32601, "message": f"Unknown tool {name}"},
            }
        return {
            "jsonrpc": "2.0",
            "id": rpc_id,
            "error": {"code": -32601, "message": f"Unknown method {method}"},
        }

    return app


def from_env() -> FastAPI:
    return create_app(
        os.environ["SANDBOX_ORDER_KEY_A"],
        os.environ["SANDBOX_ORDER_KEY_B"],
        tenant_a_id=os.environ.get("SANDBOX_TENANT_A_ID", "a"),
        tenant_b_id=os.environ.get("SANDBOX_TENANT_B_ID", "b"),
    )
