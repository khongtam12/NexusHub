"""api-contract-v0.1.md §4.9 — Assembler + Render.

Consistency check is deterministic code, never a same-class LLM call (§6.8):
every task appears exactly once, no two conflicting numeric facts, every
citation still valid/in-date after assembly, uncovered_spans stated
explicitly. Numeric/identifier facts are filled from
ToolDefinition.response_schema via template — the model only writes
connecting sentences (§6.5).
"""

from app.schemas.pipeline_io import AssemblerInput, AssemblerOutput


async def run(data: AssemblerInput) -> AssemblerOutput:
    raise NotImplementedError
