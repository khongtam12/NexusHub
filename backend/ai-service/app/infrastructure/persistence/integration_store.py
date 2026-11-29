"""MongoDB persistence and audit trails for tenant integrations and discovered tools."""

from __future__ import annotations

from datetime import datetime, timezone
import re
from uuid import UUID, uuid4

from pymongo import ASCENDING, AsyncMongoClient, DESCENDING

from app.config.settings import settings
from app.domain.integrations import (
    DiscoveredToolDraft,
    IntegrationHealthStatus,
    IntegrationKind,
    TenantIntegration,
    TenantTool,
    ToolIdentityPolicy,
)

_client: AsyncMongoClient | None = None


def _get_database():
    global _client
    if _client is None:
        _client = AsyncMongoClient(settings.mongo_uri_trace)
    return _client.get_default_database()


def _integrations_col():
    return _get_database().get_collection("tenant_integrations")


def _integrations_audit_col():
    return _get_database().get_collection("tenant_integrations_audit")


def _tools_col():
    return _get_database().get_collection("tenant_tools")


def _tools_audit_col():
    return _get_database().get_collection("tenant_tools_audit")


def _now() -> datetime:
    return datetime.now(timezone.utc)


def _strip_id(doc: dict) -> dict:
    copy = dict(doc)
    copy.pop("_id", None)
    return copy


def _safe_integration_audit(record: TenantIntegration) -> dict:
    data = record.model_dump(mode="json")
    data.pop("secret_ciphertext", None)
    data["has_secret"] = bool(record.secret_ciphertext)
    return data


async def ensure_indexes() -> None:
    await _integrations_col().create_index(
        [("tenant_id", ASCENDING), ("id", ASCENDING)], unique=True
    )
    await _integrations_col().create_index(
        [("tenant_id", ASCENDING), ("updated_at", DESCENDING)]
    )
    await _integrations_audit_col().create_index(
        [("tenant_id", ASCENDING), ("created_at", DESCENDING)]
    )
    await _tools_col().create_index(
        [("tenant_id", ASCENDING), ("id", ASCENDING)], unique=True
    )
    await _tools_col().create_index(
        [("tenant_id", ASCENDING), ("code", ASCENDING)], unique=True
    )
    await _tools_col().create_index(
        [("tenant_id", ASCENDING), ("integration_id", ASCENDING)]
    )
    await _tools_col().create_index(
        [("tenant_id", ASCENDING), ("enabled", DESCENDING), ("code", ASCENDING)]
    )
    await _tools_col().create_index(
        [
            ("tenant_id", ASCENDING),
            ("integration_id", ASCENDING),
            ("enabled", DESCENDING),
            ("code", ASCENDING),
        ]
    )
    await _tools_audit_col().create_index(
        [("tenant_id", ASCENDING), ("created_at", DESCENDING)]
    )


async def close() -> None:
    global _client
    if _client is not None:
        await _client.close()
        _client = None


async def list_integrations(tenant_id: UUID) -> list[TenantIntegration]:
    cursor = _integrations_col().find({"tenant_id": str(tenant_id)}).sort(
        "created_at", DESCENDING
    )
    return [TenantIntegration.model_validate(_strip_id(doc)) async for doc in cursor]


async def get_integration(
    tenant_id: UUID, integration_id: UUID
) -> TenantIntegration | None:
    doc = await _integrations_col().find_one(
        {"tenant_id": str(tenant_id), "id": str(integration_id)}
    )
    return TenantIntegration.model_validate(_strip_id(doc)) if doc else None


async def save_integration(
    record: TenantIntegration, *, actor: str, action: str
) -> TenantIntegration:
    previous = await get_integration(record.tenant_id, record.id)
    now = _now()
    updated = record.model_copy(update={"updated_at": now, "updated_by": actor})
    await _integrations_col().replace_one(
        {"tenant_id": str(record.tenant_id), "id": str(record.id)},
        updated.model_dump(mode="json"),
        upsert=True,
    )
    await _integrations_audit_col().insert_one(
        {
            "id": str(uuid4()),
            "tenant_id": str(record.tenant_id),
            "integration_id": str(record.id),
            "action": action,
            "actor": actor,
            "previous": _safe_integration_audit(previous) if previous else None,
            "current": _safe_integration_audit(updated),
            "created_at": now,
        }
    )
    return updated


