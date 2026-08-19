"""api-contract-v0.1.md §4.4a — Guardrail Mid.

Scans retrieved chunk content for injection patterns before it reaches the
Generator (§6.2). Flagged chunks are dropped, never "cleaned". If every chunk
gets flagged, treat as answerable=false (Tier C) -> escalate via §4.8.

Same pattern set as Guardrail Pre (app/pipeline/_shared.py) — same v0.1
scope note applies: regex/keyword only, no model call.
"""

from app.pipeline._shared import detect_injection_patterns
from app.schemas.pipeline_io import FlaggedChunk, GuardrailMidInput, GuardrailMidOutput


async def run(data: GuardrailMidInput) -> GuardrailMidOutput:
    safe_chunk_ids = []
    flagged = []
    for chunk in data.chunks:
        matched = detect_injection_patterns(chunk.content)
        if matched:
            flagged.append(FlaggedChunk(chunk_id=chunk.chunk_id, pattern_matched=matched[0]))
        else:
            safe_chunk_ids.append(chunk.chunk_id)

    return GuardrailMidOutput(safe_chunk_ids=safe_chunk_ids, flagged=flagged)
