"""Parameter validation, ownership cross-checking, and output fencing for external tools."""

from __future__ import annotations

import json
import re
from datetime import datetime, timedelta, timezone
from typing import Any

from app.domain.integrations import TenantTool, ToolIdentityPolicy

_PATH_SAFE = re.compile(r"^[A-Za-z0-9_.:-]{1,128}$")
_CONTROL_CHARS = re.compile(r"[\x00-\x08\x0b\x0c\x0e-\x1f\x7f]")
_MAX_OUTPUT_CHARS = 1800
_TENANT_KEYS = frozenset({"tenantid", "tenant_id"})
_CUSTOMER_KEYS = frozenset({"customerref", "customer_ref"})
_UUID_RE = re.compile(r"^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$", re.IGNORECASE)
_INTERNAL_KEY_EXACT = frozenset(
    {
        "id",
        "_id",
        "uuid",
        "tenant_id",
        "tenantid",
        "customer_ref",
        "customerref",
        "deleted_at",
    }
)
_INTERNAL_KEY_SUFFIXES = ("_id", "_token", "_secret", "_key", "_hash", "_ciphertext")
_ORDER_STATUS_LABELS = {
    "PROCESSING": "đang xử lý",
    "SHIPPED": "đã gửi hàng",
    "DELIVERED": "đã giao",
    "CANCELLED": "đã hủy",
}


class ExternalToolGuardError(Exception):
    def __init__(self, code: str, message: str = "") -> None:
        super().__init__(message or code)
        self.code = code
        self.message = message or code


class ClarifyToolParamsError(Exception):
    def __init__(self, missing_or_invalid: list[str]) -> None:
        super().__init__("clarify")
        self.missing_or_invalid = missing_or_invalid


def validate_tool_arguments(
    tool: TenantTool,
    raw_params: dict[str, Any] | None,
    *,
    user_text: str | None = None,
    enforce_mention_check: bool = True,
) -> dict[str, Any]:
    params = dict(raw_params or {})
    schema = tool.router_param_schema or {}
    properties: dict[str, dict[str, Any]] = schema.get("properties") or {}
    required: list[str] = list(schema.get("required") or [])

    # Never allow the LLM to supply the server-owned identity parameter.
    if tool.identity_param_name and tool.identity_param_name in params:
        raise ExternalToolGuardError("FORBIDDEN_IDENTITY_PARAM")

    unknown = set(params) - set(properties)
    if unknown:
        raise ClarifyToolParamsError(sorted(unknown))

    missing = [
        name
        for name in required
        if name not in params or params[name] is None or str(params[name]).strip() == ""
    ]
    if missing:
        raise ClarifyToolParamsError(missing)

    path_params = set(tool.openapi_spec.path_params) if tool.openapi_spec else set()
    cleaned: dict[str, Any] = {}

    for name, value in params.items():
        if value is None:
            continue
        prop = properties.get(name) or {}
        expected_type = prop.get("type", "string")
        if expected_type == "string":
            if not isinstance(value, str):
                raise ClarifyToolParamsError([name])
            text_val = value.strip()
            if not text_val or len(text_val) > 128:
                raise ClarifyToolParamsError([name])
            if name in path_params and (
                not _PATH_SAFE.fullmatch(text_val) or text_val in {".", ".."}
            ):
                raise ClarifyToolParamsError([name])
            allowed_enum = prop.get("enum")
            if allowed_enum and text_val not in allowed_enum:
                raise ClarifyToolParamsError([name])
            # Anti-hallucination: path identifiers for customer-private lookups must
            # actually appear in the customer's message.
            if (
                enforce_mention_check
                and user_text is not None
                and tool.identity_policy == ToolIdentityPolicy.VERIFIED_CUSTOMER
                and (name in path_params or "code" in name.lower() or name.lower().endswith("id"))
            ):
                pattern = r"(?<![\w-])" + re.escape(text_val) + r"(?![\w-])"
                if not re.search(pattern, user_text, re.IGNORECASE):
                    raise ClarifyToolParamsError([name])
            cleaned[name] = text_val
        elif expected_type == "integer":
            if isinstance(value, bool):
                raise ClarifyToolParamsError([name])
            if isinstance(value, str) and re.fullmatch(r"-?\d+", value.strip()):
                cleaned[name] = int(value.strip())
            elif isinstance(value, int):
                cleaned[name] = value
            else:
                raise ClarifyToolParamsError([name])
        elif expected_type == "number":
            if isinstance(value, bool):
                raise ClarifyToolParamsError([name])
            if isinstance(value, str) and re.fullmatch(r"-?\d+(?:\.\d+)?", value.strip()):
                cleaned[name] = float(value.strip())
            elif isinstance(value, (int, float)):
                cleaned[name] = value
            else:
                raise ClarifyToolParamsError([name])
        elif expected_type == "boolean":
            if isinstance(value, bool):
                cleaned[name] = value
            elif isinstance(value, str) and value.strip().lower() in {"true", "false"}:
                cleaned[name] = value.strip().lower() == "true"
            else:
                raise ClarifyToolParamsError([name])
        else:
            raise ClarifyToolParamsError([name])

    return cleaned


