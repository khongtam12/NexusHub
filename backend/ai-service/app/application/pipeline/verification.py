

from __future__ import annotations

import json
from datetime import datetime, timezone
from typing import Any
from uuid import UUID

from app.application.ports.pipeline import LlmPortError, get_pipeline_dependencies
from app.domain.pipeline._shared import extract_numbers, parse_ts
from app.domain.evaluation.models import VerifierVerdict
from app.domain.pipeline.contracts import (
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











    all_cited = all(len(s.cited_chunk_ids) > 0 for s in data.draft_sentences)

    chunks_by_id: dict[UUID, RetrievedChunk] = {c.chunk_id: c for c in data.source_chunks}
    cited_ids = {cid for s in data.draft_sentences for cid in s.cited_chunk_ids}
    citation_ids_valid = all(cid in chunks_by_id for cid in cited_ids)

    if data.tool_result_literal:
        draft_numbers = {n for s in data.draft_sentences for n in extract_numbers(s.text)}
        literal_numbers = _flatten_literal_numbers(data.tool_result_literal)
        literal_number_match = draft_numbers <= literal_numbers
    else:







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




    try:
        raw = await get_pipeline_dependencies().llm.verify_claim(data.claim, data.source_text)
        parsed = json.loads(raw)
        verdict = VerifierVerdict(parsed["verdict"])
        reason = parsed.get("reason", "")
    except (LlmPortError, json.JSONDecodeError, KeyError, ValueError) as exc:
        return VerifyBOutput(verdict=VerifierVerdict.NOT_CHECKED, reason=str(exc))

    return VerifyBOutput(verdict=verdict, reason=reason)


def _self_consistency(variants: list[str]) -> float:
   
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
