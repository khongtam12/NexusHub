
from __future__ import annotations

from uuid import UUID

from fastapi import APIRouter, Header, HTTPException, Query

from app.api.contracts.integrations import (
    CreateIntegrationRequest,
    DiscoverySummaryResponse,
    IntegrationResponse,
    PaginatedToolsResponse,
    SyncIntegrationRequest,
    TenantToolResponse,
    TestIntegrationResponse,
    TestToolRequest,
    TestToolResponse,
    ToggleRequest,
    UpdateIntegrationRequest,
    UpdateToolRequest,
)
from app.api.dependencies import require_tenant_id
from app.application.conversations import tenant_tools
from app.application.integrations import service as integration_service
from app.domain.external_tool_guard import ClarifyToolParamsError, ExternalToolGuardError
from app.domain.integrations import TenantIntegration, TenantTool, ToolIdentityPolicy
from app.infrastructure.http.external_http_executor import ExternalHttpError
from app.infrastructure.persistence import integration_store
from app.infrastructure.security.secret_box import SecretBoxError

router = APIRouter(prefix="/api/v1/fin-ai/integrations", tags=["fin-ai-integrations"])

_ALLOWED_PUBLIC_CHANNELS = frozenset({"WEB_WIDGET", "FB_MESSENGER", "INSTAGRAM", "TELEGRAM", "ZALO_BOT", "EMAIL"})


def _require_editor(role: str | None) -> None:
    if (role or "").strip().upper() not in {"OWNER", "ADMIN", "AGENT", "CUSTOM"}:
        raise HTTPException(status_code=403, detail="Workspace member role is required")


def _actor(user_id: str | None) -> str:
    if not user_id or not user_id.strip():
        raise HTTPException(status_code=400, detail="Missing X-User-Id header")
    return user_id.strip()


def _to_integration_response(
    item: TenantIntegration,
    *,
    active_tool_count: int = 0,
    total_tool_count: int | None = None,
) -> IntegrationResponse:
    return IntegrationResponse(
        id=item.id,
        tenant_id=item.tenant_id,
        kind=item.kind,
        name=item.name,
        base_url=item.base_url,
        spec_url=item.spec_url,
        mcp_endpoint=item.mcp_endpoint,
        auth_type=item.auth_type,
        auth_header_name=item.auth_header_name,
        has_secret=bool(item.secret_ciphertext),
        secret_hint=item.secret_hint,
        secret_updated_at=item.secret_updated_at,
        timeout_ms=item.timeout_ms,
        enabled=item.enabled,
        health_status=item.health_status,
        discovered_tool_count=(
            total_tool_count if total_tool_count is not None else item.discovered_tool_count
        ),
        active_tool_count=active_tool_count,
        last_synced_at=item.last_synced_at,
        last_tested_at=item.last_tested_at,
        last_error_code=item.last_error_code,
        created_at=item.created_at,
        updated_at=item.updated_at,
    )


def _to_tool_response(tool: TenantTool) -> TenantToolResponse:
    return TenantToolResponse(
        id=tool.id,
        tenant_id=tool.tenant_id,
        integration_id=tool.integration_id,
        source_kind=tool.source_kind,
        code=tool.code,
        name=tool.name,
        description=tool.description,
        routing_examples=tool.routing_examples,
        identity_policy=tool.identity_policy,
        identity_param_name=tool.identity_param_name,
        allowed_channels=tool.allowed_channels,
        router_param_schema=tool.router_param_schema,
        read_only_verified=tool.read_only_verified,
        enabled=tool.enabled,
        created_at=tool.created_at,
        updated_at=tool.updated_at,
    )


