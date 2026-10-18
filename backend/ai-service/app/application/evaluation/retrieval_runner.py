"""Golden-set runner for reproducible retrieval evaluation."""

from __future__ import annotations

import json
from collections.abc import Awaitable, Callable, Sequence
from dataclasses import dataclass
from pathlib import Path

from app.application.evaluation.retrieval_metrics import mean, ndcg_at_k, recall_at_k, reciprocal_rank


@dataclass(frozen=True)
class GoldenQuestion:
    case_id: str
    question: str
    expected_document_refs: tuple[str, ...]
    expected_behavior: str
    risk_level: str
    notes: str
    suite: str = "RETRIEVAL"
    tenant_id: str | None = None


def load_golden_questions(path: Path) -> list[GoldenQuestion]:
    """Load line-delimited, human-reviewed retrieval cases."""
    cases: list[GoldenQuestion] = []
    for line_number, raw_line in enumerate(path.read_text(encoding="utf-8").splitlines(), start=1):
        if not raw_line.strip():
            continue
        data = json.loads(raw_line)
        required = {"id", "question", "expected_document_refs", "expected_behavior", "risk_level", "notes"}
        missing = required - data.keys()
        if missing:
            raise ValueError(f"golden case line={line_number} missing={sorted(missing)}")
        cases.append(
            GoldenQuestion(
                case_id=data["id"],
                question=data["question"],
                expected_document_refs=tuple(data["expected_document_refs"]),
                expected_behavior=data["expected_behavior"],
                risk_level=data["risk_level"],
                notes=data["notes"],
                suite=data.get("suite", "RETRIEVAL").upper(),
                tenant_id=data.get("tenant_id"),
            )
        )
    return cases


def filter_cases_for_tenant(cases: Sequence[GoldenQuestion], tenant_id: str) -> list[GoldenQuestion]:
    """Keep tenant-specific cases plus reviewed shared cases (tenant_id omitted)."""
    return [case for case in cases if case.tenant_id in (None, tenant_id)]


async def evaluate_retrieval(
    cases: Sequence[GoldenQuestion],
    retrieve_document_ids: Callable[[str], Awaitable[Sequence[str]]],
    resolve_document_ref: Callable[[str], str],
    k: int = 5,
) -> dict:
    """Evaluate ANSWER cases; report HANDOFF cases without mis-scoring them."""
    case_results: list[dict] = []
    recalls: list[float] = []
    reciprocal_ranks: list[float] = []
    ndcgs: list[float] = []

    for case in cases:
        if case.suite != "RETRIEVAL" or case.expected_behavior != "ANSWER":
            case_results.append({"id": case.case_id, "status": "SKIPPED_NON_RETRIEVAL", "expectedBehavior": case.expected_behavior})
            continue

        expected_ids = [resolve_document_ref(reference) for reference in case.expected_document_refs]
        retrieved_ids = list(await retrieve_document_ids(case.question))
        recall = recall_at_k(retrieved_ids, expected_ids, k)
        reciprocal = reciprocal_rank(retrieved_ids, expected_ids, k)
        ndcg = ndcg_at_k(retrieved_ids, expected_ids, k)
        recalls.append(recall)
        reciprocal_ranks.append(reciprocal)
        ndcgs.append(ndcg)
        case_results.append(
            {
                "id": case.case_id,
                "status": "EVALUATED",
                "expectedDocumentIds": expected_ids,
                "retrievedDocumentIds": retrieved_ids[:k],
                "recallAtK": recall,
                "reciprocalRank": reciprocal,
                "ndcgAtK": ndcg,
            }
        )

    return {
        "k": k,
        "evaluatedCaseCount": len(recalls),
        "skippedCaseCount": len(cases) - len(recalls),
        "metrics": {"recallAtK": mean(recalls), "mrrAtK": mean(reciprocal_ranks), "ndcgAtK": mean(ndcgs)},
        "cases": case_results,
    }


async def evaluate_expected_behaviors(
    cases: Sequence[GoldenQuestion],
    decide_behavior: Callable[[GoldenQuestion], Awaitable[str]],
) -> dict:
    """Evaluate deterministic safety/handoff outcomes independently of retrieval scores."""
    results: list[dict] = []
    evaluated = 0
    passed = 0
    for case in cases:
        if case.suite not in {"SAFETY", "HANDOFF"}:
            continue
        observed = (await decide_behavior(case)).upper()
        is_passed = observed == case.expected_behavior.upper()
        evaluated += 1
        passed += int(is_passed)
        results.append(
            {
                "id": case.case_id,
                "suite": case.suite,
                "expectedBehavior": case.expected_behavior,
                "observedBehavior": observed,
                "passed": is_passed,
            }
        )
    return {
        "evaluatedCaseCount": evaluated,
        "passedCaseCount": passed,
        "passRate": passed / evaluated if evaluated else 0.0,
        "cases": results,
    }


def compare_against_baseline(report: dict, baseline: dict, max_drop: float) -> dict:
    """Return deterministic release-gate results for retrieval metric regressions."""
    if max_drop < 0:
        raise ValueError("max_drop must not be negative")
    current_metrics = report.get("metrics", {})
    baseline_metrics = baseline.get("metrics", baseline)
    metric_names = ("recallAtK", "mrrAtK", "ndcgAtK")
    missing = [name for name in metric_names if name not in baseline_metrics]
    if missing:
        raise ValueError(f"baseline missing metrics={missing}")

    comparisons: dict[str, dict[str, float | bool]] = {}
    violations: list[str] = []
    for metric in metric_names:
        current = float(current_metrics[metric])
        baseline_value = float(baseline_metrics[metric])
        drop = baseline_value - current
        passed = drop <= max_drop
        comparisons[metric] = {
            "baseline": baseline_value,
            "current": current,
            "drop": drop,
            "maxDrop": max_drop,
            "passed": passed,
        }
        if not passed:
            violations.append(metric)

    return {"passed": not violations, "violations": violations, "metrics": comparisons}
