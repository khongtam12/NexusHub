from pathlib import Path
from uuid import uuid4

import pytest

from scripts.evaluate_answerability import parse_cases, summarize


def test_case_file_has_distinct_calibration_and_holdout_and_all_intents():
    data = Path(__file__).resolve().parents[2] / "scripts" / "answerability_cases.tsv"
    rows = parse_cases(data.read_text(encoding="utf-8"))
    assert len(rows) == 36
    for split in ("calibration", "holdout"):
        assert {r["expected"] for r in rows if r["split"] == split} == {"ANSWER", "HANDOFF", "CLARIFY"}


def test_preview_answer_requires_gold_rubric_not_only_supported_outcome():
    rows = [
        dict(id="correct", expected="ANSWER", outcome="ANSWER", rubric_pass=True),
        dict(id="wrong", expected="ANSWER", outcome="ANSWER", rubric_pass=False),
        dict(id="missing", expected="HANDOFF", outcome="ANSWER"),
        dict(id="clarify", expected="CLARIFY", outcome="ANSWER"),
        dict(id="error", expected="ANSWER", error="TimeoutError"),
    ]
    metrics = summarize(rows, 0.35, {"correct", "wrong", "clarify"})
    assert metrics["correct_answers"] == 1
    assert metrics["rubric_mismatch_answers"] == 1
    assert metrics["correct_deferrals"] == 1
    assert metrics["clarify_preview_answers"] == 1
    assert metrics["errors"] == 1


def test_gate_blocked_answerable_counts_as_missed():
    metrics = summarize([dict(id="a", expected="ANSWER", outcome="ANSWER", rubric_pass=True)], 0.45, set())
    assert metrics["missed_answerable"] == 1
    assert metrics["correct_answers"] == 0


def test_duplicate_case_id_is_invalid():
    line = "holdout|same|HANDOFF|||question"
    with pytest.raises(ValueError, match="duplicate"):
        parse_cases(f"{line}\n{line}")


@pytest.mark.asyncio
async def test_preview_with_replayed_retrieval_never_searches_again(monkeypatch):
    from app.application import test_lab
    from app.domain.evaluation.test_lab import TestLabOutcome, TestLabRunSpec
    from app.domain.pipeline.contracts import RetrievalOutput

    async def config(*args):
        return [], None, "", "", None

    async def unexpected_search(*args):
        pytest.fail("Benchmark preview tried to search again")

    monkeypatch.setattr(test_lab, "_selected_configuration", config)
    monkeypatch.setattr(test_lab.retrieval, "run", unexpected_search)
    result = await test_lab.run(
        uuid4(), TestLabRunSpec(question="Giá gói Scale?"),
        retrieved_for_benchmark=RetrievalOutput(chunks=[], reformulate_count=0),
    )
    assert result.outcome is TestLabOutcome.HANDOFF
    assert result.reason == "no_safe_retrieval_context"
