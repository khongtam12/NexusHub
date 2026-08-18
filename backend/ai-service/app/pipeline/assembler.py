"""api-contract-v0.1.md §4.9 — Assembler + Render.

Consistency check is deterministic code, never a same-class LLM call (§6.8):
every task appears exactly once, no two conflicting numeric facts, every
citation still valid/in-date after assembly, uncovered_spans stated
explicitly. Numeric/identifier facts are filled from
ToolDefinition.response_schema via template — the model only writes
connecting sentences (§6.5).

v0.1 scope note: this module covers the consistency check + a purely
mechanical merge (build-plan-v0.1.md task 1.2, Phase 1 — no LLM/API key
available yet). `result_or_hedge` per task is assumed already rendered
upstream (template for facts, per §6.5); `run` only concatenates and states
uncovered_spans explicitly. A real "connecting sentence" LLM pass belongs to
a later phase once the Generator exists — not invented here.
"""

from __future__ import annotations

from datetime import datetime, timezone
from uuid import UUID

from app.pipeline._shared import extract_numbers, parse_ts
from app.schemas.pipeline_io import AssemblerInput, AssemblerOutput


class AssemblerConsistencyError(Exception):
    """A deterministic §6.8 invariant was violated.

    Always a bug upstream (duplicate task in the merge set, or two tasks
    asserting different numbers from the same source chunk) — never a soft
    gate outcome. The Orchestrator should treat this as a system error (log
    + escalate), not attempt to render a partial answer from an inconsistent
    merge.
    """


async def run(data: AssemblerInput) -> AssemblerOutput:
    seen_task_ids: set[UUID] = set()
    for t in data.tasks:
        if t.task_id in seen_task_ids:
            raise AssemblerConsistencyError(
                f"task {t.task_id} appears more than once in the merge set"
            )
        seen_task_ids.add(t.task_id)

    # Same cited chunk, disjoint numbers asserted from it -> contradiction.
    # Disjoint (not just "not equal") so an incidental extra number in one
    # task's text (e.g. a stray "tháng 7") doesn't false-positive as long as
    # the two tasks still agree on at least one shared figure.
    numbers_by_chunk: dict[UUID, tuple[UUID, set[str]]] = {}
    per_task_numbers: dict[UUID, set[str]] = {
        t.task_id: extract_numbers(t.result_or_hedge) for t in data.tasks
    }
    for t in data.tasks:
        task_numbers = per_task_numbers[t.task_id]
        for c in t.citations:
            prior = numbers_by_chunk.get(c.chunk_id)
            if prior is None:
                numbers_by_chunk[c.chunk_id] = (t.task_id, task_numbers)
                continue
            prior_task_id, prior_numbers = prior
            if prior_numbers and task_numbers and prior_numbers.isdisjoint(task_numbers):
                raise AssemblerConsistencyError(
                    f"task {prior_task_id} and task {t.task_id} assert conflicting "
                    f"numbers from the same source chunk {c.chunk_id}: "
                    f"{sorted(prior_numbers)} vs {sorted(task_numbers)}"
                )

    now = datetime.now(timezone.utc)
    citations_rendered: list[UUID] = []
    seen_chunk_ids: set[UUID] = set()
    for t in data.tasks:
        for c in t.citations:
            if c.chunk_id in seen_chunk_ids:
                continue
            seen_chunk_ids.add(c.chunk_id)
            if c.effective_to is not None and parse_ts(c.effective_to) < now:
                continue  # expired after assembly -> dropped, not an error
            citations_rendered.append(c.chunk_id)

    per_task_status_shown = {str(t.task_id): t.status for t in data.tasks}

    parts = [t.result_or_hedge for t in data.tasks if t.result_or_hedge]
    if data.uncovered_spans:
        joined = "; ".join(data.uncovered_spans)
        parts.append(f"Mình chưa xử lý được phần: {joined}.")
    final_text = " ".join(parts)

    return AssemblerOutput(
        final_text=final_text,
        per_task_status_shown=per_task_status_shown,
        citations_rendered=citations_rendered,
    )