async def update_integration_health(
    tenant_id: UUID,
    integration_id: UUID,
    *,
    health_status: IntegrationHealthStatus,
    last_error_code: str | None = None,
    discovered_tool_count: int | None = None,
    synced: bool = False,
) -> TenantIntegration | None:
    now = _now()
    patch: dict = {
        "health_status": health_status.value,
        "last_error_code": last_error_code,
        "last_tested_at": now.isoformat(),
        "updated_at": now.isoformat(),
    }
    if discovered_tool_count is not None:
        patch["discovered_tool_count"] = discovered_tool_count
    if synced:
        patch["last_synced_at"] = now.isoformat()
    await _integrations_col().update_one(
        {"tenant_id": str(tenant_id), "id": str(integration_id)},
        {"$set": patch},
    )
    return await get_integration(tenant_id, integration_id)


async def delete_integration(
    tenant_id: UUID, integration_id: UUID, *, actor: str
) -> bool:
    previous = await get_integration(tenant_id, integration_id)
    if previous is None:
        return False
    now = _now()
    await _tools_col().delete_many(
        {"tenant_id": str(tenant_id), "integration_id": str(integration_id)}
    )
    await _integrations_col().delete_one(
        {"tenant_id": str(tenant_id), "id": str(integration_id)}
    )
    await _integrations_audit_col().insert_one(
        {
            "id": str(uuid4()),
            "tenant_id": str(tenant_id),
            "integration_id": str(integration_id),
            "action": "DELETE",
            "actor": actor,
            "previous": _safe_integration_audit(previous),
            "current": None,
            "created_at": now,
        }
    )
    return True


async def list_tools(
    tenant_id: UUID, *, integration_id: UUID | None = None, enabled_only: bool = False
) -> list[TenantTool]:
    query: dict = {"tenant_id": str(tenant_id)}
    if integration_id is not None:
        query["integration_id"] = str(integration_id)
    if enabled_only:
        query["enabled"] = True
    cursor = _tools_col().find(query).sort([("enabled", DESCENDING), ("code", ASCENDING)])
    return [TenantTool.model_validate(_strip_id(doc)) async for doc in cursor]


async def count_tools_by_integration(tenant_id: UUID) -> dict[str, tuple[int, int]]:
    pipeline = [
        {"$match": {"tenant_id": str(tenant_id)}},
        {
            "$group": {
                "_id": "$integration_id",
                "total": {"$sum": 1},
                "enabled": {"$sum": {"$cond": [{"$eq": ["$enabled", True]}, 1, 0]}},
            }
        },
    ]
    cursor = await _tools_col().aggregate(pipeline)
    result: dict[str, tuple[int, int]] = {}
    async for row in cursor:
        key = str(row.get("_id") or "")
        if key:
            result[key] = (int(row.get("total", 0)), int(row.get("enabled", 0)))
    return result


async def list_tools_paginated(
    tenant_id: UUID,
    *,
    integration_id: UUID | None = None,
    enabled: bool | None = None,
    search: str | None = None,
    page: int = 1,
    page_size: int = 10,
) -> tuple[list[TenantTool], int, int, int]:
    safe_page = max(1, page)
    safe_size = max(1, min(100, page_size))

    scope_query: dict = {"tenant_id": str(tenant_id)}
    if integration_id is not None:
        scope_query["integration_id"] = str(integration_id)

    filtered_query: dict = dict(scope_query)
    if enabled is not None:
        filtered_query["enabled"] = enabled
    if search and search.strip():
        pattern = re.escape(search.strip()[:120])
        filtered_query["$or"] = [
            {"code": {"$regex": pattern, "$options": "i"}},
            {"name": {"$regex": pattern, "$options": "i"}},
            {"description": {"$regex": pattern, "$options": "i"}},
        ]

    col = _tools_col()
    total = await col.count_documents(filtered_query)
    total_all = await col.count_documents(scope_query)
    active_count = await col.count_documents({**scope_query, "enabled": True})

    skip = (safe_page - 1) * safe_size
    cursor = (
        col.find(filtered_query)
        .sort([("enabled", DESCENDING), ("code", ASCENDING)])
        .skip(skip)
        .limit(safe_size)
    )
    items = [TenantTool.model_validate(_strip_id(doc)) async for doc in cursor]
    return items, total, total_all, active_count


