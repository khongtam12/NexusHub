from __future__ import annotations

import json
from datetime import datetime, timedelta, timezone
from uuid import UUID, uuid4

import httpx
import pytest

from app.application.analytics import gap_detection
from app.domain.analytics import HandoffRecord

TENANT = UUID("00000000-0000-0000-0000-000000000001")
NOW = datetime(2026, 11, 16, 12, 0, tzinfo=timezone.utc)

# Vector giả theo từ khoá: câu cùng chủ đề → cùng hướng (cosine = 1).
_TOPIC_VECTORS = {
    "refund": [1.0, 0.0, 0.0],
    "password": [0.0, 1.0, 0.0],
    "shipping": [0.0, 0.0, 1.0],
}


def _vector_for(text: str) -> list[float]:
    for keyword, vector in _TOPIC_VECTORS.items():
        if keyword in text.lower():
            return vector
    return [0.577, 0.577, 0.577]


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
        "merged": [],
        "existing": {"NEW": [], "DISMISSED": []},
        "vectors": {},
        "created_before": None,
        "topic_error": False,
        "merge_conflict": False,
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

    async def embed_text(text, task_type):
        return _vector_for(text)

    async def route_call(prompt, schema):
        if state["topic_error"]:
            raise RuntimeError("llm down")
        return json.dumps({"topic": "Refund timing"})

    async def list_gap_suggestions(tenant_id, status):
        return list(state["existing"][status])

    async def create_gap_suggestion(**kwargs):
        state["created"].append(kwargs)
        return {"id": f"new-{len(state['created'])}", **kwargs}

    async def merge_gap_suggestion(tenant_id, suggestion_id, sample_queries, question_count, conversation_ids):
        if state["merge_conflict"]:
            request = httpx.Request("POST", "http://knowledge")
            raise httpx.HTTPStatusError("conflict", request=request, response=httpx.Response(409, request=request))
        state["merged"].append((suggestion_id, sample_queries, question_count))
        return {"id": suggestion_id, "questionCount": question_count + 1}

    async def get_suggestion_vectors(tenant_id, ids):
        return {i: state["vectors"][i] for i in ids if i in state["vectors"]}

    async def save_suggestion_vector(tenant_id, suggestion_id, vector, question_count):
        state["vectors"][suggestion_id] = {"vector": vector, "question_count": question_count}

    monkeypatch.setattr(gap_detection, "_now", lambda: NOW)
    monkeypatch.setattr(gap_detection.analytics_store, "list_unprocessed_handoffs", list_unprocessed_handoffs)
    monkeypatch.setattr(gap_detection.analytics_store, "mark_handoff_processed", mark_handoff_processed)
    monkeypatch.setattr(gap_detection, "_find_agent_reply", find_agent_reply)
    monkeypatch.setattr(gap_detection, "_oracle_check", oracle_check)
    monkeypatch.setattr(gap_detection.llm_gateway, "embed_text", embed_text)
    monkeypatch.setattr(gap_detection.llm_gateway, "route_call", route_call)
    monkeypatch.setattr(gap_detection.knowledge_service, "list_gap_suggestions", list_gap_suggestions)
    monkeypatch.setattr(gap_detection.knowledge_service, "create_gap_suggestion", create_gap_suggestion)
    monkeypatch.setattr(gap_detection.knowledge_service, "merge_gap_suggestion", merge_gap_suggestion)
    monkeypatch.setattr(gap_detection.gap_detection_store, "get_suggestion_vectors", get_suggestion_vectors)
    monkeypatch.setattr(gap_detection.gap_detection_store, "save_suggestion_vector", save_suggestion_vector)
    return state


def _with_reply(harness, *handoffs):
    harness["handoffs"] = list(handoffs)
    harness["replies"] = {h.id: "Teammate answer" for h in handoffs}


