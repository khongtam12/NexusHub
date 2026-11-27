"""OpenAPI 3.x auto-discovery parser for Phase 6 read-only tenant tools."""

from __future__ import annotations

import json
import re
from typing import Any
from urllib.parse import urlsplit

import yaml

from app.domain.integrations import (
    IDENTITY_PARAM_CANDIDATES,
    PARAM_NAME_PATTERN,
    DiscoveredToolDraft,
    DiscoveryResult,
    OpenApiExecutionSpec,
    SkippedToolNotice,
    ToolIdentityPolicy,
    sanitize_tool_code,
)
from app.infrastructure.http.external_http_executor import (
    SPEC_MAX_BYTES,
    ExternalHttpError,
    execute_http,
)

_SCALAR_TYPES = frozenset({"string", "integer", "number", "boolean"})
_PATH_PARAM_RE = re.compile(r"\{([A-Za-z_][A-Za-z0-9_-]*)\}")


def _resolve_ref(doc: dict[str, Any], obj: Any, depth: int = 0) -> Any:
    if depth > 5 or not isinstance(obj, dict) or "$ref" not in obj:
        return obj
    ref = obj["$ref"]
    if not isinstance(ref, str) or not ref.startswith("#/"):
        return obj
    current: Any = doc
    for part in ref[2:].split("/"):
        if not isinstance(current, dict) or part not in current:
            return obj
        current = current[part]
    return _resolve_ref(doc, current, depth + 1)


def _extract_scalar_schema(doc: dict[str, Any], raw_schema: Any) -> dict[str, Any] | None:
    schema = _resolve_ref(doc, raw_schema)
    if not isinstance(schema, dict):
        return {"type": "string"}
    if "anyOf" in schema and isinstance(schema["anyOf"], list):
        non_null = [
            _resolve_ref(doc, item)
            for item in schema["anyOf"]
            if isinstance(item, dict) and item.get("type") != "null"
        ]
        schema = non_null[0] if non_null else {"type": "string"}
    typ = schema.get("type", "string")
    if isinstance(typ, list):
        typ = next((t for t in typ if t != "null"), "string")
    if typ not in _SCALAR_TYPES:
        return None
    out: dict[str, Any] = {"type": typ}
    if isinstance(schema.get("enum"), list) and schema["enum"]:
        out["enum"] = schema["enum"][:32]
    if isinstance(schema.get("description"), str) and schema["description"].strip():
        out["description"] = schema["description"].strip()[:160]
    return out


def _derive_origin(url: str | None) -> str:
    if not url:
        return ""
    parsed = urlsplit(url.strip())
    if not parsed.scheme or not parsed.netloc:
        return ""
    return f"{parsed.scheme}://{parsed.netloc}"