async def get_tool(tenant_id: UUID, tool_id: UUID) -> TenantTool | None:
    doc = await _tools_col().find_one(
        {"tenant_id": str(tenant_id), "id": str(tool_id)}
    )
    return TenantTool.model_validate(_strip_id(doc)) if doc else None


async def count_enabled_tools(tenant_id: UUID) -> int:
    return await _tools_col().count_documents(
        {"tenant_id": str(tenant_id), "enabled": True}
    )


async def save_tool(tool: TenantTool, *, actor: str, action: str) -> TenantTool:
    previous = await get_tool(tool.tenant_id, tool.id)
    now = _now()
    updated = tool.model_copy(update={"updated_at": now})
    await _tools_col().replace_one(
        {"tenant_id": str(tool.tenant_id), "id": str(tool.id)},
        updated.model_dump(mode="json"),
        upsert=True,
    )
    await _tools_audit_col().insert_one(
        {
            "id": str(uuid4()),
            "tenant_id": str(tool.tenant_id),
            "tool_id": str(tool.id),
            "integration_id": str(tool.integration_id),
            "action": action,
            "actor": actor,
            "previous": previous.model_dump(mode="json") if previous else None,
            "current": updated.model_dump(mode="json"),
            "created_at": now,
        }
    )
    return updated


async def sync_discovered_tools(
    tenant_id: UUID,
    integration_id: UUID,
    source_kind: IntegrationKind,
    drafts: list[DiscoveredToolDraft],
    *,
    actor: str,
) -> list[TenantTool]:
    """Upsert discovered tools for an integration, preserving enabled flags & custom examples."""
    existing_all = await list_tools(tenant_id)
    existing_for_integration = {
        t.code: t for t in existing_all if t.integration_id == integration_id
    }
    codes_used_by_others = {
        t.code for t in existing_all if t.integration_id != integration_id
    }

    now = _now()
    kept_codes: set[str] = set()
    saved_tools: list[TenantTool] = []

    for draft in drafts:
        code = draft.code
        if code in codes_used_by_others or code in kept_codes:
            suffix = 2
            while f"{code[:44]}_{suffix}" in codes_used_by_others or f"{code[:44]}_{suffix}" in kept_codes:
                suffix += 1
            code = f"{code[:44]}_{suffix}"
        kept_codes.add(code)

        prev = existing_for_integration.get(code)
        allowed_channels = (
            ["WEB_WIDGET"]
            if draft.identity_policy == ToolIdentityPolicy.VERIFIED_CUSTOMER
            else (
                prev.allowed_channels
                if prev and prev.identity_policy == ToolIdentityPolicy.PUBLIC_READ
                else ["WEB_WIDGET", "FB_MESSENGER", "INSTAGRAM", "TELEGRAM", "ZALO_BOT"]
            )
        )
        tool = TenantTool(
            id=prev.id if prev else uuid4(),
            tenant_id=tenant_id,
            integration_id=integration_id,
            source_kind=source_kind,
            code=code,
            name=draft.name,
            description=draft.description,
            routing_examples=(
                prev.routing_examples
                if prev and prev.routing_examples
                else draft.routing_examples
            ),
            identity_policy=draft.identity_policy,
            identity_param_name=draft.identity_param_name,
            allowed_channels=allowed_channels,
            router_param_schema=draft.router_param_schema,
            openapi_spec=draft.openapi_spec,
            mcp_spec=draft.mcp_spec,
            read_only_verified=draft.read_only_verified,
            enabled=prev.enabled if prev else False,
            created_at=prev.created_at if prev else now,
            updated_at=now,
        )
        await _tools_col().replace_one(
            {"tenant_id": str(tenant_id), "id": str(tool.id)},
            tool.model_dump(mode="json"),
            upsert=True,
        )
        saved_tools.append(tool)

    # Remove tools that are no longer exposed by this integration's spec/server.
    stale_ids = [
        str(t.id)
        for code, t in existing_for_integration.items()
        if code not in kept_codes
    ]
    if stale_ids:
        await _tools_col().delete_many(
            {"tenant_id": str(tenant_id), "id": {"$in": stale_ids}}
        )

    await _tools_audit_col().insert_one(
        {
            "id": str(uuid4()),
            "tenant_id": str(tenant_id),
            "integration_id": str(integration_id),
            "action": "SYNC",
            "actor": actor,
            "discovered_codes": sorted(kept_codes),
            "removed_count": len(stale_ids),
            "created_at": now,
        }
    )
    return saved_tools
