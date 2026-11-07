"""Unit tests for the Policy Engine (app/pipeline/policy.py).

Covers build-plan-v0.1.md task 1.4: v0.1 policy_rules=[] -> luôn trả ALLOW.
"""

import pytest
from pydantic import ValidationError

from app.api.contracts.policy_versions import CreatePolicyVersionRequest, PolicyRuleRequest
from app.domain.pipeline.policy import check_post, check_pre, simulate
from app.domain.policy import PolicyRule, PolicyRuleAction, PolicyStage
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


async def test_check_pre_matches_the_correct_rule_when_phrase_counts_differ():
    rules = [
        PolicyRule(
            code="dangerous-operation",
            stage=PolicyStage.PRE,
            action=PolicyRuleAction.FORCE_HANDOFF,
            phrases=["redis flushall", "drop production database"],
            priority=20,
        ),
        PolicyRule(
            code="academic-integrity",
            stage=PolicyStage.PRE,
            action=PolicyRuleAction.BLOCK,
            phrases=["give me the exam answers"],
            priority=10,
        ),
    ]
    task = RoutedTask(
        id="t-policy-match",
        track=Track.INFO,
        confidence=0.9,
        query="Please help me run Redis FLUSHALL in production",
    )

    result = await check_pre(PolicyCheckPreInput(task=task, policy_rules=rules))

    assert result.action is PolicyAction.FORCE_HANDOFF
    assert result.matched_rule_code == "dangerous-operation"
    assert result.matched_phrase == "redis flushall"


async def test_check_pre_preserves_priority_and_original_matched_phrase():
    rules = [
        PolicyRule(
            code="lower-priority",
            stage=PolicyStage.PRE,
            action=PolicyRuleAction.BLOCK,
            phrases=["production"],
            priority=10,
        ),
        PolicyRule(
            code="higher-priority",
            stage=PolicyStage.PRE,
            action=PolicyRuleAction.FORCE_HANDOFF,
            phrases=["  Redis FLUSHALL  "],
            priority=30,
        ),
    ]
    task = RoutedTask(
        id="t-policy-priority",
        track=Track.INFO,
        confidence=0.9,
        query="Run redis flushall on production",
    )

    result = await check_pre(PolicyCheckPreInput(task=task, policy_rules=rules))

    assert result.action is PolicyAction.FORCE_HANDOFF
    assert result.matched_rule_code == "higher-priority"
    assert result.matched_phrase == "Redis FLUSHALL"


def test_simulation_explains_highest_priority_match():
    rules = [
        PolicyRule(code="human", stage=PolicyStage.PRE, action=PolicyRuleAction.FORCE_HANDOFF,
                   phrases=["human agent"], priority=20, enabled=True),
        PolicyRule(code="block", stage=PolicyStage.PRE, action=PolicyRuleAction.BLOCK,
                   phrases=["human"], priority=10, enabled=True),
    ]

    result = simulate(PolicyStage.PRE, "I need a human agent", rules)

    assert result["matched"] is True
    assert result["matched_rule_code"] == "human"
    assert result["action"] == "FORCE_HANDOFF"
    assert "human agent" in result["explanation"]


def test_equal_priority_conflicting_phrase_is_rejected():
    with pytest.raises(ValidationError):
        CreatePolicyVersionRequest(rules=[
            {"code": "a", "stage": "PRE", "action": "BLOCK", "phrases": ["refund"], "priority": 10},
            {"code": "b", "stage": "PRE", "action": "FORCE_HANDOFF", "phrases": [" refund "], "priority": 10},
        ])


@pytest.mark.parametrize(
    ("action", "submitted_stage", "runtime_stage"),
    [
        ("FORCE_HANDOFF", "POST", PolicyStage.PRE),
        ("BLOCK", "POST", PolicyStage.PRE),
        ("REDACT", "PRE", PolicyStage.POST),
    ],
)
def test_business_action_selects_its_runtime_stage(action, submitted_stage, runtime_stage):
    rule = PolicyRuleRequest(
        code="customer-policy",
        name="  Customer policy  ",
        description="  Business-facing note  ",
        stage=submitted_stage,
        action=action,
        phrases=[" sensitive request "],
    )

    assert rule.stage is runtime_stage
    assert rule.name == "Customer policy"
    assert rule.description == "Business-facing note"
    assert rule.to_domain().name == "Customer policy"
