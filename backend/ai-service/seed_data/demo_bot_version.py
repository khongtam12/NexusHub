"""Fixed BotVersion config for the v0.1 demo tenant — same pattern as
demo_tenant.py/confidence_thresholds.py/tools_mock.py (plain constants, no
DB row exists yet, phase4-orchestrator-plan-v0.1.md §1 decision (b): defer
Turn/Task/Citation persistence).

`rollout_stage=LIMITED` (not SHADOW) so this demo run is actually visible
end-to-end through message-service (schema-v0.1.md §3.1.1: LIMITED -> INFO +
READ tier 0 enabled, visibility_mode=LIVE) — matches M3.1's "chạy hết
pipeline, thấy kết quả thật" goal. Flip to SHADOW here alone to exercise the
SHADOW branch; app/bot_version.py derives visibility_mode from this field,
nothing else needs to change.
"""

from uuid import UUID

DEMO_BOT_VERSION_ID = UUID("00000000-0000-0000-0000-0000000000b1")

DEMO_ROLLOUT_STAGE = "LIMITED"

# schema-v0.1.md §3.1.2 — shape is fixed, values are the doc's own example
# defaults (also match escalation.py's DEFAULT_MAX_CLARIFICATION_TURNS=2).
DEMO_RUNTIME_LIMITS: dict[str, int] = {
    "max_retrieval_reformulate": 2,
    "max_clarification_turns": 2,
    "confirm_ttl_seconds": 1800,
    "max_tool_retry": 3,
    "turn_timeout_seconds": 30,
    "rate_limit_per_enduser_hour": 60,
    "rate_limit_per_tenant_hour": 5000,
}

# schema-v0.1.md §3.5 — demo tenant ships with 0 rules (scope-v0.1.md §4c).
DEMO_POLICY_RULES: list[dict] = []