def _check_ownership_recursive(
    node: Any,
    *,
    tenant_id: str,
    customer_ref: str,
    depth: int = 0,
) -> None:
    if depth > 4:
        return
    if isinstance(node, dict):
        for key, value in node.items():
            lowered = str(key).lower()
            if lowered in _TENANT_KEYS:
                if not isinstance(value, str) or value != tenant_id:
                    raise ExternalToolGuardError("OWNERSHIP_MISMATCH")
            elif lowered in _CUSTOMER_KEYS:
                if not isinstance(value, str) or value != customer_ref:
                    raise ExternalToolGuardError("OWNERSHIP_MISMATCH")
            else:
                _check_ownership_recursive(
                    value,
                    tenant_id=tenant_id,
                    customer_ref=customer_ref,
                    depth=depth + 1,
                )
    elif isinstance(node, list):
        for item in node[:20]:
            _check_ownership_recursive(
                item,
                tenant_id=tenant_id,
                customer_ref=customer_ref,
                depth=depth + 1,
            )


def _format_order_like_payload(payload: dict[str, Any]) -> str | None:
    code = payload.get("orderCode") or payload.get("order_code")
    status = payload.get("status")
    updated = payload.get("updatedAt") or payload.get("updated_at")
    if isinstance(code, str) and isinstance(status, str) and status in _ORDER_STATUS_LABELS:
        status_vi = _ORDER_STATUS_LABELS[status]
        if isinstance(updated, str):
            try:
                parsed = datetime.fromisoformat(updated.replace("Z", "+00:00"))
                if parsed.tzinfo is not None:
                    local = parsed.astimezone(timezone(timedelta(hours=7)))
                    return f"Đơn {code}: {status_vi}. Cập nhật: {local:%H:%M %d/%m/%Y} (UTC+7)."
            except ValueError:
                pass
        return f"Đơn {code}: {status_vi}."
    return None


def _strip_internal_identity_fields(node: Any, depth: int = 0) -> Any:
    if depth > 4:
        return "..."
    if isinstance(node, dict):
        return {
            k: _strip_internal_identity_fields(v, depth + 1)
            for k, v in node.items()
            if str(k).lower() not in _TENANT_KEYS and str(k).lower() not in _CUSTOMER_KEYS
        }
    if isinstance(node, list):
        return [_strip_internal_identity_fields(item, depth + 1) for item in node[:20]]
    return node


def _is_internal_key(key: str) -> bool:
    lowered = str(key).strip().lower()
    if lowered in _INTERNAL_KEY_EXACT:
        return True
    if lowered.endswith(_INTERNAL_KEY_SUFFIXES):
        return True
    return False


def _pick_display_label(item: dict[str, Any]) -> str:
    for key in (
        "name",
        "restaurant_name",
        "board_name",
        "display_name",
        "title",
        "branch",
        "label",
        "address",
    ):
        val = item.get(key)
        if isinstance(val, str) and val.strip() and not _UUID_RE.fullmatch(val.strip()):
            return val.strip()[:120]
    loc = item.get("location")
    if isinstance(loc, dict):
        parts = [str(loc.get(k)).strip() for k in ("address", "city_code", "country_code") if loc.get(k)]
        if parts:
            return ", ".join(parts)[:120]
    return ""


def extract_entity_refs(payload: Any, *, limit: int = 25) -> list[dict[str, str]]:
    """Extract server-side {label, id} references for multi-turn Router resolution (never shown to customer)."""
    refs: list[dict[str, str]] = []
    seen: set[str] = set()
    if isinstance(payload, list):
        items = payload
    elif isinstance(payload, dict):
        nested = next(
            (
                payload[k]
                for k in ("data", "items", "results", "records", "list")
                if isinstance(payload.get(k), list)
            ),
            None,
        )
        items = nested if nested is not None else [payload]
    else:
        items = []
    for item in items:
        if not isinstance(item, dict):
            continue
        raw_id = item.get("id") or item.get("board_code") or item.get("code") or item.get("slug")
        if not isinstance(raw_id, (str, int)) or not str(raw_id).strip():
            continue
        id_str = str(raw_id).strip()
        if id_str in seen:
            continue
        label = _pick_display_label(item)
        if not label:
            continue
        # Enrich label with short address/city if name alone could be ambiguous
        addr = item.get("address")
        if isinstance(addr, str) and addr.strip() and addr.strip() not in label:
            label = f"{label} ({addr.strip()[:60]})"
        seen.add(id_str)
        refs.append({"label": label[:140], "id": id_str[:128]})
        if len(refs) >= limit:
            break
    return refs


