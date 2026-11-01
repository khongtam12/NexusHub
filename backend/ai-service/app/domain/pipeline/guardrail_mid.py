

from app.domain.pipeline._shared import detect_injection_patterns
from app.domain.pipeline.contracts import FlaggedChunk, GuardrailMidInput, GuardrailMidOutput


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
