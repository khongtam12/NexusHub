"""api-contract-v0.1.md §4.4a — Guardrail Mid.

Scans retrieved chunk content for injection patterns before it reaches the
Generator (§6.2). Flagged chunks are dropped, never "cleaned". If every chunk
gets flagged, treat as answerable=false (Tier C) -> escalate via §4.8.
"""

from app.schemas.pipeline_io import GuardrailMidInput, GuardrailMidOutput


async def run(data: GuardrailMidInput) -> GuardrailMidOutput:
    raise NotImplementedError
