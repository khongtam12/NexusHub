from __future__ import annotations

import base64
import asyncio
import json
from datetime import datetime, timedelta, timezone
from uuid import UUID

from app.api.contracts.quality import (
    QualityMetric,
    QualityOverviewResponse,
    QualityResponseDetail,
    QualityResponseItem,
    QualityResponsePage,
    QualityReviewResponse, TraceSpanResponse,
)
from app.domain.conversation.models import Turn, TurnStatus
from app.domain.pipeline.guardrail_pre import redact_pii
from app.infrastructure.observability import trace_store
from app.infrastructure.persistence import conversation_state_store
from app.infrastructure.persistence import quality_review_store, test_lab_store
from app.infrastructure.vector_store import qdrant
from app.application.knowledge.indexer import VECTOR_COLLECTION_NAME
from app.domain.evaluation.test_lab import (
    GoldenExpectedSource,
    GoldenSourceRequirement,
    GoldenSourceVersionMode,
    TestLabOutcome,
)
from app.domain.observability.quality import QualityReviewVerdict


def _encode_cursor(value: datetime, trace_id: UUID) -> str:
    payload = json.dumps({"at": value.isoformat(), "id": str(trace_id)}, separators=(",", ":"))
    return base64.urlsafe_b64encode(payload.encode()).decode().rstrip("=")


def decode_cursor(value: str | None) -> tuple[datetime, UUID] | None:
    if not value:
        return None
    try:
        padded = value + "=" * (-len(value) % 4)
        payload = json.loads(base64.urlsafe_b64decode(padded).decode())
        decoded = datetime.fromisoformat(payload["at"])
        normalized = decoded.replace(tzinfo=timezone.utc) if decoded.tzinfo is None else decoded.astimezone(timezone.utc)
        return normalized, UUID(payload["id"])
    except (KeyError, TypeError, ValueError, UnicodeDecodeError, json.JSONDecodeError):
        raise ValueError("Invalid quality response cursor") from None


def _item(turn: Turn, summary: dict[str, int] | None = None) -> QualityResponseItem:
    summary = summary or {}
    citation_count = int(summary.get("citation_count", 0))
    redacted, _ = redact_pii(turn.input_text)
    return QualityResponseItem(
        traceId=turn.id,
        turnId=turn.id,
        conversationId=turn.conversation_id,
        queryPreview=redacted[:240],
        status=turn.status,
        coverageStatus=turn.coverage_status,
        deploymentMode=turn.deployment_mode,
        channelType=turn.channel_type,
        grounded=turn.status is TurnStatus.DONE and citation_count > 0,
        citationCount=citation_count,
        latencyMs=int(summary.get("latency_ms", 0)),
        startedAt=turn.started_at,
    )


async def list_responses(
    tenant_id: UUID,
    *,
    limit: int,
    cursor: str | None,
    status: str | None,
    conversation_id: str | None,
    deployment_mode: str | None = None,
    channel_type: str | None = None,
    started_from: datetime | None = None,
    started_to: datetime | None = None,
) -> QualityResponsePage:
    turns = await conversation_state_store.list_tenant_turns(
        tenant_id,
        limit=limit + 1,
        before=decode_cursor(cursor),
        status=status,
        conversation_id=conversation_id,
        deployment_mode=deployment_mode,
        channel_type=channel_type,
        started_from=started_from,
        started_to=started_to,
    )
    has_more = len(turns) > limit
    visible = turns[:limit]
    summaries = await trace_store.summarize_traces(tenant_id, [turn.id for turn in visible])
    return QualityResponsePage(
        items=[_item(turn, summaries.get(turn.id)) for turn in visible],
        nextCursor=_encode_cursor(visible[-1].started_at, visible[-1].id) if has_more and visible else None,
        hasMore=has_more,
    )


def _metric(numerator: int, denominator: int) -> QualityMetric:
    return QualityMetric(
        value=round((numerator / denominator * 100) if denominator else 0.0, 1),
        numerator=numerator,
        denominator=denominator,
    )


async def overview(tenant_id: UUID, window_days: int) -> QualityOverviewResponse:
    cutoff = datetime.now(timezone.utc) - timedelta(days=window_days)
    counts, grounded, flagged_reviews = await asyncio.gather(
        conversation_state_store.aggregate_quality_overview(tenant_id, cutoff),
        trace_store.count_grounded_done_turns(tenant_id, cutoff),
        quality_review_store.count_flagged(tenant_id, reviewed_from=cutoff),
    )
    total = counts["total"]
    return QualityOverviewResponse(
        windowDays=window_days,
        totalTurns=total,
        groundedRate=_metric(grounded, counts["answered"]),
        handoffRate=_metric(counts["handoff"], total),
        clarificationRate=_metric(counts["clarification"], total),
        failedRate=_metric(counts["failed"], total),
        flaggedReviews=flagged_reviews,
        generatedAt=datetime.now(timezone.utc),
    )


