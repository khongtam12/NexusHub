"""Constrained Fin adapter for CoinGecko's code-execution MCP tool.

The public router selects typed coin/currency arguments, not JavaScript.
The server constructs the single documented read-only SDK call.
"""
from __future__ import annotations

import json
import math
import re
from urllib.parse import urlsplit

from app.domain.external_tool_guard import ClarifyToolParamsError, ExternalToolGuardError
from app.domain.integrations import IntegrationKind, TenantIntegration, TenantTool, ToolIdentityPolicy

PRICE_TOOL_CODE = "coingecko_current_price"
_OFFICIAL_HOSTS = {"mcp.api.coingecko.com", "mcp.pro-api.coingecko.com"}
_PRICE_SCHEMA = {
    "type": "object",
    "properties": {
        "coin_id": {"type": "string", "description": "CoinGecko coin ID, e.g. bitcoin, ethereum, solana; not executable code."},
        "currency": {"type": "string", "description": "Quote currency such as usd, vnd, eur; defaults to usd if omitted."},
    },
    "required": ["coin_id"],
    "additionalProperties": False,
}
_COIN = re.compile(r"[a-z0-9][a-z0-9-]{0,63}")
_CURRENCY = re.compile(r"[a-z][a-z0-9]{1,9}")
_ALIASES = {"btc": "bitcoin", "eth": "ethereum", "sol": "solana"}


def is_coingecko_execute(integration: TenantIntegration, tool: TenantTool) -> bool:
    if (
        integration.kind != IntegrationKind.MCP
        or tool.source_kind != IntegrationKind.MCP
        or not tool.mcp_spec
        or tool.mcp_spec.mcp_tool_name != "execute"
    ):
        return False
    try:
        url = urlsplit(integration.mcp_endpoint or integration.base_url)
        return (
            url.scheme == "https"
            and url.hostname in _OFFICIAL_HOSTS
            and url.port in (None, 443)
            and url.path.rstrip("/") == "/mcp"
            and not (url.username or url.password or url.query or url.fragment)
        )
    except ValueError:
        return False


def project_price_tool(tool: TenantTool) -> TenantTool:
    if not tool.read_only_verified or tool.identity_policy != ToolIdentityPolicy.PUBLIC_READ:
        raise ExternalToolGuardError("COINGECKO_PRICE_TOOL_NOT_PUBLIC_READ")
    # Preserve the stored tool ID, enabled flag, channel restrictions, and MCP
    # execution spec. This projection is ephemeral; no DB migration required.
    return tool.model_copy(update={
        "code": PRICE_TOOL_CODE,
        "name": "Current cryptocurrency price",
        "description": (
            "Read the current spot price of one cryptocurrency (Bitcoin, Ethereum, Solana, "
            "etc.) in a requested quote currency. Do not use for forecasts, historical prices "
            "or market rankings. Supply the coin ID, not JavaScript."
        ),
        "router_param_schema": _PRICE_SCHEMA,
        "routing_examples": [
            "Giá Bitcoin hiện tại bao nhiêu?",
            "Giá Ethereum hiện tại bằng USD",
            "Current SOL price in USD",
        ],
    })


def _price_query(validated: dict) -> tuple[str, str]:
    coin = str(validated.get("coin_id") or "").strip().lower()
    currency = str(validated.get("currency") or "usd").strip().lower()
    coin = _ALIASES.get(coin, coin)
    if not _COIN.fullmatch(coin):
        raise ClarifyToolParamsError(["coin_id"])
    if not _CURRENCY.fullmatch(currency):
        raise ClarifyToolParamsError(["currency"])
    return coin, currency


def build_price_arguments(validated: dict) -> dict[str, str]:
    coin, currency = _price_query(validated)
    params = json.dumps({"ids": coin, "vs_currencies": currency}, separators=(",", ":"))
    return {
        "code": f"async function run(client) {{ return await client.simple.price.get({params}); }}",
        "intent": f"Read current {coin} spot price in {currency}",
    }


def extract_price_result(payload: object, validated: dict) -> dict:
    coin, currency = _price_query(validated)
    # The hosted MCP executor currently wraps the SDK return in "result".
    # Accept the direct SDK response as well, but never use another coin or
    # currency when the requested value is missing.
    if isinstance(payload, dict) and isinstance(payload.get("result"), dict):
        payload = payload["result"]
    coin_data = payload.get(coin) if isinstance(payload, dict) else None
    price = coin_data.get(currency) if isinstance(coin_data, dict) else None
    if (
        isinstance(price, bool)
        or not isinstance(price, (int, float))
        or price < 0
        or (isinstance(price, float) and not math.isfinite(price))
    ):
        raise ExternalToolGuardError("COINGECKO_PRICE_RESULT_MISSING")
    return {coin: {currency: price}}