async def test_only_handoffs_older_than_grace_period_are_fetched(harness):
    await gap_detection.run(TENANT)

    assert harness["created_before"] == NOW - gap_detection.REPLY_GRACE


async def test_handoff_without_reply_inside_deadline_stays_unprocessed(harness):
    harness["handoffs"] = [_handoff(timedelta(hours=5))]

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


async def test_answerable_reply_is_processed_without_suggestion(harness):
    handoff = _handoff(timedelta(hours=3))
    _with_reply(harness, handoff)
    harness["answerable"] = True

    await gap_detection.run(TENANT)

    assert harness["processed"] == [handoff.id]
    assert harness["created"] == []


async def test_semantically_similar_questions_become_one_named_suggestion(harness):
    first = _handoff(timedelta(hours=3), "When will I get my refund?")
    second = _handoff(timedelta(hours=4), "Refund still not received")
    other = _handoff(timedelta(hours=5), "How do I reset my password?")
    _with_reply(harness, first, second, other)

    result = await gap_detection.run(TENANT)

    assert result["suggestionsCreated"] == 2
    refund = next(c for c in harness["created"] if c["question_count"] == 2)
    assert refund["suggested_topic"] == "Refund timing"
    assert refund["sample_queries"] == ["When will I get my refund?", "Refund still not received"]
    assert refund["conversation_ids"] == [first.conversation_id, second.conversation_id]
    assert set(harness["processed"]) == {first.id, second.id, other.id}
    assert len(harness["vectors"]) == 2


async def test_topic_falls_back_to_first_question_when_llm_fails(harness):
    _with_reply(harness, _handoff(timedelta(hours=3), "Refund please"))
    harness["topic_error"] = True

    await gap_detection.run(TENANT)

    assert harness["created"][0]["suggested_topic"] == "Refund please"


async def test_cluster_matching_new_suggestion_is_merged(harness):
    harness["existing"]["NEW"] = [{"id": "s1", "suggestedTopic": "Refunds", "sampleQueries": ["refund?"],
                                   "questionCount": 3}]
    _with_reply(harness, _handoff(timedelta(hours=3), "Where is my refund"))

    result = await gap_detection.run(TENANT)

    assert result["suggestionsMerged"] == 1
    assert harness["created"] == []
    assert harness["merged"] == [("s1", ["Where is my refund"], 1)]
    assert harness["vectors"]["s1"]["question_count"] == 2


async def test_cluster_matching_dismissed_suggestion_is_skipped(harness):
    harness["existing"]["DISMISSED"] = [{"id": "d1", "suggestedTopic": "Refunds", "sampleQueries": ["refund?"]}]
    handoff = _handoff(timedelta(hours=3), "Where is my refund")
    _with_reply(harness, handoff)

    result = await gap_detection.run(TENANT)

    assert result["clustersSkippedAsDismissed"] == 1
    assert harness["created"] == []
    assert harness["merged"] == []
    assert harness["processed"] == [handoff.id]


async def test_merge_conflict_falls_back_to_creating_new_suggestion(harness):
    harness["existing"]["NEW"] = [{"id": "s1", "suggestedTopic": "Refunds", "sampleQueries": ["refund?"]}]
    harness["merge_conflict"] = True
    _with_reply(harness, _handoff(timedelta(hours=3), "Where is my refund"))

    result = await gap_detection.run(TENANT)

    assert result["suggestionsCreated"] == 1
    assert result["suggestionsMerged"] == 0


async def test_handoffs_stay_unprocessed_when_writing_suggestion_fails(harness, monkeypatch):
    handoff = _handoff(timedelta(hours=3), "Where is my refund")
    _with_reply(harness, handoff)

    async def failing_create(**kwargs):
        raise RuntimeError("knowledge-service down")

    monkeypatch.setattr(gap_detection.knowledge_service, "create_gap_suggestion", failing_create)

    with pytest.raises(RuntimeError):
        await gap_detection.run(TENANT)
    assert harness["processed"] == []
