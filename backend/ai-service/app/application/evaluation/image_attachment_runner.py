"""Deterministic evaluation for document-image selection in retrieval results."""

from __future__ import annotations

import json
from collections.abc import Awaitable, Callable, Sequence
from dataclasses import dataclass
from pathlib import Path


@dataclass(frozen=True)
class GoldenImageQuestion:
    case_id: str
    question: str
    expected_behavior: str
    expected_asset_ids: tuple[str, ...]
    risk_level: str
    notes: str
    tenant_id: str | None = None


def load_golden_image_questions(path: Path) -> list[GoldenImageQuestion]:
    """Load reviewed JSONL cases for image attachment selection."""
    cases: list[GoldenImageQuestion] = []
    for line_number, raw_line in enumerate(path.read_text(encoding="utf-8").splitlines(), start=1):
        if not raw_line.strip():
            continue
        data = json.loads(raw_line)
        required = {"id", "question", "expected_behavior", "risk_level", "notes"}
        missing = required - data.keys()
        if missing:
            raise ValueError(f"image golden case line={line_number} missing={sorted(missing)}")
        behavior = str(data["expected_behavior"]).upper()
        if behavior not in {"ATTACH", "NO_ATTACH"}:
            raise ValueError(f"image golden case line={line_number} invalid expected_behavior={behavior}")
        expected_asset_ids = tuple(str(value) for value in data.get("expected_asset_ids", []))
        if behavior == "ATTACH" and not expected_asset_ids:
            raise ValueError(f"image golden case line={line_number} ATTACH requires expected_asset_ids")
        if behavior == "NO_ATTACH" and expected_asset_ids:
            raise ValueError(f"image golden case line={line_number} NO_ATTACH must not include expected_asset_ids")
        cases.append(GoldenImageQuestion(
            case_id=str(data["id"]), question=str(data["question"]), expected_behavior=behavior,
            expected_asset_ids=expected_asset_ids, risk_level=str(data["risk_level"]), notes=str(data["notes"]),
            tenant_id=str(data["tenant_id"]) if data.get("tenant_id") else None,
        ))
    return cases


def filter_image_cases_for_tenant(cases: Sequence[GoldenImageQuestion], tenant_id: str) -> list[GoldenImageQuestion]:
    return [case for case in cases if case.tenant_id in (None, tenant_id)]


async def evaluate_image_attachments(
    cases: Sequence[GoldenImageQuestion], retrieve_attachment_ids: Callable[[str], Awaitable[Sequence[str]]]
) -> dict:
    """Score retrieval's image candidates against human-reviewed expectations."""
    results: list[dict] = []
    true_positive = false_positive = false_negative = 0
    no_attach_total = no_attach_passed = 0
    for case in cases:
        actual_ids = list(dict.fromkeys(await retrieve_attachment_ids(case.question)))
        actual = set(actual_ids)
        expected = set(case.expected_asset_ids)
        if case.expected_behavior == "NO_ATTACH":
            no_attach_total += 1
            passed = not actual
            no_attach_passed += int(passed)
            results.append({"id": case.case_id, "status": "EVALUATED", "expectedBehavior": "NO_ATTACH", "returnedAssetIds": actual_ids, "passed": passed})
            continue
        matched, unexpected, missing = actual & expected, actual - expected, expected - actual
        true_positive += len(matched)
        false_positive += len(unexpected)
        false_negative += len(missing)
        results.append({
            "id": case.case_id, "status": "EVALUATED", "expectedBehavior": "ATTACH",
            "expectedAssetIds": list(case.expected_asset_ids), "returnedAssetIds": actual_ids,
            "matchedAssetIds": sorted(matched), "unexpectedAssetIds": sorted(unexpected),
            "missingAssetIds": sorted(missing), "passed": not unexpected and not missing,
        })
    selected = true_positive + false_positive
    expected_total = true_positive + false_negative
    return {"evaluatedCaseCount": len(cases), "metrics": {
        "imageAttachmentPrecision": true_positive / selected if selected else 1.0,
        "imageAttachmentRecall": true_positive / expected_total if expected_total else 1.0,
        "wrongImageRate": false_positive / selected if selected else 0.0,
        "noImageWhenUncertainRate": no_attach_passed / no_attach_total if no_attach_total else 1.0,
    }, "cases": results}


def image_quality_release_gate(
    report: dict, *, min_precision: float = 0.95, min_no_image_when_uncertain: float = 0.95,
    max_wrong_image_rate: float = 0.05,
) -> dict:
    """Block a release if conservative image-selection quality regresses."""
    thresholds = {
        "imageAttachmentPrecision": (float(report["metrics"]["imageAttachmentPrecision"]), min_precision, "minimum"),
        "noImageWhenUncertainRate": (float(report["metrics"]["noImageWhenUncertainRate"]), min_no_image_when_uncertain, "minimum"),
        "wrongImageRate": (float(report["metrics"]["wrongImageRate"]), max_wrong_image_rate, "maximum"),
    }
    metrics: dict[str, dict] = {}
    violations: list[str] = []
    for name, (actual, threshold, direction) in thresholds.items():
        passed = actual >= threshold if direction == "minimum" else actual <= threshold
        metrics[name] = {"actual": actual, "threshold": threshold, "direction": direction, "passed": passed}
        if not passed:
            violations.append(name)
    return {"passed": not violations, "violations": violations, "metrics": metrics}