def parse_openapi_spec(
    raw_spec: dict[str, Any] | str,
    *,
    fallback_base_url: str = "",
) -> DiscoveryResult:
    if isinstance(raw_spec, str):
        text = raw_spec.strip()
        if not text:
            raise ExternalHttpError("INVALID_OPENAPI_SPEC", "OpenAPI specification is empty")
        try:
            doc = json.loads(text)
        except ValueError:
            try:
                doc = yaml.safe_load(text)
            except yaml.YAMLError as exc:
                raise ExternalHttpError("INVALID_OPENAPI_SPEC", "Failed to parse OpenAPI JSON/YAML") from exc
    else:
        doc = raw_spec

    if not isinstance(doc, dict) or not isinstance(doc.get("paths"), dict):
        raise ExternalHttpError("INVALID_OPENAPI_SPEC", "OpenAPI document must contain a 'paths' object")

    resolved_base_url = fallback_base_url.rstrip("/")
    servers = doc.get("servers")
    if isinstance(servers, list) and servers:
        first_url = servers[0].get("url") if isinstance(servers[0], dict) else None
        if isinstance(first_url, str) and first_url.startswith(("http://", "https://")):
            resolved_base_url = first_url.rstrip("/")

    tools: list[DiscoveredToolDraft] = []
    skipped: list[SkippedToolNotice] = []
    seen_codes: set[str] = set()

    for path, path_item_raw in doc["paths"].items():
        if not isinstance(path, str) or not path.startswith("/"):
            continue
        path_item = _resolve_ref(doc, path_item_raw)
        if not isinstance(path_item, dict):
            continue
        shared_params = path_item.get("parameters") if isinstance(path_item.get("parameters"), list) else []

        for method, operation_raw in path_item.items():
            method_lower = str(method).lower()
            if method_lower in {"parameters", "summary", "description", "servers", "$ref"}:
                continue
            if method_lower != "get":
                op_name = (
                    operation_raw.get("operationId")
                    if isinstance(operation_raw, dict)
                    else None
                ) or f"{method_lower.upper()} {path}"
                skipped.append(
                    SkippedToolNotice(
                        name=str(op_name),
                        reason=f"Skipped {method_lower.upper()} endpoint (Phase 6 only imports read-only GET operations)",
                    )
                )
                continue

            operation = _resolve_ref(doc, operation_raw)
            if not isinstance(operation, dict):
                continue

            raw_op_id = operation.get("operationId") or f"get_{path.strip('/').replace('/', '_')}"
            code = sanitize_tool_code(str(raw_op_id))
            if code in seen_codes:
                idx = 2
                while f"{code[:44]}_{idx}" in seen_codes:
                    idx += 1
                code = f"{code[:44]}_{idx}"

            title = str(operation.get("summary") or raw_op_id).strip()[:120]
            description = str(
                operation.get("description") or operation.get("summary") or f"GET {path}"
            ).strip()[:300]

            merged_params = [*shared_params, *(operation.get("parameters") or [])]
            path_params: list[str] = []
            query_params: list[str] = []
            router_properties: dict[str, Any] = {}
            router_required: list[str] = []
            identity_policy = ToolIdentityPolicy.PUBLIC_READ
            identity_param_name: str | None = None
            identity_in: str = "query"
            unsupported_reason: str | None = None

            if operation.get("x-nexushub-identity") == "verified_customer":
                identity_policy = ToolIdentityPolicy.VERIFIED_CUSTOMER

            for raw_param in merged_params:
                param = _resolve_ref(doc, raw_param)
                if not isinstance(param, dict):
                    continue
                p_name = str(param.get("name") or "").strip()
                p_in = str(param.get("in") or "").lower()
                if not p_name or not PARAM_NAME_PATTERN.fullmatch(p_name):
                    continue
                if p_in not in {"path", "query", "header"}:
                    if param.get("required"):
                        unsupported_reason = f"Unsupported required parameter location '{p_in}'"
                        break
                    continue

                if p_name in IDENTITY_PARAM_CANDIDATES:
                    identity_policy = ToolIdentityPolicy.VERIFIED_CUSTOMER
                    identity_param_name = p_name
                    identity_in = p_in if p_in in {"query", "header", "path"} else "query"
                    # Intentionally omitted from router_param_schema so LLM never sees or sets it.
                    continue

                if p_in == "header":
                    if param.get("required"):
                        unsupported_reason = f"Unsupported required custom header '{p_name}'"
                        break
                    continue

                scalar = _extract_scalar_schema(doc, param.get("schema"))
                if scalar is None:
                    if param.get("required"):
                        unsupported_reason = f"Non-scalar required parameter '{p_name}'"
                        break
                    continue

                if param.get("description") and "description" not in scalar:
                    scalar["description"] = str(param["description"]).strip()[:160]

                if p_in == "path":
                    path_params.append(p_name)
                    router_properties[p_name] = scalar
                    router_required.append(p_name)
                elif p_in == "query":
                    query_params.append(p_name)
                    router_properties[p_name] = scalar
                    if param.get("required") is True:
                        router_required.append(p_name)

            # Verify every placeholder in path_template is accounted for.
            template_vars = _PATH_PARAM_RE.findall(path)
            for var in template_vars:
                if var != identity_param_name and var not in path_params:
                    path_params.append(var)
                    router_properties[var] = {"type": "string"}
                    router_required.append(var)

            if unsupported_reason:
                skipped.append(SkippedToolNotice(name=title, reason=unsupported_reason))
                continue

            seen_codes.add(code)
            router_schema: dict[str, Any] = {
                "type": "object",
                "properties": router_properties,
                "additionalProperties": False,
            }
            if router_required:
                router_schema["required"] = sorted(set(router_required))

            examples_raw = operation.get("x-nexushub-examples")
            examples = (
                [str(e).strip()[:120] for e in examples_raw if isinstance(e, str) and e.strip()][:5]
                if isinstance(examples_raw, list)
                else []
            )

            tools.append(
                DiscoveredToolDraft(
                    code=code,
                    name=title,
                    description=description,
                    routing_examples=examples,
                    identity_policy=identity_policy,
                    identity_param_name=identity_param_name,
                    router_param_schema=router_schema,
                    openapi_spec=OpenApiExecutionSpec(
                        method="GET",
                        path_template=path,
                        path_params=path_params,
                        query_params=query_params,
                        identity_in=identity_in,  # type: ignore[arg-type]
                    ),
                )
            )

    return DiscoveryResult(
        resolved_base_url=resolved_base_url or None,
        tools=tools,
        skipped=skipped,
    )


async def discover_from_openapi(
    *,
    spec_url: str | None = None,
    inline_spec: str | None = None,
    base_url: str = "",
    headers: dict[str, str] | None = None,
    timeout_seconds: float = 3.0,
    allow_localhost_dev: bool | None = None,
) -> DiscoveryResult:
    if inline_spec and inline_spec.strip():
        return parse_openapi_spec(inline_spec, fallback_base_url=base_url)
    if not spec_url or not spec_url.strip():
        raise ExternalHttpError("INVALID_OPENAPI_SPEC", "Either spec_url or inline_spec is required")
    response = await execute_http(
        "GET",
        spec_url.strip(),
        headers=headers,
        timeout_seconds=timeout_seconds,
        max_bytes=SPEC_MAX_BYTES,
        allow_localhost_dev=allow_localhost_dev,
    )
    if response.status_code != 200:
        raise ExternalHttpError(
            "SPEC_FETCH_FAILED",
            f"Failed to fetch OpenAPI spec (HTTP {response.status_code})",
        )
    fallback = base_url.strip() or _derive_origin(spec_url)
    return parse_openapi_spec(response.body.decode("utf-8", errors="replace"), fallback_base_url=fallback)
