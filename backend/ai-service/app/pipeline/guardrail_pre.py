"""api-contract-v0.1.md §4.1 — Guardrail Pre.

Gate: not passed -> skip Router, go straight to escalation (§4.8) with
blocked_reason.
"""

from app.schemas.pipeline_io import GuardrailPreInput, GuardrailPreOutput


async def run(data: GuardrailPreInput) -> GuardrailPreOutput:
    raise NotImplementedError
