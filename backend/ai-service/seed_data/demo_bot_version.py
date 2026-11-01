"""Fixed BotVersion identity, limits, and fallback policies for local use.

Runtime visibility is deliberately not stored in the bot version. Each turn
resolves its effective OFF/SHADOW/LIVE mode from tenant deployment settings.
"""

from uuid import UUID


DEMO_BOT_VERSION_ID = UUID("00000000-0000-0000-0000-0000000000b1")

DEMO_RUNTIME_LIMITS: dict[str, int] = {
    "max_retrieval_reformulate": 2,
    "max_clarification_turns": 2,
    "confirm_ttl_seconds": 1800,
    "max_tool_retry": 3,
    "turn_timeout_seconds": 30,
    "rate_limit_per_enduser_hour": 60,
    "rate_limit_per_tenant_hour": 5000,
}

DEMO_POLICY_RULES: list[dict] = []
