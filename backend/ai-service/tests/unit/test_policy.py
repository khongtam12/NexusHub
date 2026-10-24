"""Unit tests for the Policy Engine (app/pipeline/policy.py).

Covers build-plan-v0.1.md task 1.4: v0.1 policy_rules=[] -> luôn trả ALLOW.
"""

from app.domain.pipeline.policy import check_post, check_pre
from app.domain.conversation.models import Track
from app.domain.pipeline.contracts import (
    PolicyAction,
    PolicyCheckPostInput,
    PolicyCheckPreInput,
    RoutedTask,
)


async def test_check_pre_with_no_policy_rules_allows():
    task = RoutedTask(id="t1", track=Track.INFO, confidence=0.9)
    result = await check_pre(PolicyCheckPreInput(task=task, policy_rules=[]))

    assert result.action is PolicyAction.ALLOW
    assert result.matched_rule_code is None


async def test_check_post_with_no_policy_rules_allows():
    result = await check_post(
        PolicyCheckPostInput(draft_segment="Gói Pro giá 490k/tháng.", policy_rules=[])
    )

    assert result.action is PolicyAction.ALLOW
    assert result.matched_rule_code is None
