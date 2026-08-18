"""api-contract-v0.1.md §4.6 — Verification, 3 tầng.

Tier A: deterministic, pure Python, no model call.
Tier B: OpenAI gpt-5-mini (Milestone.md 1c) — decorrelated from the
generator (§6.0). Sees only {claim, source_text}, never the generator's
reasoning. Called 1-1 per sentence, concurrently, no batching in v0.1.
Tier C: external signals (answerability, rerank score, self-consistency).

Escalation rule (deterministic, not a blended score — see api-contract §4.4b):
CONFLICTING on any sentence -> always through the ladder (§8.1), never
silently dropped (§6.3). UNSUPPORTED / NOT_CHECKED / Tier A fail on a single
sentence -> that sentence goes to uncovered_spans, task becomes PARTIAL;
escalate the whole task only when every sentence fails.
"""

from app.schemas.pipeline_io import (
    VerifyAInput,
    VerifyAOutput,
    VerifyBInput,
    VerifyBOutput,
    VerifyCInput,
    VerifyCOutput,
)


async def verify_a(data: VerifyAInput) -> VerifyAOutput:
    raise NotImplementedError


async def verify_b(data: VerifyBInput) -> VerifyBOutput:
    raise NotImplementedError


async def verify_c(data: VerifyCInput) -> VerifyCOutput:
    raise NotImplementedError