async def detail(tenant_id: UUID, trace_id: UUID) -> QualityResponseDetail | None:
    turn = await conversation_state_store.get_turn(tenant_id, trace_id)
    if turn is None:
        return None
    item, spans, review = await asyncio.gather(
        trace_store.summarize_traces(tenant_id, [trace_id]),
        trace_store.list_trace_spans(tenant_id, trace_id),
        quality_review_store.get(tenant_id, trace_id),
    )
    return QualityResponseDetail(
        **_item(turn, item.get(trace_id)).model_dump(),
        spans=[TraceSpanResponse.model_validate(span.model_dump()) for span in spans],
        totalInputTokens=sum(span.input_tokens or 0 for span in spans),
        totalOutputTokens=sum(span.output_tokens or 0 for span in spans),
        review=(QualityReviewResponse.model_validate(review.model_dump()) if review else None),
    )


async def review_response(
    tenant_id: UUID, trace_id: UUID, verdict: QualityReviewVerdict,
    note: str | None, actor: str,
) -> QualityReviewResponse | None:
    if await conversation_state_store.get_turn(tenant_id, trace_id) is None:
        return None
    review = await quality_review_store.upsert(tenant_id, trace_id, verdict, note, actor)
    return QualityReviewResponse.model_validate(review.model_dump())


async def create_golden_draft(tenant_id: UUID, trace_id: UUID, actor: str):
    turn = await conversation_state_store.get_turn(tenant_id, trace_id)
    review = await quality_review_store.get(tenant_id, trace_id)
    if turn is None:
        return None
    if review is None or review.verdict is not QualityReviewVerdict.CORRECT:
        raise ValueError("Mark the response as correct before creating a Golden Case")
    generation = await trace_store.get_generation_span(tenant_id, trace_id)
    chunk_ids = list(dict.fromkeys(
        UUID(value) for value in ((generation.output_summary or {}).get("citedChunkIds", []) if generation else [])
    ))
    points = await qdrant.get_by_ids(VECTOR_COLLECTION_NAME, [str(value) for value in chunk_ids])
    document_ids = list(dict.fromkeys(
        UUID(str(point["document_id"])) for point in points if point.get("document_id")
    ))
    expected_sources_by_key: dict[tuple, GoldenExpectedSource] = {}
    expected_media_asset_ids: list[str] = []
    for point in points:
        if not point.get("document_id"):
            continue
        references = point.get("media_references") or []
        first_reference = references[0] if references else {}
        source = GoldenExpectedSource(
            logical_content_id=str(point.get("source_content_id") or point["document_id"]),
            content_version_id=(str(point["source_version"]) if point.get("source_version") else None),
            document_id=UUID(str(point["document_id"])),
            page_number=first_reference.get("page_number"),
            source_locator=first_reference.get("source_locator"),
            title=(str(point["title"]) if point.get("title") else None),
            requirement=GoldenSourceRequirement.MUST_RETRIEVE,
            version_mode=GoldenSourceVersionMode.LATEST_PUBLISHED,
        )
        key = (
            source.logical_content_id, source.content_version_id, source.document_id,
            source.page_number, source.source_locator,
        )
        expected_sources_by_key[key] = source
        expected_media_asset_ids.extend(
            str(reference["asset_id"])
            for reference in references
            if reference.get("asset_id")
        )
    redacted_question, _ = redact_pii(turn.input_text)
    behavior = (
        TestLabOutcome.ANSWER if turn.status is TurnStatus.DONE
        else TestLabOutcome.HANDOFF if turn.status in {TurnStatus.HANDOFF_PENDING, TurnStatus.AWAITING_INFO}
        else TestLabOutcome.BLOCKED
    )
    golden = await test_lab_store.create_golden_from_trace(
        tenant_id=tenant_id, bot_version_id=turn.bot_version_id, trace_id=trace_id,
        question=redacted_question, expected_behavior=behavior,
        expected_document_ids=document_ids, expected_chunk_ids=chunk_ids, actor=actor,
        expected_sources=list(expected_sources_by_key.values()),
        expected_media_asset_ids=list(dict.fromkeys(expected_media_asset_ids)),
    )
    await quality_review_store.attach_golden_case(tenant_id, trace_id, golden.id)
    return golden
