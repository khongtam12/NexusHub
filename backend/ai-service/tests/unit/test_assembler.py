"""Unit tests for the Assembler consistency check (app/pipeline/assembler.py).

Covers the acceptance criteria from build-plan-v0.1.md task 1.2:
- 2 task trùng id -> lỗi
- 2 fact số mâu thuẫn -> lỗi
- citation hết hạn sau khi ghép -> bị loại
Plus the happy path, since it's the other half of the same contract
(api-contract-v0.1.md §4.9, design-criteria.md §6.8).
"""

import pytest
from uuid import uuid4

from app.domain.pipeline.assembler import AssemblerConsistencyError, run
from app.domain.pipeline.contracts import AssemblerInput, CitationForAssembly, TaskResultForAssembly


def _task(task_id=None, status="DONE", text="", citations=None) -> TaskResultForAssembly:
    return TaskResultForAssembly(
        task_id=task_id or uuid4(),
        status=status,
        result_or_hedge=text,
        citations=citations or [],
    )


async def test_duplicate_task_id_raises():
    shared_id = uuid4()
    data = AssemblerInput(
        tasks=[_task(task_id=shared_id, text="A"), _task(task_id=shared_id, text="B")],
        uncovered_spans=[],
    )

    with pytest.raises(AssemblerConsistencyError):
        await run(data)


async def test_conflicting_numbers_from_same_chunk_raises():
    chunk_id = uuid4()
    citation = CitationForAssembly(chunk_id=chunk_id, effective_to=None)
    data = AssemblerInput(
        tasks=[
            _task(text="Gói Pro giá 490k.", citations=[citation]),
            _task(text="Gói Pro giá 470k.", citations=[citation]),
        ],
        uncovered_spans=[],
    )

    with pytest.raises(AssemblerConsistencyError):
        await run(data)


async def test_same_chunk_consistent_numbers_does_not_raise():
    chunk_id = uuid4()
    citation = CitationForAssembly(chunk_id=chunk_id, effective_to=None)
    data = AssemblerInput(
        tasks=[
            _task(text="Gói Pro giá 490k.", citations=[citation]),
            _task(text="Xác nhận lại: 490k mỗi tháng.", citations=[citation]),
        ],
        uncovered_spans=[],
    )

    result = await run(data)

    assert chunk_id in result.citations_rendered


async def test_expired_citation_dropped_not_raised():
    valid_chunk = uuid4()
    expired_chunk = uuid4()
    data = AssemblerInput(
        tasks=[
            _task(
                text="Chính sách hiện hành.",
                citations=[CitationForAssembly(chunk_id=valid_chunk, effective_to="2099-01-01T00:00:00Z")],
            ),
            _task(
                text="Chính sách cũ.",
                citations=[CitationForAssembly(chunk_id=expired_chunk, effective_to="2020-01-01T00:00:00Z")],
            ),
        ],
        uncovered_spans=[],
    )

    result = await run(data)

    assert valid_chunk in result.citations_rendered
    assert expired_chunk not in result.citations_rendered


async def test_uncovered_spans_stated_explicitly_in_final_text():
    data = AssemblerInput(
        tasks=[_task(status="DONE", text="Gói Pro giá 490k.")],
        uncovered_spans=["đổi email nhận thông báo"],
    )

    result = await run(data)

    assert "Gói Pro giá 490k." in result.final_text
    assert "đổi email nhận thông báo" in result.final_text


async def test_per_task_status_shown_covers_every_task_exactly_once():
    t1 = _task(status="DONE", text="A")
    t2 = _task(status="ESCALATED", text="")
    data = AssemblerInput(tasks=[t1, t2], uncovered_spans=[])

    result = await run(data)

    assert result.per_task_status_shown == {
        str(t1.task_id): "DONE",
        str(t2.task_id): "ESCALATED",
    }
