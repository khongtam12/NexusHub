"""HTTP request/response contracts for Phase 6 Integrations & Discovered Tools API."""

from __future__ import annotations

from datetime import datetime
from typing import Any
from uuid import UUID

from pydantic import BaseModel, Field

from app.domain.integrations import (
    IntegrationAuthType,
    IntegrationHealthStatus,
    IntegrationKind,
    SkippedToolNotice,
    ToolIdentityPolicy,
)


class CreateIntegrationRequest(BaseModel):
    kind: IntegrationKind
    name: str = Field(min_length=2, max_length=120)
    base_url: str = Field(default="", max_length=1024)
    spec_url: str | None = Field(default=None, max_length=1024)
    inline_spec: str | None = Field(default=None, max_length=5 * 1024 * 1024)
    mcp_endpoint: str | None = Field(default=None, max_length=1024)
    auth_type: IntegrationAuthType = IntegrationAuthType.NONE
    auth_header_name: str | None = Field(default="Authorization", max_length=64)
    secret_value: str | None = Field(default=None, max_length=2048)
    timeout_ms: int = Field(default=3000, ge=500, le=5000)


class UpdateIntegrationRequest(BaseModel):
    name: str = Field(min_length=2, max_length=120)
    base_url: str = Field(default="", max_length=1024)
    spec_url: str | None = Field(default=None, max_length=1024)
    mcp_endpoint: str | None = Field(default=None, max_length=1024)
    auth_type: IntegrationAuthType = IntegrationAuthType.NONE
    auth_header_name: str | None = Field(default="Authorization", max_length=64)
    secret_value: str | None = Field(default=None, max_length=2048)
    timeout_ms: int = Field(default=3000, ge=500, le=5000)


class SyncIntegrationRequest(BaseModel):
    inline_spec: str | None = Field(default=None, max_length=5 * 1024 * 1024)


class ToggleRequest(BaseModel):
    enabled: bool


class UpdateToolRequest(BaseModel):
    description: str | None = Field(default=None, min_length=3, max_length=300)
    routing_examples: list[str] | None = Field(default=None, max_length=5)
    allowed_channels: list[str] | None = None


class TestToolRequest(BaseModel):
    params: dict[str, Any] = Field(default_factory=dict)
    test_customer_ref: str | None = Field(default=None, max_length=128)


class IntegrationResponse(BaseModel):
    id: UUID
    tenant_id: UUID
    kind: IntegrationKind
    name: str
    base_url: str
    spec_url: str | None
    mcp_endpoint: str | None
    auth_type: IntegrationAuthType
    auth_header_name: str
    has_secret: bool
    secret_hint: str | None
    secret_updated_at: datetime | None
    timeout_ms: int
    enabled: bool
    health_status: IntegrationHealthStatus
    discovered_tool_count: int
    active_tool_count: int = 0
    last_synced_at: datetime | None
    last_tested_at: datetime | None
    last_error_code: str | None
    created_at: datetime
    updated_at: datetime


class TenantToolResponse(BaseModel):
    id: UUID
    tenant_id: UUID
    integration_id: UUID
    source_kind: IntegrationKind
    code: str
    name: str
    description: str
    routing_examples: list[str]
    identity_policy: ToolIdentityPolicy
    identity_param_name: str | None
    allowed_channels: list[str]
    router_param_schema: dict[str, Any]
    read_only_verified: bool = True
    enabled: bool
    created_at: datetime
    updated_at: datetime


class DiscoverySummaryResponse(BaseModel):
    integration: IntegrationResponse
    tools: list[TenantToolResponse]
    skipped: list[SkippedToolNotice] = Field(default_factory=list)


class PaginatedToolsResponse(BaseModel):
    items: list[TenantToolResponse]
    total: int
    page: int
    page_size: int
    total_all: int
    active_count: int


class TestIntegrationResponse(BaseModel):
    ok: bool
    elapsed_ms: int
    discovered_count: int
    skipped_count: int
    integration: IntegrationResponse


class TestToolResponse(BaseModel):
    ok: bool
    status_code: int
    elapsed_ms: int
    ownership_verified: bool
    formatted_reply: str
    raw_preview: Any = None
    error_code: str | None = None
