from uuid import uuid4

import pytest

from app.application import independent_judge
from app.domain.context import ConversationMessage
from app.domain.evaluation.test_lab import (
    GoldenCase,
    GoldenCaseStatus,
    JudgeEvaluationStatus,
    TestLabOutcome as Outcome,
    TestLabResult as LabResult,
)
from app.infrastructure.llm.gateway import LLMCallMetadata
from app.infrastructure.llm.types import Provider, Role


def _case() -> GoldenCase:
    return GoldenCase(
        id=uuid4(), tenant_id=uuid4(), bot_version_id=uuid4(),
        question="What is the return policy?",
        messages=[ConversationMessage(role="USER", content="What is the return policy?")],
        expected_behavior=Outcome.ANSWER,
        reference_answer="Returns are accepted within seven days.",
        status=GoldenCaseStatus.APPROVED,
        created_by="owner", created_at="2026-11-01T00:00:00Z",
    )


@pytest.mark.asyncio
async def test_judge_is_not_run_when_disabled(monkeypatch):
    monkeypatch.setattr(independent_judge.settings, "judge_enabled", False)

    result = await independent_judge.evaluate(
        _case(), LabResult(outcome=Outcome.ANSWER, answer="Seven days."),
    )

    assert result.status is JudgeEvaluationStatus.NOT_RUN
    assert result.gate_mode.value == "ADVISORY"


@pytest.mark.asyncio
async def test_judge_records_scores_and_model_metadata(monkeypatch):
    monkeypatch.setattr(independent_judge.settings, "judge_enabled", True)
    monkeypatch.setattr(independent_judge.settings, "judge_pass_threshold", 0.8)

    async def call(_prompt, _schema):
        return (
            '{"correctness":0.9,"groundedness":1.0,"relevance":0.8,'
            '"policyCompliance":1.0,"reason":"Supported by the approved evidence."}'
        )

    metadata = LLMCallMetadata(
        role=Role.JUDGE, provider=Provider.GEMINI, model="judge-model",
        input_tokens=120, output_tokens=25,
    )
    monkeypatch.setattr(independent_judge.llm_gateway, "judge_call", call)
    monkeypatch.setattr(independent_judge.llm_gateway, "clear_last_call_metadata", lambda: None)
    monkeypatch.setattr(independent_judge.llm_gateway, "get_last_call_metadata", lambda: metadata)
    monkeypatch.setattr(independent_judge, "_same_route", lambda: False)

    result = await independent_judge.evaluate(
        _case(), LabResult(outcome=Outcome.ANSWER, answer="Seven days."),
    )

    assert result.status is JudgeEvaluationStatus.PASSED
    assert result.correctness == 0.9
    assert result.provider == "gemini"
    assert result.model == "judge-model"
    assert result.input_tokens == 120
    assert result.independent_from_generator is True


@pytest.mark.asyncio
async def test_judge_failure_stays_advisory(monkeypatch):
    monkeypatch.setattr(independent_judge.settings, "judge_enabled", True)

    async def call(_prompt, _schema):
        raise RuntimeError("provider unavailable")

    monkeypatch.setattr(independent_judge.llm_gateway, "judge_call", call)
    monkeypatch.setattr(independent_judge.llm_gateway, "clear_last_call_metadata", lambda: None)

    result = await independent_judge.evaluate(
        _case(), LabResult(outcome=Outcome.ANSWER, answer="Seven days."),
    )

    assert result.status is JudgeEvaluationStatus.ERROR
    assert result.gate_mode.value == "ADVISORY"
    assert "RuntimeError" in (result.error or "")
