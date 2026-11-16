from __future__ import annotations

from datetime import datetime, timedelta, timezone
from uuid import UUID, uuid4

import pytest

from app.application.analytics import gap_detection
from app.domain.analytics import HandoffRecord

TENANT = UUID("00000000-0000-0000-0000-000000000001")
NOW = datetime(2026, 11, 16, 12, 0, tzinfo=timezone.utc)


def _handoff(age: timedelta, query: str = "how do refunds work") -> HandoffRecord:
    return HandoffRecord(
        id=uuid4(), turn_id=uuid4(), conversation_id=str(uuid4()), tenant_id=TENANT,
        query=query, reason="LOW_CONFIDENCE", created_at=NOW - age,
    )


@pytest.fixture
def harness(monkeypatch):
    state = {
        "handoffs": [],
        "replies": {},
        "answerable": False,
        "processed": [],
        "created": [],
        "created_before": None,
    }

    async def list_unprocessed_handoffs(tenant_id, created_before=None, limit=200):
        state["created_before"] = created_before
        return list(state["handoffs"])

    async def mark_handoff_processed(handoff_id):
        state["processed"].append(handoff_id)

    async def find_agent_reply(handoff):
        return state["replies"].get(handoff.id)

    async def oracle_check(query, tenant_id):
        return state["answerable"]

    async def create_gap_suggestion(**kwargs):
        state["created"].append(kwargs)

    monkeypatch.setattr(gap_detection, "_now", lambda: NOW)
    monkeypatch.setattr(gap_detection.analytics_store, "list_unprocessed_handoffs", list_unprocessed_handoffs)
    monkeypatch.setattr(gap_detection.analytics_store, "mark_handoff_processed", mark_handoff_processed)
    monkeypatch.setattr(gap_detection, "_find_agent_reply", find_agent_reply)
    monkeypatch.setattr(gap_detection, "_oracle_check", oracle_check)
    monkeypatch.setattr(gap_detection.knowledge_service, "create_gap_suggestion", create_gap_suggestion)
    return state


async def test_only_handoffs_older_than_grace_period_are_fetched(harness):
    await gap_detection.run(TENANT)

    assert harness["created_before"] == NOW - gap_detection.REPLY_GRACE


async def test_handoff_without_reply_inside_deadline_stays_unprocessed(harness):
    handoff = _handoff(timedelta(hours=5))
    harness["handoffs"] = [handoff]

    result = await gap_detection.run(TENANT)

    assert harness["processed"] == []
    assert harness["created"] == []
    assert result["handoffsWaitingForReply"] == 1
    assert result["handoffsProcessed"] == 0


async def test_handoff_without_reply_past_deadline_is_dropped_without_suggestion(harness):
    handoff = _handoff(gap_detection.REPLY_DEADLINE + timedelta(minutes=1))
    harness["handoffs"] = [handoff]

    result = await gap_detection.run(TENANT)

    assert harness["processed"] == [handoff.id]
    assert harness["created"] == []
    assert result["handoffsProcessed"] == 1


async def test_unanswerable_reply_becomes_suggestion(harness):
    first = _handoff(timedelta(hours=3), "How do refunds work")
    second = _handoff(timedelta(hours=4), "how do refunds work ")
    harness["handoffs"] = [first, second]
    harness["replies"] = {first.id: "Refunds take 5 days", second.id: "Refunds take 5 days"}

    result = await gap_detection.run(TENANT)

    assert set(harness["processed"]) == {first.id, second.id}
    assert len(harness["created"]) == 1
    assert harness["created"][0]["impact_score"] == 2
    assert result["suggestionsCreated"] == 1


async def test_answerable_reply_is_processed_without_suggestion(harness):
    handoff = _handoff(timedelta(hours=3))
    harness["handoffs"] = [handoff]
    harness["replies"] = {handoff.id: "Refunds take 5 days"}
    harness["answerable"] = True

    await gap_detection.run(TENANT)

    assert harness["processed"] == [handoff.id]
    assert harness["created"] == []
