from __future__ import annotations

import asyncio
import json
from types import SimpleNamespace
from unittest.mock import AsyncMock

import pytest

from app.application.conversations import response_synthesis as synthesis
from app.domain.policy import PolicyRule, PolicyRuleAction, PolicyStage


QUESTION = "So sánh thời tiết Hà Nội và Thành phố Hồ Chí Minh hiện tại."
ITEMS = [
    synthesis.SynthesisItem("Thời tiết Hà Nội", "Hà Nội 15,1°C, không mưa, gió 4,3 km/h."),
    synthesis.SynthesisItem("Thời tiết TP.HCM", "TP.HCM 27°C, không mưa, gió 8,5 km/h."),
]
ANSWER = "Hà Nội: 15,1°C, gió 4,3 km/h. TP.HCM: 27°C, gió 8,5 km/h."
COMPARISON = "TP.HCM nóng hơn Hà Nội, gió mạnh hơn; cả hai đều không mưa."


def _llm(monkeypatch, answer=ANSWER, comparison=COMPARISON, verdict="SUPPORTED"):
    llm = SimpleNamespace(
        generate_draft=AsyncMock(return_value=SimpleNamespace(text=json.dumps({
            "answer": answer, "comparison": comparison,
        }, ensure_ascii=False))),
        verify_claim=AsyncMock(return_value=json.dumps({"verdict": verdict, "reason": "test"})),
    )
    monkeypatch.setattr(synthesis, "get_pipeline_dependencies", lambda: SimpleNamespace(llm=llm))
    return llm


async def test_compare_two_public_results_and_only_verify_new_text(monkeypatch):
    llm = _llm(monkeypatch)
    result = await synthesis.synthesize(QUESTION, ITEMS, [])
    assert result and result.resolved_comparison
    assert result.text == ANSWER + "\n\n" + COMPARISON
    llm.generate_draft.assert_awaited_once()
    llm.verify_claim.assert_awaited_once_with(result.text, "\n\n".join(i.answer for i in ITEMS))
    assert "Hà Nội" in llm.generate_draft.await_args.args[0]
    assert "TP.HCM" in llm.generate_draft.await_args.args[0]


@pytest.mark.parametrize("question,items", [
    ("SOLID là gì và giá Bitcoin hiện tại?", ITEMS),
    (QUESTION, ITEMS[:1]),
    ("Thời tiết Hà Nội", ITEMS[:1]),
])
async def test_independent_or_single_task_does_not_call_llm(monkeypatch, question, items):
    llm = _llm(monkeypatch)
    assert await synthesis.synthesize(question, items, []) is None
    llm.generate_draft.assert_not_awaited()
    llm.verify_claim.assert_not_awaited()


@pytest.mark.parametrize("answer,comparison", [
    (ANSWER + " Chênh lệch 11,9°C.", COMPARISON),
    (ANSWER.replace("27", "30"), COMPARISON),
    (ANSWER.replace("4,3", "43"), COMPARISON),
    (ANSWER + " https://fabricated.example", COMPARISON),
    (ANSWER + " [Link](/new-target)", COMPARISON),
    (ANSWER + " <script>alert</script>", COMPARISON),
    (ANSWER + " Liên hệ alice@example.test", COMPARISON),
    (ANSWER, ""),
])
async def test_reject_new_data_or_missing_comparison_without_extra_verify(monkeypatch, answer, comparison):
    llm = _llm(monkeypatch, answer=answer, comparison=comparison)
    assert await synthesis.synthesize(QUESTION, ITEMS, []) is None
    llm.verify_claim.assert_not_awaited()


@pytest.mark.parametrize("verdict", ["CONFLICTING", "UNSUPPORTED", "NOT_CHECKED"])
async def test_swapped_numbers_or_reversed_comparison_requires_grounding(monkeypatch, verdict):
    llm = _llm(monkeypatch, comparison="Hà Nội nóng hơn TP.HCM.", verdict=verdict)
    assert await synthesis.synthesize(QUESTION, ITEMS, []) is None
    llm.verify_claim.assert_awaited_once()


async def test_policy_denial_falls_back(monkeypatch):
    llm = _llm(monkeypatch, comparison=COMPARISON + " Nội dung cấm.")
    rules = [PolicyRule(code="no-prohibited", stage=PolicyStage.POST,
                        action=PolicyRuleAction.BLOCK, phrases=["Nội dung cấm"])]
    assert await synthesis.synthesize(QUESTION, ITEMS, rules) is None
    llm.verify_claim.assert_not_awaited()


async def test_timeout_falls_back_even_if_generation_never_returns(monkeypatch):
    llm = _llm(monkeypatch)
    monkeypatch.setattr(synthesis, "_DEADLINE_SECONDS", 0.01)

    async def slow(*args):
        await asyncio.sleep(1)

    llm.generate_draft.side_effect = slow
    assert await synthesis.synthesize(QUESTION, ITEMS, []) is None
    llm.verify_claim.assert_not_awaited()


async def test_invalid_output_and_provider_failure_fall_back(monkeypatch):
    llm = _llm(monkeypatch)
    llm.generate_draft.return_value.text = '{"answer": false}'
    assert await synthesis.synthesize(QUESTION, ITEMS, []) is None
    llm.generate_draft.side_effect = RuntimeError("provider down")
    assert await synthesis.synthesize(QUESTION, ITEMS, []) is None


async def test_public_answer_with_pii_not_forwarded_to_synthesis(monkeypatch):
    llm = _llm(monkeypatch)
    items = [*ITEMS, synthesis.SynthesisItem("Email", "alice@example.test")]
    assert await synthesis.synthesize(QUESTION, items, []) is None
    llm.generate_draft.assert_not_awaited()


def test_only_operation_marker_can_be_removed():
    assert synthesis.is_comparison_marker("So sánh")
    assert synthesis.is_comparison_marker("So sanh:")
    assert not synthesis.is_comparison_marker("So sánh thời tiết Đà Nẵng")
    assert not synthesis.is_comparison_marker("Thời tiết")
