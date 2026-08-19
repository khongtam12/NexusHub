"""api-contract-v0.1.md §4.6 — Verification, 3 tầng.

Tier A: deterministic, pure Python, no model call.
Tier B: whichever provider `llm_gateway.ROLE_CONFIG[Role.VERIFIER]` names
(currently Google `gemini-2.5-flash`, Milestone.md 1g) — decorrelated from
the generator (§6.0: ROLE_CONFIG enforces Generator/Verifier stay on
different providers; this module just calls `llm_gateway.verify_claim()`
and never hardcodes which one). Sees only {claim, source_text}, never the
generator's reasoning. Called 1-1 per sentence, concurrently, no batching
in v0.1.
Tier C: external signals (answerability, rerank score, self-consistency).

Escalation rule (deterministic, not a blended score — see api-contract §4.4b):
CONFLICTING on any sentence -> always through the ladder (§8.1), never
silently dropped (§6.3). UNSUPPORTED / NOT_CHECKED / Tier A fail on a single
sentence -> that sentence goes to uncovered_spans, task becomes PARTIAL;
escalate the whole task only when every sentence fails.
"""

from __future__ import annotations

import json
from datetime import datetime, timezone
from typing import Any
from uuid import UUID

import httpx

from app.clients import llm_gateway
from app.pipeline._shared import extract_numbers, parse_ts
from app.schemas.entities import VerifierVerdict
from app.schemas.pipeline_io import (
    RetrievedChunk,
    VerifyAInput,
    VerifyAOutput,
    VerifyBInput,
    VerifyBOutput,
    VerifyCInput,
    VerifyCOutput,
)


def _flatten_literal_numbers(value: Any) -> set[str]:
    if isinstance(value, bool):
        return set()
    if isinstance(value, (int, float)):
        return {str(int(value)) if float(value).is_integer() else str(value)}
    if isinstance(value, str):
        return extract_numbers(value)
    if isinstance(value, dict):
        return {n for v in value.values() for n in _flatten_literal_numbers(v)}
    if isinstance(value, (list, tuple)):
        return {n for v in value for n in _flatten_literal_numbers(v)}
    return set()


async def verify_a(data: VerifyAInput) -> VerifyAOutput:
    # Decision (2026-08-18, build-plan-v0.1.md task 1.1 — final for v0.1, not
    # a stopgap): every sentence must carry a citation, no "connector
    # sentence" exception. api-contract §4.4b's looser wording ("câu nối
    # thuần tuý thì cited_chunk_ids=[] hợp lệ") would require the Generator
    # to self-declare which sentences are claims — that reopens exactly the
    # "don't trust the LLM's self-report" hole Tier A exists to close
    # (design-criteria.md §5.7). Matches the stricter original wording in
    # design-criteria.md §6.4 ("code kiểm mọi câu có citation"). If ever
    # loosened, it must be via a deterministic code-side classifier, never a
    # generator-supplied flag — revisit at task 3.5 once real generator
    # output exists to design the classifier against.
    all_cited = all(len(s.cited_chunk_ids) > 0 for s in data.draft_sentences)

    chunks_by_id: dict[UUID, RetrievedChunk] = {c.chunk_id: c for c in data.source_chunks}
    cited_ids = {cid for s in data.draft_sentences for cid in s.cited_chunk_ids}
    citation_ids_valid = all(cid in chunks_by_id for cid in cited_ids)

    if data.tool_result_literal:
        draft_numbers = {n for s in data.draft_sentences for n in extract_numbers(s.text)}
        literal_numbers = _flatten_literal_numbers(data.tool_result_literal)
        literal_number_match = draft_numbers <= literal_numbers
    else:
        # track=info has no tool_result_literal — api-contract §4.4b still
        # requires numbers be "trích nguyên văn từ chunk", so check each
        # sentence's numbers against the content of the chunk(s) *that
        # sentence itself* cites (not the whole source_chunks pool — a
        # sentence shouldn't be excused by a number that only appears in an
        # unrelated chunk it didn't cite). Gap found planning task 3.5,
        # fixed here since it's Tier A's job, not Generation's.
        literal_number_match = True
        for s in data.draft_sentences:
            sentence_numbers = extract_numbers(s.text)
            if not sentence_numbers:
                continue
            cited_content = " ".join(
                chunks_by_id[cid].content for cid in s.cited_chunk_ids if cid in chunks_by_id
            )
            if not sentence_numbers <= extract_numbers(cited_content):
                literal_number_match = False
                break

    now = datetime.now(timezone.utc)
    all_sources_in_date = True
    for cid in cited_ids:
        chunk = chunks_by_id.get(cid)
        if chunk is None or chunk.effective_to is None:
            continue
        if parse_ts(chunk.effective_to) < now:
            all_sources_in_date = False
            break

    return VerifyAOutput(
        all_cited=all_cited,
        citation_ids_valid=citation_ids_valid,
        literal_number_match=literal_number_match,
        all_sources_in_date=all_sources_in_date,
    )


async def verify_b(data: VerifyBInput) -> VerifyBOutput:
    # NOT_CHECKED is never model-generated (api-contract §4.6 Tier B) — code
    # assigns it when the verifier call itself fails, and the caller treats
    # it fail-closed like UNSUPPORTED. This is the contract's anticipated
    # failure path, not defensive over-catching.
    try:
        raw = await llm_gateway.verify_claim(data.claim, data.source_text)
        parsed = json.loads(raw)
        verdict = VerifierVerdict(parsed["verdict"])
        reason = parsed.get("reason", "")
    except (httpx.HTTPError, json.JSONDecodeError, KeyError, ValueError) as exc:
        return VerifyBOutput(verdict=VerifierVerdict.NOT_CHECKED, reason=str(exc))

    return VerifyBOutput(verdict=verdict, reason=reason)


def _self_consistency(variants: list[str]) -> float:
    """Fraction of variants that assert the same numbers as the first one.
    Dormant in v0.1 practice — Generation (§4.4b) only ever runs once per
    task, so `generated_answer_variants` will normally be empty/None; this
    exists to satisfy the contract shape if a caller ever does pass
    variants (design-criteria.md §6.4 Tier C: reserved for tier-cao or
    grey-zone cases, neither of which v0.1 exercises)."""
    if len(variants) < 2:
        return 1.0
    reference = extract_numbers(variants[0])
    agreements = sum(1 for v in variants[1:] if extract_numbers(v) == reference)
    return agreements / (len(variants) - 1)


async def verify_c(data: VerifyCInput) -> VerifyCOutput:
    answerable = data.top_chunk_rerank_score >= data.threshold

    self_consistency_score = None
    if data.generated_answer_variants:
        self_consistency_score = _self_consistency(data.generated_answer_variants)

    return VerifyCOutput(answerable=answerable, self_consistency_score=self_consistency_score)