def _raise_domain_error(exc: Exception) -> None:
    if isinstance(exc, KeyError):
        raise HTTPException(status_code=404, detail=f"{exc.args[0]}: Resource not found")
    if isinstance(exc, SecretBoxError):
        raise HTTPException(
            status_code=503,
            detail="INTEGRATION_SECRET_UNAVAILABLE: Integration credential encryption is not configured",
        )
    if isinstance(exc, ExternalHttpError):
        status = 400 if exc.code in {
            "INVALID_URL",
            "INVALID_OPENAPI_SPEC",
            "INVALID_AUTH_HEADER",
            "SECRET_REQUIRED",
            "SSRF_BLOCKED",
            "ACTIVE_TOOL_LIMIT_REACHED",
        } else 422
        raise HTTPException(status_code=status, detail=f"{exc.code}: {exc.message}")
    raise exc


@router.get("", response_model=list[IntegrationResponse])
async def list_integrations(
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> list[IntegrationResponse]:
    _require_editor(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    items = await integration_store.list_integrations(tenant_id)
    counts = await integration_store.count_tools_by_integration(tenant_id)
    return [
        _to_integration_response(
            i,
            active_tool_count=counts.get(str(i.id), (i.discovered_tool_count, 0))[1],
            total_tool_count=counts.get(str(i.id), (i.discovered_tool_count, 0))[0],
        )
        for i in items
    ]


@router.post("", response_model=DiscoverySummaryResponse, status_code=201)
async def create_integration(
    body: CreateIntegrationRequest,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> DiscoverySummaryResponse:
    _require_editor(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    actor = _actor(x_user_id)
    try:
        saved, tools, discovery = await integration_service.create_and_discover_integration(
            tenant_id,
            kind=body.kind,
            name=body.name,
            base_url=body.base_url,
            spec_url=body.spec_url,
            inline_spec=body.inline_spec,
            mcp_endpoint=body.mcp_endpoint,
            auth_type=body.auth_type,
            auth_header_name=body.auth_header_name,
            secret_value=body.secret_value,
            timeout_ms=body.timeout_ms,
            actor=actor,
        )
    except Exception as exc:
        _raise_domain_error(exc)
    return DiscoverySummaryResponse(
        integration=_to_integration_response(
            saved,
            active_tool_count=sum(1 for t in tools if t.enabled),
            total_tool_count=len(tools),
        ),
        tools=[_to_tool_response(t) for t in tools],
        skipped=discovery.skipped,
    )


@router.put("/{integration_id}", response_model=IntegrationResponse)
async def update_integration(
    integration_id: UUID,
    body: UpdateIntegrationRequest,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> IntegrationResponse:
    _require_editor(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    actor = _actor(x_user_id)
    existing = await integration_store.get_integration(tenant_id, integration_id)
    if existing is None:
        raise HTTPException(status_code=404, detail="INTEGRATION_NOT_FOUND: Integration not found")
    try:
        updated = existing.model_copy(
            update={
                "name": body.name.strip(),
                "base_url": body.base_url.strip().rstrip("/") or existing.base_url,
                "spec_url": body.spec_url.strip() if body.spec_url and body.spec_url.strip() else existing.spec_url,
                "mcp_endpoint": (
                    body.mcp_endpoint.strip().rstrip("/")
                    if body.mcp_endpoint and body.mcp_endpoint.strip()
                    else existing.mcp_endpoint
                ),
                "timeout_ms": body.timeout_ms,
            }
        )
        updated = integration_service.apply_secret_update(
            updated,
            auth_type=body.auth_type,
            auth_header_name=body.auth_header_name,
            secret_value=body.secret_value,
        )
        saved = await integration_store.save_integration(updated, actor=actor, action="UPDATE")
    except Exception as exc:
        _raise_domain_error(exc)
    return _to_integration_response(saved)


@router.patch("/{integration_id}/toggle", response_model=IntegrationResponse)
async def toggle_integration(
    integration_id: UUID,
    body: ToggleRequest,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> IntegrationResponse:
    _require_editor(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    actor = _actor(x_user_id)
    existing = await integration_store.get_integration(tenant_id, integration_id)
    if existing is None:
        raise HTTPException(status_code=404, detail="INTEGRATION_NOT_FOUND: Integration not found")
    saved = await integration_store.save_integration(
        existing.model_copy(update={"enabled": body.enabled}),
        actor=actor,
        action="TOGGLE",
    )
    return _to_integration_response(saved)


@router.delete("/{integration_id}", status_code=204)
async def delete_integration(
    integration_id: UUID,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> None:
    _require_editor(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    actor = _actor(x_user_id)
    deleted = await integration_store.delete_integration(tenant_id, integration_id, actor=actor)
    if not deleted:
        raise HTTPException(status_code=404, detail="INTEGRATION_NOT_FOUND: Integration not found")


@router.post("/{integration_id}/test", response_model=TestIntegrationResponse)
async def test_integration(
    integration_id: UUID,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> TestIntegrationResponse:
    _require_editor(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    try:
        updated, discovery, elapsed_ms = await integration_service.test_integration_connection(
            tenant_id, integration_id
        )
    except Exception as exc:
        _raise_domain_error(exc)
    return TestIntegrationResponse(
        ok=True,
        elapsed_ms=elapsed_ms,
        discovered_count=len(discovery.tools),
        skipped_count=len(discovery.skipped),
        integration=_to_integration_response(updated),
    )


@router.post("/{integration_id}/sync", response_model=DiscoverySummaryResponse)
async def sync_integration(
    integration_id: UUID,
    body: SyncIntegrationRequest | None = None,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> DiscoverySummaryResponse:
    _require_editor(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    actor = _actor(x_user_id)
    try:
        updated, tools, discovery = await integration_service.sync_integration(
            tenant_id,
            integration_id,
            inline_spec=body.inline_spec if body else None,
            actor=actor,
        )
    except Exception as exc:
        _raise_domain_error(exc)
    return DiscoverySummaryResponse(
        integration=_to_integration_response(
            updated,
            active_tool_count=sum(1 for t in tools if t.enabled),
            total_tool_count=len(tools),
        ),
        tools=[_to_tool_response(t) for t in tools],
        skipped=discovery.skipped,
    )


@router.get("/tools", response_model=PaginatedToolsResponse)
async def list_tools(
    integration_id: UUID | None = None,
    enabled: bool | None = None,
    search: str | None = Query(default=None, max_length=120),
    page: int = Query(default=1, ge=1),
    page_size: int = Query(default=10, ge=1, le=100),
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> PaginatedToolsResponse:
    _require_editor(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    items, total, total_all, active_count = await integration_store.list_tools_paginated(
        tenant_id,
        integration_id=integration_id,
        enabled=enabled,
        search=search,
        page=page,
        page_size=page_size,
    )
    return PaginatedToolsResponse(
        items=[_to_tool_response(t) for t in items],
        total=total,
        page=page,
        page_size=page_size,
        total_all=total_all,
        active_count=active_count,
    )


@router.patch("/tools/{tool_id}/toggle", response_model=TenantToolResponse)
async def toggle_tool(
    tool_id: UUID,
    body: ToggleRequest,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> TenantToolResponse:
    _require_editor(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    actor = _actor(x_user_id)
    tool = await integration_store.get_tool(tenant_id, tool_id)
    if tool is None:
        raise HTTPException(status_code=404, detail="TOOL_NOT_FOUND: Tool not found")
    try:
        if body.enabled and not tool.enabled:
            await integration_service.ensure_active_tool_quota(tenant_id, enabling=True)
    except Exception as exc:
        _raise_domain_error(exc)
    saved = await integration_store.save_tool(
        tool.model_copy(update={"enabled": body.enabled}),
        actor=actor,
        action="TOGGLE",
    )
    return _to_tool_response(saved)


@router.patch("/tools/{tool_id}", response_model=TenantToolResponse)
async def update_tool(
    tool_id: UUID,
    body: UpdateToolRequest,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_id: str | None = Header(default=None, alias="X-User-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> TenantToolResponse:
    _require_editor(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    actor = _actor(x_user_id)
    tool = await integration_store.get_tool(tenant_id, tool_id)
    if tool is None:
        raise HTTPException(status_code=404, detail="TOOL_NOT_FOUND: Tool not found")
    patch: dict = {}
    if body.description is not None:
        patch["description"] = body.description.strip()
    if body.routing_examples is not None:
        patch["routing_examples"] = [e.strip()[:120] for e in body.routing_examples if e.strip()][:5]
    if body.allowed_channels is not None:
        if tool.identity_policy == ToolIdentityPolicy.VERIFIED_CUSTOMER:
            patch["allowed_channels"] = ["WEB_WIDGET"]
        else:
            cleaned_channels = [
                ch.strip().upper()
                for ch in body.allowed_channels
                if ch.strip().upper() in _ALLOWED_PUBLIC_CHANNELS
            ]
            if cleaned_channels:
                patch["allowed_channels"] = cleaned_channels
    saved = await integration_store.save_tool(
        tool.model_copy(update=patch),
        actor=actor,
        action="UPDATE",
    )
    return _to_tool_response(saved)


@router.post("/tools/{tool_id}/test", response_model=TestToolResponse)
async def test_tool(
    tool_id: UUID,
    body: TestToolRequest,
    x_tenant_id: str | None = Header(default=None, alias="X-Tenant-Id"),
    x_user_role: str | None = Header(default=None, alias="X-User-Role"),
) -> TestToolResponse:
    _require_editor(x_user_role)
    tenant_id = require_tenant_id(x_tenant_id)
    tool = await integration_store.get_tool(tenant_id, tool_id)
    if tool is None:
        raise HTTPException(status_code=404, detail="TOOL_NOT_FOUND: Tool not found")
    integration = await integration_store.get_integration(tenant_id, tool.integration_id)
    if integration is None:
        raise HTTPException(status_code=404, detail="INTEGRATION_NOT_FOUND: Parent integration not found")
    try:
        outcome = await integration_service.execute_discovered_tool(
            integration,
            tool,
            body.params,
            tenant_id=str(tenant_id),
            verified_customer_ref=body.test_customer_ref,
            user_text=None,
            enforce_mention_check=False,
        )
        formatted_reply = outcome.formatted_text
        if tool.identity_policy == ToolIdentityPolicy.PUBLIC_READ:
            question_hint = (
                str(body.params.get("query") or body.params.get("q") or "").strip()
                or ", ".join(f"{k}={v}" for k, v in (body.params or {}).items() if v is not None)
                or tool.name
            )
            formatted_reply = await tenant_tools._summarize_public_reply(
                question=question_hint,
                tool_description=tool.description,
                raw_payload=outcome.raw_preview,
                fallback_text=outcome.formatted_text,
            )
        return TestToolResponse(
            ok=True,
            status_code=outcome.status_code,
            elapsed_ms=outcome.elapsed_ms,
            ownership_verified=outcome.ownership_verified,
            formatted_reply=formatted_reply,
            raw_preview=outcome.raw_preview,
        )
    except ClarifyToolParamsError as exc:
        return TestToolResponse(
            ok=False,
            status_code=400,
            elapsed_ms=0,
            ownership_verified=False,
            formatted_reply=f"Missing or invalid parameters: {', '.join(exc.missing_or_invalid)}",
            error_code="INVALID_PARAMS",
        )
    except ExternalToolGuardError as exc:
        return TestToolResponse(
            ok=False,
            status_code=403,
            elapsed_ms=0,
            ownership_verified=False,
            formatted_reply=f"Blocked by security guard ({exc.code})",
            error_code=exc.code,
        )
    except ExternalHttpError as exc:
        return TestToolResponse(
            ok=False,
            status_code=502,
            elapsed_ms=0,
            ownership_verified=False,
            formatted_reply=exc.message,
            error_code=exc.code,
        )
    except SecretBoxError as exc:
        return TestToolResponse(
            ok=False,
            status_code=503,
            elapsed_ms=0,
            ownership_verified=False,
            formatted_reply="Integration credential encryption is not configured",
            error_code=str(exc),
        )
