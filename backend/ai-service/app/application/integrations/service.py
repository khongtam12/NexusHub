"""Application service for Phase 6 Auto-Discovery Integrations (OpenAPI & MCP)."""

from __future__ import annotations

import re
import time
from dataclasses import dataclass
from datetime import datetime, timezone
from typing import Any
from urllib.parse import quote
from uuid import UUID

from app.application.integrations.mcp_client import call_mcp_tool, discover_from_mcp
from app.application.integrations.coingecko_price import (
    PRICE_TOOL_CODE, build_price_arguments, extract_price_result, is_coingecko_execute, project_price_tool,
)
from app.application.integrations.openapi_discovery import discover_from_openapi
from app.config.settings import settings
from app.domain.external_tool_guard import (
    ExternalToolGuardError,
    validate_tool_arguments,
    verify_and_format_tool_output,
)
from app.domain.integrations import (
    DiscoveryResult,
    IntegrationAuthType,
    IntegrationHealthStatus,
    IntegrationKind,
    TenantIntegration,
    TenantTool,
    ToolIdentityPolicy,
)
from app.infrastructure.http.external_http_executor import (
    DEFAULT_MAX_BYTES,
    ExternalHttpError,
    execute_http,
)
from app.infrastructure.persistence import integration_store
from app.infrastructure.security.secret_box import (
    SecretBoxError,
    decrypt_secret,
    encrypt_secret,
    secret_hint,
)

_SAFE_HEADER_NAME = re.compile(r"^[A-Za-z][A-Za-z0-9-]{0,63}$")


@dataclass(frozen=True)
class ToolExecutionOutcome:
    formatted_text: str
    raw_preview: Any
    status_code: int
    elapsed_ms: int
    ownership_verified: bool


def _aad(tenant_id: UUID, integration_id: UUID) -> str:
    return f"{tenant_id}:{integration_id}"


def build_auth_headers(integration: TenantIntegration) -> dict[str, str]:
    if integration.auth_type == IntegrationAuthType.NONE:
        return {}
    if not integration.secret_ciphertext:
        raise SecretBoxError("MISSING_SECRET")
    plaintext = decrypt_secret(
        integration.secret_ciphertext,
        aad=_aad(integration.tenant_id, integration.id),
    )
    if integration.auth_type == IntegrationAuthType.BEARER:
        return {"Authorization": f"Bearer {plaintext}"}
    header_name = (integration.auth_header_name or "X-API-Key").strip()
    if not _SAFE_HEADER_NAME.fullmatch(header_name):
        raise ExternalHttpError("INVALID_AUTH_HEADER", "Invalid API key header name")
    return {header_name: plaintext}


def apply_secret_update(
    integration: TenantIntegration,
    *,
    auth_type: IntegrationAuthType,
    auth_header_name: str | None,
    secret_value: str | None,
) -> TenantIntegration:
    header_name = (
        "Authorization"
        if auth_type == IntegrationAuthType.BEARER
        else (auth_header_name or "X-API-Key").strip()
    )
    if auth_type == IntegrationAuthType.API_KEY_HEADER and not _SAFE_HEADER_NAME.fullmatch(header_name):
        raise ExternalHttpError("INVALID_AUTH_HEADER", "Invalid API key header name")

    if auth_type == IntegrationAuthType.NONE:
        return integration.model_copy(
            update={
                "auth_type": auth_type,
                "auth_header_name": "Authorization",
                "secret_ciphertext": None,
                "secret_hint": None,
                "secret_updated_at": None,
            }
        )

    if secret_value is not None and secret_value.strip():
        cleaned = secret_value.strip()
        ciphertext = encrypt_secret(
            cleaned,
            aad=_aad(integration.tenant_id, integration.id),
        )
        return integration.model_copy(
            update={
                "auth_type": auth_type,
                "auth_header_name": header_name,
                "secret_ciphertext": ciphertext,
                "secret_hint": secret_hint(cleaned),
                "secret_updated_at": datetime.now(timezone.utc),
            }
        )

    if not integration.secret_ciphertext:
        raise ExternalHttpError("SECRET_REQUIRED", "A credential secret is required for this auth type")

    return integration.model_copy(
        update={
            "auth_type": auth_type,
            "auth_header_name": header_name,
        }
    )


async def run_discovery(
    integration: TenantIntegration,
    *,
    inline_spec: str | None = None,
    allow_localhost_dev: bool | None = None,
) -> DiscoveryResult:
    headers = build_auth_headers(integration)
    timeout_seconds = integration.timeout_ms / 1000.0
    if integration.kind == IntegrationKind.OPENAPI:
        return await discover_from_openapi(
            spec_url=integration.spec_url,
            inline_spec=inline_spec,
            base_url=integration.base_url,
            headers=headers,
            timeout_seconds=timeout_seconds,
            allow_localhost_dev=allow_localhost_dev,
        )
    endpoint = (integration.mcp_endpoint or integration.base_url or "").strip()
    if not endpoint:
        raise ExternalHttpError("INVALID_URL", "MCP endpoint URL is required")
    return await discover_from_mcp(
        endpoint,
        headers=headers,
        timeout_seconds=timeout_seconds,
        allow_localhost_dev=allow_localhost_dev,
    )


