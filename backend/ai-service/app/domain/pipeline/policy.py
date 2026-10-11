

from app.schemas.pipeline import (
    PolicyAction,
    PolicyCheckOutput,
    PolicyCheckPostInput,
    PolicyCheckPreInput,
)


async def check_pre(data: PolicyCheckPreInput) -> PolicyCheckOutput:
    return PolicyCheckOutput(action=PolicyAction.ALLOW)


async def check_post(data: PolicyCheckPostInput) -> PolicyCheckOutput:
    return PolicyCheckOutput(action=PolicyAction.ALLOW)
