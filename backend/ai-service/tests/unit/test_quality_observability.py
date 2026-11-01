from datetime import datetime, timezone
from uuid import uuid4

import pytest

from app.application.observability import quality
from app.domain.channels import ChannelType
from app.domain.conversation.models import CoverageStatus, Turn, TurnStatus
from app.domain.deployment import DeploymentMode
from app.domain.observability.models import SpanType, TraceSpan
from app.domain.observability.quality import QualityReview, QualityReviewVerdict


def _turn(*, status: TurnStatus = TurnStatus.DONE, text: str = "Email me at customer@example.com") -> Turn:
    now = datetime.now(timezone.utc)
    return Turn(
        id=uuid4(), conversation_id="conversation-1", contact_id="contact-1",
        tenant_id=uuid4(), bot_version_id=uuid4(), deployment_mode=DeploymentMode.SHADOW,
        channel_type=ChannelType.WEB_WIDGET, inbound_message_id="message-1", input_text=text,
        status=status, coverage_status=CoverageStatus.COMPLETE, started_at=now, updated_at=now,
    )


def _span(turn: Turn, *, citations: list[str] | None = None) -> TraceSpan:
    return TraceSpan(
        id=uuid4(), trace_id=turn.id, turn_id=turn.id, tenant_id=turn.tenant_id,
        bot_version_id=turn.bot_version_id, span_type=SpanType.GENERATE,
        output_summary={"citedChunkIds": citations or []}, input_tokens=20, output_tokens=5,
        latency_ms=125, started_at=turn.started_at,
    )


@pytest.mark.asyncio
async def test_quality_item_redacts_pii_and_reports_grounding(monkeypatch):
    turn = _turn()
    span = _span(turn, citations=[str(uuid4())])

    result = quality._item(turn, {"citation_count": 1, "latency_ms": span.latency_ms})

    assert result.query_preview == "Email me at [EMAIL]"
    assert result.grounded is True
    assert result.citation_count == 1
    assert result.latency_ms == 125


@pytest.mark.asyncio
async def test_quality_response_page_uses_opaque_cursor(monkeypatch):
    turns = [_turn(text=f"Question {index}") for index in range(3)]

    async def list_turns(*_args, **_kwargs): return turns
    async def summaries(*_args): return {}
    monkeypatch.setattr(quality.conversation_state_store, "list_tenant_turns", list_turns)
    monkeypatch.setattr(quality.trace_store, "summarize_traces", summaries)

    page = await quality.list_responses(turns[0].tenant_id, limit=2, cursor=None, status=None, conversation_id=None)

    assert len(page.items) == 2
    assert page.has_more is True
    assert page.next_cursor
    assert quality.decode_cursor(page.next_cursor) == (turns[1].started_at, turns[1].id)


@pytest.mark.asyncio
async def test_quality_overview_normalizes_legacy_naive_mongo_datetimes(monkeypatch):
    aware_turn = _turn()
    legacy_turn = aware_turn.model_copy(update={
        "started_at": aware_turn.started_at.replace(tzinfo=None),
        "updated_at": aware_turn.updated_at.replace(tzinfo=None),
    })
    # Re-validation models the persistence mapper reading legacy BSON values.
    normalized_turn = Turn.model_validate(legacy_turn.model_dump())

    async def aggregate(*_args, **_kwargs):
        return {"total": 1, "answered": 1, "handoff": 0, "clarification": 0, "failed": 0}
    async def grounded(*_args, **_kwargs): return 0
    async def count_flagged(*_args, **_kwargs): return 0
    monkeypatch.setattr(quality.conversation_state_store, "aggregate_quality_overview", aggregate)
    monkeypatch.setattr(quality.quality_review_store, "count_flagged", count_flagged)
    monkeypatch.setattr(quality.trace_store, "count_grounded_done_turns", grounded)

    result = await quality.overview(normalized_turn.tenant_id, 7)

    assert result.total_turns == 1
    assert normalized_turn.started_at.tzinfo is not None


@pytest.mark.asyncio
async def test_golden_draft_requires_correct_review_and_resolves_documents(monkeypatch):
    turn = _turn(text="My email is user@example.com. What is the return policy?")
    chunk_id, document_id, golden_id = uuid4(), uuid4(), uuid4()
    span = _span(turn, citations=[str(chunk_id)])
    review = QualityReview(
        tenant_id=turn.tenant_id, trace_id=turn.id, verdict=QualityReviewVerdict.CORRECT,
        reviewed_by="owner-1", reviewed_at=turn.started_at,
    )

    async def get_turn(*_args): return turn
    async def get_review(*_args): return review
    async def get_span(*_args): return span
    async def get_points(*_args): return [{"id": str(chunk_id), "document_id": str(document_id)}]
    captured = {}

    async def create_golden(**kwargs):
        captured.update(kwargs)
        return type("Golden", (), {"id": golden_id})()

    async def attach(*_args): return review
    monkeypatch.setattr(quality.conversation_state_store, "get_turn", get_turn)
    monkeypatch.setattr(quality.quality_review_store, "get", get_review)
    monkeypatch.setattr(quality.trace_store, "get_generation_span", get_span)
    monkeypatch.setattr(quality.qdrant, "get_by_ids", get_points)
    monkeypatch.setattr(quality.test_lab_store, "create_golden_from_trace", create_golden)
    monkeypatch.setattr(quality.quality_review_store, "attach_golden_case", attach)

    result = await quality.create_golden_draft(turn.tenant_id, turn.id, "owner-1")

    assert result.id == golden_id
    assert captured["question"] == "My email is [EMAIL] What is the return policy?"
    assert captured["expected_chunk_ids"] == [chunk_id]
    assert captured["expected_document_ids"] == [document_id]