async def create_and_discover_integration(
    tenant_id: UUID,
    *,
    kind: IntegrationKind,
    name: str,
    base_url: str,
    spec_url: str | None,
    inline_spec: str | None,
    mcp_endpoint: str | None,
    auth_type: IntegrationAuthType,
    auth_header_name: str | None,
    secret_value: str | None,
    timeout_ms: int,
    actor: str,
) -> tuple[TenantIntegration, list[TenantTool], DiscoveryResult]:
    record = TenantIntegration(
        tenant_id=tenant_id,
        kind=kind,
        name=name.strip(),
        base_url=base_url.strip().rstrip("/"),
        spec_url=spec_url.strip() if spec_url and spec_url.strip() else None,
        mcp_endpoint=mcp_endpoint.strip().rstrip("/") if mcp_endpoint and mcp_endpoint.strip() else None,
        timeout_ms=timeout_ms,
        enabled=True,
        created_by=actor,
        updated_by=actor,
    )
    record = apply_secret_update(
        record,
        auth_type=auth_type,
        auth_header_name=auth_header_name,
        secret_value=secret_value,
    )
    discovery = await run_discovery(record, inline_spec=inline_spec)
    if discovery.resolved_base_url and not record.base_url:
        record = record.model_copy(update={"base_url": discovery.resolved_base_url.rstrip("/")})
    if record.kind == IntegrationKind.OPENAPI and not record.base_url:
        raise ExternalHttpError("INVALID_URL", "Base URL is required for OpenAPI integrations")

    now = datetime.now(timezone.utc)
    record = record.model_copy(
        update={
            "health_status": IntegrationHealthStatus.HEALTHY,
            "discovered_tool_count": len(discovery.tools),
            "last_synced_at": now,
            "last_tested_at": now,
            "last_error_code": None,
        }
    )
    saved = await integration_store.save_integration(record, actor=actor, action="CREATE")
    tools = await integration_store.sync_discovered_tools(
        tenant_id,
        saved.id,
        saved.kind,
        discovery.tools,
        actor=actor,
    )
    return saved, tools, discovery


async def sync_integration(
    tenant_id: UUID,
    integration_id: UUID,
    *,
    inline_spec: str | None = None,
    actor: str,
) -> tuple[TenantIntegration, list[TenantTool], DiscoveryResult]:
    record = await integration_store.get_integration(tenant_id, integration_id)
    if record is None:
        raise KeyError("INTEGRATION_NOT_FOUND")
    try:
        discovery = await run_discovery(record, inline_spec=inline_spec)
    except (ExternalHttpError, SecretBoxError) as exc:
        code = exc.code if isinstance(exc, ExternalHttpError) else str(exc)
        await integration_store.update_integration_health(
            tenant_id,
            integration_id,
            health_status=IntegrationHealthStatus.UNHEALTHY,
            last_error_code=code,
        )
        raise

    if discovery.resolved_base_url and not record.base_url:
        record = record.model_copy(update={"base_url": discovery.resolved_base_url.rstrip("/")})
        await integration_store.save_integration(record, actor=actor, action="SYNC_BASE_URL")

    tools = await integration_store.sync_discovered_tools(
        tenant_id,
        integration_id,
        record.kind,
        discovery.tools,
        actor=actor,
    )
    updated = await integration_store.update_integration_health(
        tenant_id,
        integration_id,
        health_status=IntegrationHealthStatus.HEALTHY,
        last_error_code=None,
        discovered_tool_count=len(tools),
        synced=True,
    )
    return updated or record, tools, discovery


async def test_integration_connection(
    tenant_id: UUID, integration_id: UUID
) -> tuple[TenantIntegration, DiscoveryResult, int]:
    record = await integration_store.get_integration(tenant_id, integration_id)
    if record is None:
        raise KeyError("INTEGRATION_NOT_FOUND")
    started = time.perf_counter()
    try:
        discovery = await run_discovery(record)
        elapsed_ms = int((time.perf_counter() - started) * 1000)
        updated = await integration_store.update_integration_health(
            tenant_id,
            integration_id,
            health_status=IntegrationHealthStatus.HEALTHY,
            last_error_code=None,
            discovered_tool_count=len(discovery.tools),
        )
        return updated or record, discovery, elapsed_ms
    except (ExternalHttpError, SecretBoxError) as exc:
        code = exc.code if isinstance(exc, ExternalHttpError) else str(exc)
        await integration_store.update_integration_health(
            tenant_id,
            integration_id,
            health_status=IntegrationHealthStatus.UNHEALTHY,
            last_error_code=code,
        )
        raise


