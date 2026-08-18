"""api-contract-v0.1.md §4.7 — Policy Engine, runs twice: pre (on the routed
task) and post (on the draft segment before it goes out). v0.1: policy_rules
is always [] -> check_pre/check_post always return ALLOW.
"""

from app.schemas.pipeline_io import (
    PolicyCheckOutput,
    PolicyCheckPostInput,
    PolicyCheckPreInput,
)


async def check_pre(data: PolicyCheckPreInput) -> PolicyCheckOutput:
    raise NotImplementedError


async def check_post(data: PolicyCheckPostInput) -> PolicyCheckOutput:
    raise NotImplementedError