def sanitize_public_payload(node: Any, depth: int = 0) -> Any:
    """Remove internal IDs, credentials, and operational config fields before customer rendering."""
    if depth > 4:
        return None
    if isinstance(node, dict):
        cleaned: dict[str, Any] = {}
        for k, v in node.items():
            if _is_internal_key(k):
                continue
            if v is None or v == "" or v == [] or v == {}:
                continue
            if isinstance(v, str) and _UUID_RE.fullmatch(v.strip()):
                continue
            sub = sanitize_public_payload(v, depth + 1)
            if sub is not None and sub != "" and sub != [] and sub != {}:
                cleaned[k] = sub
        return cleaned
    if isinstance(node, list):
        out = []
        for item in node[:20]:
            sub = sanitize_public_payload(item, depth + 1)
            if sub is not None and sub != "" and sub != [] and sub != {}:
                out.append(sub)
        return out
    if isinstance(node, str):
        return _CONTROL_CHARS.sub("", node).strip()[:300]
    return node


def _format_named_list_payload(items: list[Any]) -> str | None:
    """Clean fallback formatting for a list of public items — never exposes raw UUIDs or internal config."""
    if not items or not all(isinstance(x, dict) for x in items[:5]):
        return None
    lines: list[str] = []
    for idx, item in enumerate(items[:15], start=1):
        if not isinstance(item, dict):
            continue
        label = _pick_display_label(item)
        if not label:
            continue
        addr = item.get("address")
        if isinstance(addr, str) and addr.strip() and addr.strip() != label:
            lines.append(f"{idx}. {label} — {addr.strip()[:120]}")
        else:
            lines.append(f"{idx}. {label}")
    if not lines:
        return None
    if len(items) > 15:
        lines.append(f"(...và {len(items) - 15} mục khác)")
    return "\n".join(lines)


def verify_and_format_tool_output(
    tool: TenantTool,
    payload: Any,
    *,
    tenant_id: str,
    verified_customer_ref: str | None = None,
    requested_params: dict[str, Any] | None = None,
) -> str:
    """Verify ownership claims (when VERIFIED_CUSTOMER) and produce safe factual text."""
    if tool.identity_policy == ToolIdentityPolicy.VERIFIED_CUSTOMER:
        if not verified_customer_ref:
            raise ExternalToolGuardError("IDENTITY_REQUIRED")
        if isinstance(payload, (dict, list)):
            _check_ownership_recursive(
                payload,
                tenant_id=tenant_id,
                customer_ref=verified_customer_ref,
            )
        if isinstance(payload, dict) and requested_params:
            req_code = requested_params.get("orderCode") or requested_params.get("order_code")
            resp_code = payload.get("orderCode") or payload.get("order_code")
            if isinstance(req_code, str) and isinstance(resp_code, str) and req_code != resp_code:
                raise ExternalToolGuardError("ORDER_CODE_MISMATCH")

    if isinstance(payload, dict):
        order_line = _format_order_like_payload(payload)
        if order_line:
            return order_line
        sanitized = (
            sanitize_public_payload(payload)
            if tool.identity_policy == ToolIdentityPolicy.PUBLIC_READ
            else _strip_internal_identity_fields(payload)
        )
        text = json.dumps(sanitized, ensure_ascii=False)
    elif isinstance(payload, list):
        sanitized = (
            sanitize_public_payload(payload)
            if tool.identity_policy == ToolIdentityPolicy.PUBLIC_READ
            else _strip_internal_identity_fields(payload)
        )
        formatted_list = _format_named_list_payload(sanitized) if isinstance(sanitized, list) else None
        text = formatted_list or json.dumps(sanitized, ensure_ascii=False)
    elif isinstance(payload, str):
        text = payload.strip()
    else:
        text = str(payload)

    text = _CONTROL_CHARS.sub("", text).strip()
    if len(text) > _MAX_OUTPUT_CHARS:
        text = text[:_MAX_OUTPUT_CHARS] + "…"
    return text or "Không có dữ liệu chi tiết."
