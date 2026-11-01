"""Evaluate document image candidates against a reviewed golden suite."""

from __future__ import annotations

import argparse
import asyncio
import json
import sys
from datetime import datetime, timezone
from pathlib import Path
from uuid import UUID

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from app.application.evaluation.image_attachment_runner import (
    evaluate_image_attachments, filter_image_cases_for_tenant, image_quality_release_gate,
    load_golden_image_questions,
)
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
    parser = argparse.ArgumentParser(description="Evaluate document image attachment candidates")
    parser.add_argument("--golden-file", type=Path, required=True)
    parser.add_argument("--tenant-id", default=str(DEMO_TENANT_ID))
    parser.add_argument("--min-precision", type=float, default=0.95)
    parser.add_argument("--min-no-image-when-uncertain", type=float, default=0.95)
    parser.add_argument("--max-wrong-image-rate", type=float, default=0.05)
    args = parser.parse_args()
    cases = filter_image_cases_for_tenant(load_golden_image_questions(args.golden_file), args.tenant_id)
    if not cases:
        raise SystemExit("No image golden cases match the selected tenant")

    async def retrieve_attachment_ids(question: str) -> list[str]:
        output = await run(RetrievalInput(
            query=question, tenant_id=UUID(args.tenant_id), visibility_allowed=["PUBLIC"],
            now_ts=datetime.now(timezone.utc).isoformat(), max_reformulate=1,
            audience=KnowledgeAudience.FIN,
        ))
        return [reference.asset_id for chunk in output.chunks for reference in chunk.media_references]

    try:
        report = await evaluate_image_attachments(cases, retrieve_attachment_ids)
        report["releaseGate"] = image_quality_release_gate(
            report, min_precision=args.min_precision,
            min_no_image_when_uncertain=args.min_no_image_when_uncertain,
            max_wrong_image_rate=args.max_wrong_image_rate,
        )
        print(json.dumps(report, ensure_ascii=False, indent=2))
        if not report["releaseGate"]["passed"]:
            raise SystemExit(2)
    finally:
        await osc.client.close()
        await qc.client.close()


if __name__ == "__main__":
    asyncio.run(main())
