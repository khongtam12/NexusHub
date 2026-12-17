"""Read-only benchmark: same retrieval and Verify C as live, Test Lab for draft/verification.

No conversation events, delivery, or Test Lab run persistence. One retrieval and
at most one generation per case; replay threshold decisions over those results.
"""
from __future__ import annotations

import argparse
import asyncio
import json
import math
import re
import sys
from datetime import datetime, timezone
from pathlib import Path
from uuid import UUID

THRESHOLDS = (0.30, 0.35, 0.40, 0.45, 0.50)


def parse_cases(raw):
    cases = []
    for line in raw.splitlines():
        if not line.strip() or line.startswith("#"):
            continue
        split, case_id, expected, source, facts, question = line.split("|", 5)
        if expected not in {"ANSWER", "HANDOFF", "CLARIFY"} or split not in {"calibration", "holdout"}:
            raise ValueError(f"Invalid case: {case_id}")
        if expected == "ANSWER" and (not source or not facts):
            raise ValueError(f"Missing evidence rubric: {case_id}")
        cases.append(dict(split=split, id=case_id, expected=expected, source=source,
                          facts=facts.split(";;") if facts else [], question=question))
    if not cases or len({row["id"] for row in cases}) != len(cases):
        raise ValueError("Missing or duplicate cases")
    return cases


def summarize(rows, threshold, passed_ids):
    result = dict(binary_cases=0, errors=0, gate_blocks=0, correct_answers=0,
                  rubric_mismatch_answers=0, missed_answerable=0, correct_deferrals=0,
                  clarify_cases=0, clarify_gate_passes=0, clarify_preview_answers=0)
    for row in rows:
        if row.get("error"):
            result["errors"] += 1
            continue
        passed = row["id"] in passed_ids
        if row["expected"] == "CLARIFY":
            result["clarify_cases"] += 1
            result["clarify_gate_passes"] += passed
            result["clarify_preview_answers"] += passed and row.get("outcome") == "ANSWER"
            continue  # Test Lab does not reproduce the live clarification ladder.
        result["binary_cases"] += 1
        result["gate_blocks"] += not passed
        answer = passed and row.get("outcome") == "ANSWER"
        if answer and row["expected"] == "ANSWER" and row.get("rubric_pass"):
            result["correct_answers"] += 1
        elif answer:
            result["rubric_mismatch_answers"] += 1
        elif row["expected"] == "ANSWER":
            result["missed_answerable"] += 1
        else:
            result["correct_deferrals"] += 1
    return {"threshold": threshold, **result}


async def lexical_preflight(tenant, cases):
    """Search only local OpenSearch; these are not the hybrid rerank scores."""
    from urllib.parse import urlsplit

    from app.application.knowledge.indexer import SEARCH_INDEX_NAME
    from app.config.settings import settings
    from app.domain.channels import KnowledgeAudience
    from app.domain.knowledge.access import KnowledgeScope
    from app.infrastructure.search import opensearch

    if urlsplit(settings.opensearch_url).hostname not in {"opensearch", "127.0.0.1", "localhost", "::1"}:
        raise RuntimeError("Lexical preflight requires a local OpenSearch address")
    now = datetime.now(timezone.utc).isoformat()
    rows = []
    try:
        for case in cases:
            chunks = await opensearch.search(
                SEARCH_INDEX_NAME, case["question"], str(tenant),
                [v.value for v in KnowledgeScope.CUSTOMER_FIN.visibility], now,
                limit=5, audience=KnowledgeAudience.FIN,
            )
            titles = list(dict.fromkeys(c["title"] for c in chunks))
            rows.append(dict(id=case["id"], split=case["split"], expected=case["expected"],
                             hits=len(chunks), source_found=case["source"] in titles))
    finally:
        await opensearch.close()
    return {"mode": "lexical_active_flags_no_provider", "index": SEARCH_INDEX_NAME, "rows": rows}


