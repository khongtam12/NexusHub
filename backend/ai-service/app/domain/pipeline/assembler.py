
from __future__ import annotations

from datetime import datetime, timezone
from uuid import UUID

from app.domain.pipeline._shared import extract_numbers, parse_ts
from app.domain.pipeline.contracts import AssemblerInput, AssemblerOutput


class AssemblerConsistencyError(Exception):
    """A deterministic §6.8 invariant was violated.

    Always a bug upstream (duplicate task in the merge set, or two tasks
    asserting different numbers from the same source chunk) — never a soft
    gate outcome. The Orchestrator should treat this as a system error (log
    + escalate), not attempt to render a partial answer from an inconsistent
    merge.
    """


def render_reply(parts: list[str], uncovered_spans: list[str]) -> str:
    """Render already-approved reply parts and any explicitly unresolved intent."""
    rendered = list(parts)
    if uncovered_spans:
        joined = "; ".join(uncovered_spans)
        rendered.append(f"Mình chưa xử lý được phần: {joined}.")
    return " ".join(rendered)


async def run(data: AssemblerInput) -> AssemblerOutput:
    seen_task_ids: set[UUID] = set()
    for t in data.tasks:
        if t.task_id in seen_task_ids:
            raise AssemblerConsistencyError(
                f"task {t.task_id} appears more than once in the merge set"
            )
        seen_task_ids.add(t.task_id)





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
                continue
            citations_rendered.append(c.chunk_id)

    cited_chunk_ids = set(citations_rendered)
    attachments = []
    seen_asset_ids: set[str] = set()
    for task in data.tasks:
        for attachment in task.attachments:
            if attachment.source_chunk_id not in cited_chunk_ids or attachment.asset_id in seen_asset_ids:
                continue
            seen_asset_ids.add(attachment.asset_id)
            attachments.append(attachment)

    per_task_status_shown = {str(t.task_id): t.status for t in data.tasks}

    parts = [t.result_or_hedge for t in data.tasks if t.result_or_hedge]
    final_text = render_reply(parts, data.uncovered_spans)

    return AssemblerOutput(
        final_text=final_text,
        per_task_status_shown=per_task_status_shown,
        citations_rendered=citations_rendered,
        attachments=attachments,
    )
