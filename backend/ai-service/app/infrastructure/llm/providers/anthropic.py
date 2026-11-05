from __future__ import annotations

import json

from app.infrastructure.http.client import client
from app.infrastructure.llm.providers.shared import endpoint, require_api_key
from app.infrastructure.llm.types import ModelRoute, StructuredCallResult


async def structured_call(
    route: ModelRoute,
    prompt: str,
    schema: dict,
) -> StructuredCallResult:
    """Request schema-constrained JSON through Anthropic's native Messages API."""
    key = require_api_key(route.api_key, route.api_key_env, "Anthropic-compatible provider")
    response = await client.post(
        endpoint(route.base_url, "messages"),
        headers={
            "x-api-key": key,
            "anthropic-version": "2023-06-01",
            "content-type": "application/json",
        },
        json={
            "model": route.model,
            "max_tokens": 4096,
            "messages": [{"role": "user", "content": prompt}],
            "tools": [{
                "name": "emit_response",
                "description": "Return the final response in the required JSON structure.",
                "input_schema": schema,
            }],
            "tool_choice": {"type": "tool", "name": "emit_response"},
        },
        timeout=30,
    )
    response.raise_for_status()
    body = response.json()
    tool_use = next(
        (item for item in body.get("content", []) if item.get("type") == "tool_use"),
        None,
    )
    if tool_use is None or not isinstance(tool_use.get("input"), dict):
        raise ValueError("Anthropic response did not contain the required structured tool output")
    usage = body.get("usage") or {}
    return StructuredCallResult(
        text=json.dumps(tool_use["input"], ensure_ascii=False),
        input_tokens=usage.get("input_tokens"),
        output_tokens=usage.get("output_tokens"),
    )
