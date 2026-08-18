"""api-contract-v0.1.md §4.4b — Draft Generation (Generator).

Model: Google Gemini (Milestone.md 1c — generator must differ from Tier B
verifier's provider, per design-criteria.md §6.0). Chunk content must be
framed explicitly as data, separate from the instruction area (§6.2).
Sentences carrying a numeric/identifier fact must not be freely written by
the model (§6.5) — quote verbatim or leave for template fill-in.
"""

from app.schemas.pipeline_io import DraftGenerationInput, DraftGenerationOutput


async def run(data: DraftGenerationInput) -> DraftGenerationOutput:
    raise NotImplementedError
