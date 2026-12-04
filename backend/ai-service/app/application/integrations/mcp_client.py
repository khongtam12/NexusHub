"""MCP Streamable HTTP (JSON-RPC 2.0) auto-discovery and read-only tool caller."""

from __future__ import annotations

import json
from typing import Any

from app.domain.integrations import (
    IDENTITY_PARAM_CANDIDATES,
    PARAM_NAME_PATTERN,
    DiscoveredToolDraft,
    DiscoveryResult,
    McpExecutionSpec,
    SkippedToolNotice,
    ToolIdentityPolicy,
    sanitize_tool_code,
)
from app.infrastructure.http.external_http_executor import (
    DEFAULT_MAX_BYTES,
    SPEC_MAX_BYTES,
    ExternalHttpError,
    execute_http,
)

_SCALAR_TYPES = frozenset({"string", "integer", "number", "boolean"})
_PROTOCOL_VERSION = "2025-03-26"


def _parse_rpc_payload(response: Any, rpc_id: int) -> Any:
    ctype = (getattr(response, "content_type", "") or "").lower()
    if "text/event-stream" not in ctype:
        return response.json()

    text = response.body.decode("utf-8", errors="replace")
    events: list[dict[str, Any]] = []
    data_lines: list[str] = []

    def _flush() -> None:
        if not data_lines:
            return
        raw = "\n".join(data_lines).strip()
        data_lines.clear()
        if not raw or raw == "[DONE]":
            return
        try:
            obj = json.loads(raw)
        except ValueError:
            return
        if isinstance(obj, dict):
            events.append(obj)

    for line in text.splitlines():
        if line.startswith("data:"):
            data_lines.append(line[5:].lstrip())
        elif not line.strip():
            _flush()
    _flush()

    for ev in events:
        if ev.get("id") == rpc_id and ("result" in ev or "error" in ev):
            return ev
    for ev in events:
        if "result" in ev or "error" in ev:
            return ev
    raise ExternalHttpError("MCP_INVALID_RESPONSE", "MCP SSE stream did not contain a JSON-RPC response")


async def _rpc_call(
    endpoint: str,
    method: str,
    params: dict[str, Any],
    *,
    rpc_id: int,
    headers: dict[str, str] | None = None,
    session_id: str | None = None,
    timeout_seconds: float = 3.0,
    max_bytes: int = DEFAULT_MAX_BYTES,
    allow_localhost_dev: bool | None = None,
) -> tuple[dict[str, Any], str | None]:
    req_headers = {
        "Content-Type": "application/json",
        "Accept": "application/json, text/event-stream",
        **(headers or {}),
    }
    if session_id:
        req_headers["Mcp-Session-Id"] = session_id

    response = await execute_http(
        "POST",
        endpoint,
        headers=req_headers,
        json_body={
            "jsonrpc": "2.0",
            "id": rpc_id,
            "method": method,
            "params": params,
        },
        timeout_seconds=timeout_seconds,
        max_bytes=max_bytes,
        allow_localhost_dev=allow_localhost_dev,
    )
    if response.status_code != 200:
        raise ExternalHttpError(
            "MCP_HTTP_ERROR",
            f"MCP server returned HTTP {response.status_code}",
        )
    payload = _parse_rpc_payload(response, rpc_id)
    if not isinstance(payload, dict):
        raise ExternalHttpError("MCP_INVALID_RESPONSE", "MCP response must be a JSON object")
    if "error" in payload and payload["error"] is not None:
        raise ExternalHttpError("MCP_RPC_ERROR", "MCP server returned a JSON-RPC error")
    result = payload.get("result")
    if not isinstance(result, dict):
        raise ExternalHttpError("MCP_INVALID_RESPONSE", "MCP response missing result object")
    next_session = response.headers.get("mcp-session-id") or session_id
    return result, next_session


async def _initialize_session(
    endpoint: str,
    *,
    headers: dict[str, str] | None = None,
    timeout_seconds: float = 3.0,
    allow_localhost_dev: bool | None = None,
) -> str | None:
    _, session_id = await _rpc_call(
        endpoint,
        "initialize",
        {
            "protocolVersion": _PROTOCOL_VERSION,
            "capabilities": {},
            "clientInfo": {"name": "nexushub-fin-ai", "version": "1.0.0"},
        },
        rpc_id=1,
        headers=headers,
        timeout_seconds=timeout_seconds,
        allow_localhost_dev=allow_localhost_dev,
    )
    return session_id


