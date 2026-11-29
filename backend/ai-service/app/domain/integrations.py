"""Domain models for Phase 6 Auto-Discovery Integrations (OpenAPI 3.x & MCP)."""

from __future__ import annotations

import re
from datetime import datetime, timezone
from enum import Enum
from typing import Any, Literal
from uuid import UUID, uuid4

from pydantic import BaseModel, Field

RESERVED_TOOL_CODES: frozenset[str] = frozenset(
    {
        "get_my_tickets",
        "create_ticket",
        "unknown",
        "knowledge",
        "unsupported",
    }
)

TOOL_CODE_PATTERN = re.compile(r"^[a-z][a-z0-9_]{1,47}$")
PARAM_NAME_PATTERN = re.compile(r"^[A-Za-z_][A-Za-z0-9_-]{0,63}$")
IDENTITY_PARAM_CANDIDATES: frozenset[str] = frozenset({"customerRef", "customer_ref"})


class IntegrationKind(str, Enum):
    OPENAPI = "OPENAPI"
    MCP = "MCP"


class IntegrationAuthType(str, Enum):
    NONE = "NONE"
    BEARER = "BEARER"
    API_KEY_HEADER = "API_KEY_HEADER"


class IntegrationHealthStatus(str, Enum):
    UNKNOWN = "UNKNOWN"
    HEALTHY = "HEALTHY"
    UNHEALTHY = "UNHEALTHY"


class ToolIdentityPolicy(str, Enum):
    VERIFIED_CUSTOMER = "VERIFIED_CUSTOMER"
    PUBLIC_READ = "PUBLIC_READ"


class OpenApiExecutionSpec(BaseModel):
    method: Literal["GET"] = "GET"
    path_template: str
    path_params: list[str] = Field(default_factory=list)
    query_params: list[str] = Field(default_factory=list)
    identity_in: Literal["query", "header", "path"] = "query"


class McpExecutionSpec(BaseModel):
    mcp_tool_name: str
    raw_input_schema: dict[str, Any] = Field(default_factory=dict)


class TenantIntegration(BaseModel):
    id: UUID = Field(default_factory=uuid4)
    tenant_id: UUID
    kind: IntegrationKind
    name: str
    base_url: str = ""
    spec_url: str | None = None
    mcp_endpoint: str | None = None
    auth_type: IntegrationAuthType = IntegrationAuthType.NONE
    auth_header_name: str = "Authorization"
    secret_ciphertext: str | None = None
    secret_hint: str | None = None
    secret_updated_at: datetime | None = None
    timeout_ms: int = Field(default=3000, ge=500, le=5000)
    enabled: bool = True
    health_status: IntegrationHealthStatus = IntegrationHealthStatus.UNKNOWN
    discovered_tool_count: int = 0
    last_synced_at: datetime | None = None
    last_tested_at: datetime | None = None
    last_error_code: str | None = None
    created_by: str | None = None
    updated_by: str | None = None
    created_at: datetime = Field(default_factory=lambda: datetime.now(timezone.utc))
    updated_at: datetime = Field(default_factory=lambda: datetime.now(timezone.utc))


class TenantTool(BaseModel):
    id: UUID = Field(default_factory=uuid4)
    tenant_id: UUID
    integration_id: UUID
    source_kind: IntegrationKind
    code: str
    name: str
    description: str
    routing_examples: list[str] = Field(default_factory=list)
    identity_policy: ToolIdentityPolicy = ToolIdentityPolicy.PUBLIC_READ
    identity_param_name: str | None = None
    allowed_channels: list[str] = Field(
        default_factory=lambda: ["WEB_WIDGET", "FB_MESSENGER", "INSTAGRAM", "TELEGRAM", "ZALO_BOT"]
    )
    router_param_schema: dict[str, Any] = Field(
        default_factory=lambda: {
            "type": "object",
            "properties": {},
            "additionalProperties": False,
        }
    )
    openapi_spec: OpenApiExecutionSpec | None = None
    mcp_spec: McpExecutionSpec | None = None
    read_only_verified: bool = True
    enabled: bool = False
    created_at: datetime = Field(default_factory=lambda: datetime.now(timezone.utc))
    updated_at: datetime = Field(default_factory=lambda: datetime.now(timezone.utc))


class DiscoveredToolDraft(BaseModel):
    code: str
    name: str
    description: str
    routing_examples: list[str] = Field(default_factory=list)
    identity_policy: ToolIdentityPolicy = ToolIdentityPolicy.PUBLIC_READ
    identity_param_name: str | None = None
    router_param_schema: dict[str, Any] = Field(
        default_factory=lambda: {
            "type": "object",
            "properties": {},
            "additionalProperties": False,
        }
    )
    openapi_spec: OpenApiExecutionSpec | None = None
    mcp_spec: McpExecutionSpec | None = None
    read_only_verified: bool = True


class SkippedToolNotice(BaseModel):
    name: str
    reason: str


class DiscoveryResult(BaseModel):
    resolved_base_url: str | None = None
    tools: list[DiscoveredToolDraft] = Field(default_factory=list)
    skipped: list[SkippedToolNotice] = Field(default_factory=list)


def sanitize_tool_code(raw: str, *, fallback: str = "external_read") -> str:
    normalized = re.sub(r"([a-z0-9])([A-Z])", r"\1_\2", (raw or "").strip())
    normalized = re.sub(r"[^a-zA-Z0-9_]+", "_", normalized).strip("_").lower()
    if not normalized or not normalized[0].isalpha():
        normalized = f"ext_{normalized}" if normalized else fallback
    normalized = normalized[:48].rstrip("_")
    if len(normalized) < 2:
        normalized = fallback
    if normalized in RESERVED_TOOL_CODES:
        normalized = f"ext_{normalized}"[:48]
    return normalized