async def execute_discovered_tool(
    integration: TenantIntegration,
    tool: TenantTool,
    raw_params: dict[str, Any] | None,
    *,
    tenant_id: str,
    verified_customer_ref: str | None = None,
    user_text: str | None = None,
    enforce_mention_check: bool = True,
    allow_localhost_dev: bool | None = None,
) -> ToolExecutionOutcome:
    # Fin may only execute the fixed, typed price lookup. Preserve the existing
    # editor-only raw tool test endpoint (enforce_mention_check=False) for admins.
    price_lookup = is_coingecko_execute(integration, tool) and (
        enforce_mention_check or tool.code == PRICE_TOOL_CODE
    )
    if price_lookup:
        tool = project_price_tool(tool)
    if tool.identity_policy == ToolIdentityPolicy.VERIFIED_CUSTOMER and not verified_customer_ref:
        raise ExternalToolGuardError("IDENTITY_REQUIRED")

    validated = validate_tool_arguments(
        tool,
        raw_params,
        user_text=user_text,
        enforce_mention_check=enforce_mention_check,
    )
    headers = build_auth_headers(integration)
    timeout_seconds = integration.timeout_ms / 1000.0
    started = time.perf_counter()

    if tool.source_kind == IntegrationKind.OPENAPI:
        spec = tool.openapi_spec
        if spec is None or not integration.base_url:
            raise ExternalHttpError("INVALID_TOOL_SPEC", "Missing OpenAPI execution spec")
        path = spec.path_template
        for p_name in spec.path_params:
            val = str(validated[p_name])
            path = path.replace("{" + p_name + "}", quote(val, safe=""))
        query: dict[str, Any] = {}
        for q_name in spec.query_params:
            if q_name in validated:
                query[q_name] = validated[q_name]
        if tool.identity_policy == ToolIdentityPolicy.VERIFIED_CUSTOMER and tool.identity_param_name:
            if spec.identity_in == "header":
                headers[tool.identity_param_name] = verified_customer_ref or ""
            elif spec.identity_in == "path":
                path = path.replace(
                    "{" + tool.identity_param_name + "}",
                    quote(verified_customer_ref or "", safe=""),
                )
            else:
                query[tool.identity_param_name] = verified_customer_ref or ""

        url = f"{integration.base_url.rstrip('/')}/{path.lstrip('/')}"
        response = await execute_http(
            "GET",
            url,
            params=query or None,
            headers=headers,
            timeout_seconds=timeout_seconds,
            max_bytes=DEFAULT_MAX_BYTES,
            allow_localhost_dev=allow_localhost_dev,
        )
        if response.status_code == 404:
            raise ExternalHttpError("NOT_FOUND", "Resource not found")
        if response.status_code != 200:
            raise ExternalHttpError(
                "UPSTREAM_ERROR",
                f"External API returned HTTP {response.status_code}",
            )
        if response.content_type == "application/json":
            payload: Any = response.json()
        else:
            payload = response.body.decode("utf-8", errors="replace")
        status_code = response.status_code
        elapsed_ms = response.elapsed_ms
    else:
        mcp_spec = tool.mcp_spec
        endpoint = (integration.mcp_endpoint or integration.base_url or "").strip()
        if mcp_spec is None or not endpoint:
            raise ExternalHttpError("INVALID_TOOL_SPEC", "Missing MCP execution spec")
        arguments = build_price_arguments(validated) if price_lookup else dict(validated)
        if tool.identity_policy == ToolIdentityPolicy.VERIFIED_CUSTOMER and tool.identity_param_name:
            arguments[tool.identity_param_name] = verified_customer_ref
        payload = await call_mcp_tool(
            endpoint,
            mcp_spec.mcp_tool_name,
            arguments,
            headers=headers,
            timeout_seconds=timeout_seconds,
            allow_localhost_dev=allow_localhost_dev,
        )
        if price_lookup:
            payload = extract_price_result(payload, validated)
        status_code = 200
        elapsed_ms = int((time.perf_counter() - started) * 1000)

    formatted = verify_and_format_tool_output(
        tool,
        payload,
        tenant_id=tenant_id,
        verified_customer_ref=verified_customer_ref,
        requested_params=validated,
    )
    return ToolExecutionOutcome(
        formatted_text=formatted,
        raw_preview=payload if isinstance(payload, (dict, list, str)) else str(payload),
        status_code=status_code,
        elapsed_ms=elapsed_ms,
        ownership_verified=tool.identity_policy == ToolIdentityPolicy.VERIFIED_CUSTOMER,
    )


async def ensure_active_tool_quota(tenant_id: UUID, *, enabling: bool) -> None:
    if not enabling:
        return
    current = await integration_store.count_enabled_tools(tenant_id)
    if current >= settings.integration_max_active_tools_per_tenant:
        raise ExternalHttpError(
            "ACTIVE_TOOL_LIMIT_REACHED",
            f"Maximum {settings.integration_max_active_tools_per_tenant} active tools per workspace",
        )
