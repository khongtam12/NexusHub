import json
from types import SimpleNamespace

import pytest

from app.application.pipeline import policy_shadow
from app.domain.policy import PolicyRule, PolicyRuleAction, PolicyStage


def _rule():
    return PolicyRule(code="refund", stage=PolicyStage.PRE, action=PolicyRuleAction.BLOCK,
                      phrases=["refund"], description="Refund requests")


@pytest.mark.asyncio
async def test_shadow_redacts_email_and_returns_advice(monkeypatch):
    async def route(prompt, schema):
        assert "person@example.com" not in prompt
        assert "[EMAIL]" in prompt
        assert json.loads(prompt)["stage"] == "PRE"
        return '{"recommendation":"REVIEW"}'

    monkeypatch.setattr(policy_shadow, "get_pipeline_dependencies", lambda: SimpleNamespace(llm=SimpleNamespace(route_call=route)))
    assert await policy_shadow.evaluate(PolicyStage.PRE, "person@example.com", [_rule()]) == "REVIEW"


@pytest.mark.asyncio
async def test_shadow_fails_closed_as_advice_and_skips_unrelated_rules(monkeypatch):
    async def broken(*args):
        raise RuntimeError("provider failed")

    monkeypatch.setattr(policy_shadow, "get_pipeline_dependencies", lambda: SimpleNamespace(llm=SimpleNamespace(route_call=broken)))
    assert await policy_shadow.evaluate(PolicyStage.PRE, "test", [_rule()]) == "ERROR"
    assert await policy_shadow.evaluate(PolicyStage.POST, "test", [_rule()]) == "SKIPPED"
