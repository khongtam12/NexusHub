"""api-contract-v0.1.md §4.7 — Policy Engine, runs twice: pre (on the routed
task) and post (on the draft segment before it goes out). v0.1: policy_rules
is always [] -> check_pre/check_post always return ALLOW.

Real rule matching (BLOCK/FORCE_HANDOFF/REDACT against non-empty
policy_rules) is out of v0.1 scope — the demo tenant ships with 0 rules
(schema-v0.1.md §3.5, scope-v0.1.md §4c). Not implemented speculatively here;
build it when a tenant actually has rules to evaluate.
"""

from app.schemas.pipeline_io import (
    PolicyAction,
    PolicyCheckOutput,
    PolicyCheckPostInput,
    PolicyCheckPreInput,
)


async def check_pre(data: PolicyCheckPreInput) -> PolicyCheckOutput:
    return PolicyCheckOutput(action=PolicyAction.ALLOW)


async def check_post(data: PolicyCheckPostInput) -> PolicyCheckOutput:
    return PolicyCheckOutput(action=PolicyAction.ALLOW)
