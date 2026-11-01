"""Run golden retrieval evaluation against the configured AI search stack."""

from __future__ import annotations

import argparse
import asyncio
import json
import sys
from datetime import datetime, timezone
from pathlib import Path
from uuid import UUID

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from app.application.evaluation.retrieval_runner import (
    evaluate_retrieval,
    filter_cases_for_tenant,
    load_golden_questions,
)
from app.application.knowledge.indexer import document_id
from app.application.pipeline.retrieval import run
from app.application.ports.pipeline import configure_pipeline_dependencies
from app.domain.channels import KnowledgeAudience
from app.infrastructure.search import opensearch as osc
from app.infrastructure.vector_store import qdrant as qc
from app.infrastructure.adapters.pipeline import build_pipeline_dependencies
from app.domain.pipeline.contracts import RetrievalInput
from seed_data.demo_tenant import DEMO_TENANT_ID


async def main() -> None:
    configure_pipeline_dependencies(build_pipeline_dependencies())
    parser = argparse.ArgumentParser(description="Evaluate retrieval against golden_questions.jsonl")
    parser.add_argument("--golden-file", type=Path, default=Path("evals/golden_questions.jsonl"))
    parser.add_argument("--tenant-id", default=str(DEMO_TENANT_ID))
    parser.add_argument("--k", type=int, default=5)
    parser.add_argument("--baseline-file", type=Path)
    parser.add_argument("--write-baseline", type=Path)
    parser.add_argument("--max-drop", type=float, default=0.02)
    args = parser.parse_args()
    if args.baseline_file and not args.baseline_file.is_file():
        raise SystemExit(
            f"Baseline file not found: {args.baseline_file}. "
            "Run with --write-baseline after a successful reviewed evaluation."
        )
    cases = filter_cases_for_tenant(load_golden_questions(args.golden_file), args.tenant_id)

    async def retrieve_document_ids(query: str) -> list[str]:
        output = await run(
            RetrievalInput(
                query=query,
                tenant_id=UUID(args.tenant_id),
                visibility_allowed=["PUBLIC"],
                now_ts=datetime.now(timezone.utc).isoformat(),
                max_reformulate=1,
                audience=KnowledgeAudience.FIN,
            )
        )
        return [str(chunk.document_id) for chunk in output.chunks]

    try:
        report = await evaluate_retrieval(
            cases,
            retrieve_document_ids,
            resolve_document_ref=lambda reference: str(document_id(reference)),
            k=args.k,
        )
        if args.write_baseline:
            args.write_baseline.write_text(json.dumps({"metrics": report["metrics"]}, indent=2), encoding="utf-8")
            report["baselineWritten"] = str(args.write_baseline)
        if args.baseline_file:
            from app.application.evaluation.retrieval_runner import compare_against_baseline

            baseline = json.loads(args.baseline_file.read_text(encoding="utf-8"))
            report["releaseGate"] = compare_against_baseline(report, baseline, args.max_drop)
        print(json.dumps(report, ensure_ascii=False, indent=2))
        if args.baseline_file and not report["releaseGate"]["passed"]:
            raise SystemExit(2)
    finally:
        await osc.client.close()
        await qc.client.close()


if __name__ == "__main__":
    asyncio.run(main())
