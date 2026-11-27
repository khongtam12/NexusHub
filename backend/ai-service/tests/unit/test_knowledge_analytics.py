from __future__ import annotations

from datetime import datetime, timedelta, timezone
from types import SimpleNamespace
from uuid import UUID, uuid4

import pytest

from app.application.analytics import knowledge_analytics
from app.application.knowledge import copilot
from app.application.knowledge.seed import content_document_id

TENANT = UUID("00000000-0000-0000-0000-000000000001")


def _content(content_id: str, **overrides) -> dict:
    return {
        "id": content_id,
        "title": f"Title {content_id}",
        "status": "PUBLISHED",
        "finEnabled": True,
        "copilotEnabled": False,
        "publishedAt": "2026-01-01T00:00:00",
        "updatedAt": "2026-01-02T00:00:00",
        **overrides,
    }


@pytest.fixture
def harness(monkeypatch):
    state = {"contents": [], "rows": [], "since": [], "counts": {}}

    async def aggregate(tenant_id, since=None):
        state["since"].append(since)
        return [dict(row) for row in state["rows"]]

    async def list_contents(tenant_id):
        return list(state["contents"])

    def counter(name):
        async def count(tenant_id, since=None):
            state["since"].append(since)
            return state["counts"].get(name, 0)
        return count

    async def count_gap_suggestions(tenant_id, status):
        return state["counts"].get("gaps", 0)

    store = knowledge_analytics.analytics_store
    monkeypatch.setattr(store, "aggregate_citations_by_document", aggregate)
    monkeypatch.setattr(store, "count_fin_answered_turns", counter("answered"))
    monkeypatch.setattr(store, "count_handoffs", counter("handoffs"))
    monkeypatch.setattr(store, "count_copilot_suggestions", counter("copilot"))
    monkeypatch.setattr(knowledge_analytics.knowledge_gateway, "list_contents", list_contents)
    monkeypatch.setattr(knowledge_analytics.knowledge_gateway, "count_gap_suggestions", count_gap_suggestions)
    return state


def test_since_for_days():
    now = datetime(2026, 11, 16, tzinfo=timezone.utc)
    assert knowledge_analytics.since_for(None, now) is None
    assert knowledge_analytics.since_for(30, now) == now - timedelta(days=30)


async def test_content_citations_maps_documents_back_to_content(harness):
    harness["contents"] = [_content("c1")]
    harness["rows"] = [
        {"documentId": str(content_document_id("c1")), "totalCitations": 2},
        {"documentId": str(uuid4()), "totalCitations": 1},
    ]

    rows = await knowledge_analytics.content_citations(TENANT, 7)

    assert rows[0]["contentId"] == "c1"
    assert rows[0]["title"] == "Title c1"
    assert rows[1]["contentId"] is None
    assert harness["since"][0] is not None


async def test_uncited_contents_lists_only_enabled_published_content_without_citations(harness):
    harness["contents"] = [
        _content("cited"),
        _content("uncited-new", publishedAt="2026-03-01T00:00:00"),
        _content("uncited-old", publishedAt="2025-12-01T00:00:00", finEnabled=False, copilotEnabled=True),
        _content("draft", status="DRAFT"),
        _content("disabled", finEnabled=False, copilotEnabled=False),
    ]
    harness["rows"] = [{"documentId": str(content_document_id("cited")), "totalCitations": 1}]

    rows = await knowledge_analytics.uncited_contents(TENANT, None)

    assert [row["contentId"] for row in rows] == ["uncited-old", "uncited-new"]
    assert rows[0]["copilotEnabled"] is True
    assert harness["since"] == [None]


async def test_overview_computes_handoff_rate(harness):
    harness["counts"] = {"answered": 6, "handoffs": 2, "copilot": 4, "gaps": 3}

    result = await knowledge_analytics.overview(TENANT, 30)

    assert result == {
        "finAnsweredTurns": 6,
        "handoffs": 2,
        "handoffRate": 0.25,
        "copilotSuggestions": 4,
        "newGapSuggestions": 3,
    }


async def test_overview_rate_is_none_without_traffic(harness):
    result = await knowledge_analytics.overview(TENANT, None)

    assert result["handoffRate"] is None


async def test_copilot_records_citations_with_copilot_source(monkeypatch):
    recorded = []

    async def record_citation(record):
        recorded.append(record)

    monkeypatch.setattr(copilot.analytics_store, "record_citation", record_citation)
    chunk_id, document_id = uuid4(), uuid4()
    sentence = SimpleNamespace(cited_chunk_ids=[chunk_id, uuid4()])
    verdict = SimpleNamespace(verdict=SimpleNamespace(value="SUPPORTED"))

    await copilot._record_citations(
        "q", TENANT, [(sentence, verdict)], {chunk_id: SimpleNamespace(document_id=document_id)}
    )

    assert len(recorded) == 1
    assert recorded[0].source == "COPILOT"
    assert recorded[0].turn_id is None
    assert recorded[0].document_id == document_id
    assert recorded[0].task_status == "SUGGESTED"


async def test_copilot_citation_failure_does_not_raise(monkeypatch):
    async def failing(record):
        raise RuntimeError("mongo down")

    monkeypatch.setattr(copilot.analytics_store, "record_citation", failing)
    chunk_id = uuid4()
    sentence = SimpleNamespace(cited_chunk_ids=[chunk_id])
    verdict = SimpleNamespace(verdict=SimpleNamespace(value="SUPPORTED"))

    await copilot._record_citations("q", TENANT, [(sentence, verdict)], {chunk_id: SimpleNamespace(document_id=uuid4())})