async def discover_from_mcp(
    endpoint: str,
    *,
    headers: dict[str, str] | None = None,
    timeout_seconds: float = 3.0,
    allow_localhost_dev: bool | None = None,
) -> DiscoveryResult:
    session_id = await _initialize_session(
        endpoint,
        headers=headers,
        timeout_seconds=timeout_seconds,
        allow_localhost_dev=allow_localhost_dev,
    )
    result, _ = await _rpc_call(
        endpoint,
        "tools/list",
        {},
        rpc_id=2,
        headers=headers,
        session_id=session_id,
        timeout_seconds=timeout_seconds,
        max_bytes=SPEC_MAX_BYTES,
        allow_localhost_dev=allow_localhost_dev,
    )
    raw_tools = result.get("tools")
    if not isinstance(raw_tools, list):
        raise ExternalHttpError("MCP_INVALID_RESPONSE", "MCP tools/list missing 'tools' array")

    tools: list[DiscoveredToolDraft] = []
    skipped: list[SkippedToolNotice] = []
    seen_codes: set[str] = set()

    for raw in raw_tools[:64]:
        if not isinstance(raw, dict):
            continue
        mcp_name = str(raw.get("name") or "").strip()
        if not mcp_name:
            continue
        annotations = raw.get("annotations") if isinstance(raw.get("annotations"), dict) else {}
        read_only_hint = annotations.get("readOnlyHint")
        if annotations.get("destructiveHint") is True or read_only_hint is False:
            skipped.append(
                SkippedToolNotice(
                    name=mcp_name,
                    reason="Skipped destructive or write MCP tool (destructiveHint=true or readOnlyHint=false)",
                )
            )
            continue
        read_only_verified = read_only_hint is True

        input_schema = raw.get("inputSchema") if isinstance(raw.get("inputSchema"), dict) else {}
        raw_props = input_schema.get("properties") if isinstance(input_schema.get("properties"), dict) else {}
        raw_required = set(input_schema.get("required") or [])

        router_props: dict[str, Any] = {}
        router_required: list[str] = []
        identity_policy = ToolIdentityPolicy.PUBLIC_READ
        identity_param_name: str | None = None
        unsupported_reason: str | None = None

        for p_name, p_schema in raw_props.items():
            if not isinstance(p_name, str) or not PARAM_NAME_PATTERN.fullmatch(p_name):
                continue
            if p_name in IDENTITY_PARAM_CANDIDATES:
                identity_policy = ToolIdentityPolicy.VERIFIED_CUSTOMER
                identity_param_name = p_name
                continue
            if not isinstance(p_schema, dict):
                continue
            typ = p_schema.get("type", "string")
            if isinstance(typ, list):
                typ = next((t for t in typ if t != "null"), "string")
            if typ not in _SCALAR_TYPES:
                if p_name in raw_required:
                    unsupported_reason = f"Non-scalar required MCP argument '{p_name}'"
                    break
                continue
            prop_def: dict[str, Any] = {"type": typ}
            if isinstance(p_schema.get("enum"), list) and p_schema["enum"]:
                prop_def["enum"] = p_schema["enum"][:32]
            if isinstance(p_schema.get("description"), str) and p_schema["description"].strip():
                prop_def["description"] = p_schema["description"].strip()[:160]
            router_props[p_name] = prop_def
            if p_name in raw_required:
                router_required.append(p_name)

        if unsupported_reason:
            skipped.append(SkippedToolNotice(name=mcp_name, reason=unsupported_reason))
            continue

        code = sanitize_tool_code(mcp_name)
        if code in seen_codes:
            idx = 2
            while f"{code[:44]}_{idx}" in seen_codes:
                idx += 1
            code = f"{code[:44]}_{idx}"
        seen_codes.add(code)

        router_schema: dict[str, Any] = {
            "type": "object",
            "properties": router_props,
            "additionalProperties": False,
        }
        if router_required:
            router_schema["required"] = sorted(set(router_required))

        title = str(annotations.get("title") or raw.get("title") or mcp_name).strip()[:120]
        description = str(raw.get("description") or title).strip()[:300]

        tools.append(
            DiscoveredToolDraft(
                code=code,
                name=title,
                description=description,
                identity_policy=identity_policy,
                identity_param_name=identity_param_name,
                router_param_schema=router_schema,
                mcp_spec=McpExecutionSpec(
                    mcp_tool_name=mcp_name,
                    raw_input_schema=input_schema,
                ),
                read_only_verified=read_only_verified,
            )
        )

    return DiscoveryResult(resolved_base_url=endpoint.rstrip("/"), tools=tools, skipped=skipped)


async def call_mcp_tool(
    endpoint: str,
    mcp_tool_name: str,
    arguments: dict[str, Any],
    *,
    headers: dict[str, str] | None = None,
    timeout_seconds: float = 3.0,
    allow_localhost_dev: bool | None = None,
) -> Any:
    """Invoke a read-only MCP tool via JSON-RPC tools/call."""
    session_id = await _initialize_session(
        endpoint,
        headers=headers,
        timeout_seconds=timeout_seconds,
        allow_localhost_dev=allow_localhost_dev,
    )
    result, _ = await _rpc_call(
        endpoint,
        "tools/call",
        {"name": mcp_tool_name, "arguments": arguments},
        rpc_id=2,
        headers=headers,
        session_id=session_id,
        timeout_seconds=timeout_seconds,
        max_bytes=DEFAULT_MAX_BYTES,
        allow_localhost_dev=allow_localhost_dev,
    )
    if result.get("isError") is True:
        raise ExternalHttpError("MCP_TOOL_ERROR", "MCP tool reported an execution error")

    if "structuredContent" in result and result["structuredContent"] is not None:
        return result["structuredContent"]

    content = result.get("content")
    if isinstance(content, list):
        texts: list[str] = []
        for item in content:
            if isinstance(item, dict) and item.get("type") == "text" and isinstance(item.get("text"), str):
                texts.append(item["text"])
        combined = "\n".join(texts).strip()
        if combined:
            try:
                return json.loads(combined)
            except ValueError:
                return combined
    return result