async def run(tenant, cases, *, concurrency=2, case_delay=0.0):
    import httpx

    from app.application import test_lab
    from app.application.pipeline import retrieval, verification
    from app.application.ports.pipeline import configure_pipeline_dependencies
    from app.bot_version import get_active_bot_version
    from app.config.settings import settings
    from app.domain.channels import KnowledgeAudience
    from app.domain.evaluation.test_lab import TestLabRunSpec
    from app.domain.knowledge.access import KnowledgeScope
    from app.domain.pipeline.contracts import GuardrailPreInput, RetrievalInput, VerifyCInput
    from app.domain.pipeline import guardrail_pre
    from app.infrastructure.adapters.pipeline import build_pipeline_dependencies
    from app.infrastructure.llm import gateway
    from seed_data.confidence_thresholds import CONFIDENCE_THRESHOLDS_DEFAULT_CONSERVATIVE

    deps = build_pipeline_dependencies()
    configure_pipeline_dependencies(deps)
    active = await deps.knowledge_generations.get_active(str(tenant), deps.embedding_profile_id)
    if active is None:
        raise RuntimeError("No active knowledge generation; cannot compare thresholds reliably")
    bot = await get_active_bot_version(tenant)
    generation_id = UUID(str(active.id))
    now = datetime.now(timezone.utc)
    baseline = CONFIDENCE_THRESHOLDS_DEFAULT_CONSERVATIVE["ANSWERABILITY"]
    thresholds = sorted({*THRESHOLDS, baseline})
    limiter = asyncio.Semaphore(concurrency)

    async def one(case):
        async with limiter:
            row = dict(case)
            try:
                pre = await guardrail_pre.run(GuardrailPreInput(
                    turn_raw_text=case["question"], contact_id="offline-benchmark",
                    tenant_id=tenant, rate_limit_counters={},
                ))
                if not pre.passed:
                    raise ValueError("Benchmark question blocked before retrieval")
                found = await retrieval.run(RetrievalInput(
                    query=pre.redacted_text, tenant_id=tenant, audience=KnowledgeAudience.FIN,
                    visibility_allowed=KnowledgeScope.CUSTOMER_FIN.visibility,
                    now_ts=now, max_reformulate=bot.runtime_limits.max_retrieval_reformulate,
                    knowledge_generation_id=generation_id,
                ))
                score = found.chunks[0].rerank_score if found.chunks else None
                if score is not None and not math.isfinite(score):
                    raise ValueError("Invalid retrieval score")
                row.update(score=score, retrieved_titles=list(dict.fromkeys(c.title for c in found.chunks)))
                row["passes"] = [t for t in thresholds if score is not None and (
                    await verification.verify_c(VerifyCInput(
                        query=pre.redacted_text, top_chunk_rerank_score=score, threshold=t,
                        generated_answer_variants=None,
                    ))).answerable]
                if row["passes"]:
                    preview = await test_lab.run(tenant, TestLabRunSpec(
                        question=case["question"], knowledge_generation_id=generation_id,
                        prompt_version_id=bot.prompt_version_id, policy_version_id=bot.policy_version_id,
                    ), retrieved_for_benchmark=found)
                    row.update(outcome=preview.outcome.value, reason=preview.reason, answer=preview.answer,
                               cited_titles=[c.title for c in preview.citations])
                    row["rubric_pass"] = (
                        case["expected"] == "ANSWER" and case["source"] in row["cited_titles"]
                        and all(re.search(pattern, preview.answer or "", re.I) for pattern in case["facts"])
                    )
                else:
                    row.update(outcome="GATE_BLOCKED", reason="no_chunks" if score is None else "score_below_all_thresholds")
            except Exception as exc:
                row["error"] = type(exc).__name__
                if isinstance(exc, httpx.HTTPStatusError):
                    row["http_status"] = exc.response.status_code
                    row["http_host"] = exc.request.url.host
            if case_delay:
                await asyncio.sleep(case_delay)
            print(f"benchmark case={case['id']} outcome={row.get('outcome', row.get('error'))}",
                  file=sys.stderr, flush=True)
            return row

    rows = await asyncio.gather(*(one(case) for case in cases))
    metrics = {
        split: [summarize([r for r in rows if r["split"] == split], t,
                          {r["id"] for r in rows if t in r.get("passes", [])}) for t in thresholds]
        for split in ("calibration", "holdout")
    }
    candidate = None
    calibration = metrics["calibration"]
    if calibration and all(m["binary_cases"] and not m["errors"] for m in calibration):
        candidate = min(calibration, key=lambda m: (m["rubric_mismatch_answers"],
                        -m["correct_answers"], abs(m["threshold"] - baseline)))["threshold"]
    profiles = {role.value: [provider.value, model]
                for role, (provider, model) in gateway.ROLE_CONFIG.items()}
    return dict(measured_at=now.isoformat(), baseline=baseline, calibration_candidate=candidate,
                generation_id=str(generation_id), retrieval_mode=settings.retrieval_mode,
                prompt_version_id=str(bot.prompt_version_id) if bot.prompt_version_id else None,
                policy_version_id=str(bot.policy_version_id) if bot.policy_version_id else None,
                embedding_profile=deps.embedding_profile_id, profiles=profiles, metrics=metrics, rows=rows)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("tenant", type=UUID)
    parser.add_argument("cases", type=Path)
    parser.add_argument("--concurrency", type=int, default=2)
    parser.add_argument("--case-delay", type=float, default=0.0, help="Seconds to wait between cases in each worker")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--lexical-only", action="store_true", help="Check local index without calling AI providers (default)")
    mode.add_argument("--with-providers", action="store_true",
                      help="Opt in to sending benchmark questions and retrieved excerpts to configured providers")
    args = parser.parse_args()
    if args.concurrency < 1 or not math.isfinite(args.case_delay) or args.case_delay < 0:
        parser.error("concurrency must be positive and case-delay must be finite and nonnegative")
    cases = parse_cases(args.cases.read_text(encoding="utf-8"))
    job = (run(args.tenant, cases, concurrency=args.concurrency, case_delay=args.case_delay)
           if args.with_providers else lexical_preflight(args.tenant, cases))
    print(json.dumps(asyncio.run(job),
                     ensure_ascii=True, indent=2))


if __name__ == "__main__":
    main()
