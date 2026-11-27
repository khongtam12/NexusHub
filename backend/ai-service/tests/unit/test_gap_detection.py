from __future__ import annotations

import json
from datetime import datetime, timedelta, timezone
from uuid import UUID, uuid4

import httpx
import pytest

from app.application.analytics import gap_detection
from app.domain.analytics import HandoffRecord, HandoffTask

TENANT = UUID("00000000-0000-0000-0000-000000000001")
NOW = datetime(2026, 11, 16, 12, 0, tzinfo=timezone.utc)
READY = timedelta(hours=25)
ANSWER = "You can request a refund from the Orders page within 30 days of delivery."
COVERED = "Refunds are processed within 5 business days after the item reaches our warehouse."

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


def _handoff(
    age: timedelta = READY,
    query: str = "how do refunds work",
    tasks: list[HandoffTask] | None = None,
    reason: str = "max_clarification_exceeded",
    attempts: int = 0,
) -> HandoffRecord:
    return HandoffRecord(
        id=uuid4(), turn_id=uuid4(), conversation_id=str(uuid4()), tenant_id=TENANT,
        query=query, reason=reason, created_at=NOW - age, attempts=attempts,
        tasks=[HandoffTask(query=query, reason="unanswerable")] if tasks is None else tasks,
    )


def _message(at: datetime, content: str, sender: str = "AGENT", direction: str = "OUTBOUND",
             internal: bool = False) -> dict:
    return {
        "id": str(uuid4()), "created_at": at.isoformat().replace("+00:00", "Z"), "content": content,
        "sender_type": sender, "direction": direction, "is_internal": internal,
    }


@pytest.fixture
def harness(monkeypatch):
    state = {
        "handoffs": [],
        "messages": {},
        "message_calls": [],
        "message_error": set(),
        "covered": set(),
        "oracle_calls": [],
        "processed": {},
        "failures": [],
        "created": [],
        "merged": [],
        "existing": {"NEW": [], "DISMISSED": [], "PROMOTED": []},
        "contents": [],
        "vectors": {},
        "vector_cleanup": [],
        "created_before": None,
        "topic_error": False,
        "merge_conflict": False,
        "embed_error": set(),
    }

    async def list_unprocessed_handoffs(tenant_id, created_before=None, limit=200):
        state["created_before"] = created_before
        return list(state["handoffs"])

    async def mark_handoff_processed(handoff_id, gap_outcome):
        state["processed"][handoff_id] = gap_outcome

    async def record_handoff_failure(handoff_id, error, give_up):
        state["failures"].append((handoff_id, error, give_up))

    async def list_messages_page(conversation_id, limit, before_id=None):
        state["message_calls"].append((conversation_id, before_id))
        if conversation_id in state["message_error"]:
            raise httpx.ConnectError("message-service down")
        messages = state["messages"].get(conversation_id, [])
        if before_id is not None:
            messages = messages[: next(i for i, m in enumerate(messages) if m["id"] == before_id)]
        return messages[-limit:], len(messages) > limit

    async def oracle_check(query, tenant_id):
        state["oracle_calls"].append(query)
        return query in state["covered"]

    async def embed_text(text, task_type):
        if text in state["embed_error"]:
            raise RuntimeError("embedding rejected input")
        return _vector_for(text)

    async def route_call(prompt, schema):
        if state["topic_error"]:
            raise RuntimeError("llm down")
        return json.dumps({"topic": "Refund timing"})

    async def list_gap_suggestions(tenant_id, status):
        return list(state["existing"][status])

    async def list_contents(tenant_id):
        return list(state["contents"])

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

    async def delete_suggestion_vectors_except(tenant_id, keep_ids):
        state["vector_cleanup"].append(sorted(keep_ids))
        removed = [i for i in state["vectors"] if i not in keep_ids]
        for i in removed:
            del state["vectors"][i]
        return len(removed)

    monkeypatch.setattr(gap_detection, "_now", lambda: NOW)
    monkeypatch.setattr(
        gap_detection.gap_detection_store, "delete_suggestion_vectors_except", delete_suggestion_vectors_except
    )
    monkeypatch.setattr(gap_detection.analytics_store, "list_unprocessed_handoffs", list_unprocessed_handoffs)
    monkeypatch.setattr(gap_detection.analytics_store, "mark_handoff_processed", mark_handoff_processed)
    monkeypatch.setattr(gap_detection.analytics_store, "record_handoff_failure", record_handoff_failure)
    monkeypatch.setattr(gap_detection.external_services, "list_messages_page", list_messages_page)
    monkeypatch.setattr(gap_detection, "_oracle_check", oracle_check)
    monkeypatch.setattr(gap_detection.llm_gateway, "embed_text", embed_text)
    monkeypatch.setattr(gap_detection.llm_gateway, "route_call", route_call)
    monkeypatch.setattr(gap_detection.knowledge_service, "list_gap_suggestions", list_gap_suggestions)
    monkeypatch.setattr(gap_detection.knowledge_service, "list_contents", list_contents)
    monkeypatch.setattr(gap_detection.knowledge_service, "create_gap_suggestion", create_gap_suggestion)
    monkeypatch.setattr(gap_detection.knowledge_service, "merge_gap_suggestion", merge_gap_suggestion)
    monkeypatch.setattr(gap_detection.gap_detection_store, "get_suggestion_vectors", get_suggestion_vectors)
    monkeypatch.setattr(gap_detection.gap_detection_store, "save_suggestion_vector", save_suggestion_vector)
    return state


def _add_messages(harness, handoff: HandoffRecord, *messages: dict) -> None:
    harness["messages"].setdefault(handoff.conversation_id, []).extend(messages)


def _with_reply(harness, *handoffs: HandoffRecord) -> None:
    harness["handoffs"] = list(handoffs)
    for handoff in handoffs:
        _add_messages(harness, handoff, _message(handoff.created_at + timedelta(minutes=10), ANSWER))


async def test_only_handoffs_past_the_reply_window_are_fetched(harness):
    await gap_detection.run(TENANT)

    assert harness["created_before"] == NOW - timedelta(hours=24)


async def test_handoff_without_knowledge_task_is_skipped_without_reading_messages(harness):
    handoff = _handoff(tasks=[
        HandoffTask(query="where is order 123", reason="unknown_tool"),
        HandoffTask(query="cancel my ticket", reason="missing_tool_params"),
    ])
    _with_reply(harness, handoff)

    result = await gap_detection.run(TENANT)

    assert harness["processed"] == {handoff.id: "SKIPPED_REASON"}
    assert harness["message_calls"] == []
    assert harness["created"] == []
    assert result["handoffsProcessed"] == 1


async def test_only_questions_of_knowledge_tasks_become_gap_questions(harness):
    handoff = _handoff(query="refund and order 123 please", tasks=[
        HandoffTask(query="How long does a refund take?", reason="unanswerable"),
        HandoffTask(query="Where is order 123?", reason="unknown_tool"),
        HandoffTask(query="Thanks", reason=None),
    ])
    _with_reply(harness, handoff)

    await gap_detection.run(TENANT)

    assert harness["created"][0]["sample_queries"] == ["How long does a refund take?"]
    assert harness["processed"] == {handoff.id: "GAP"}


async def test_legacy_record_without_tasks_uses_turn_reason_and_query(harness):
    legacy = _handoff(query="Refund for damaged item", tasks=[], reason="no_chunks_retrieved")
    ambiguous = _handoff(query="Refund status", tasks=[], reason="max_clarification_exceeded")
    _with_reply(harness, legacy, ambiguous)

    await gap_detection.run(TENANT)

    assert harness["created"][0]["sample_queries"] == ["Refund for damaged item"]
    assert harness["processed"][ambiguous.id] == "SKIPPED_REASON"


async def test_blank_question_is_skipped_and_never_embedded(harness):
    handoff = _handoff(query="   ", tasks=[], reason="unanswerable")
    _with_reply(harness, handoff)

    await gap_detection.run(TENANT)

    assert harness["processed"] == {handoff.id: "SKIPPED_REASON"}
    assert harness["created"] == []


async def test_filler_reply_is_ignored_and_later_answer_from_content_is_not_a_gap(harness):
    handoff = _handoff()
    harness["handoffs"] = [handoff]
    harness["covered"] = {COVERED}
    _add_messages(
        harness, handoff,
        _message(handoff.created_at + timedelta(minutes=5), "Dạ em kiểm tra giúp anh ạ"),
        _message(handoff.created_at + timedelta(hours=1), COVERED),
    )

    await gap_detection.run(TENANT)

    assert harness["oracle_calls"] == [COVERED]
    assert harness["processed"] == {handoff.id: "NOT_GAP"}
    assert harness["created"] == []


async def test_only_filler_replies_count_as_no_reply(harness):
    handoff = _handoff()
    harness["handoffs"] = [handoff]
    _add_messages(harness, handoff, _message(handoff.created_at + timedelta(minutes=5), "Dạ vâng ạ"))

    await gap_detection.run(TENANT)

    assert harness["oracle_calls"] == []
    assert harness["processed"] == {handoff.id: "NO_REPLY"}


async def test_messages_outside_window_or_not_from_agent_are_ignored(harness):
    handoff = _handoff()
    harness["handoffs"] = [handoff]
    _add_messages(
        harness, handoff,
        _message(handoff.created_at - timedelta(minutes=5), ANSWER),
        _message(handoff.created_at + timedelta(minutes=1), ANSWER, sender="CUSTOMER", direction="INBOUND"),
        _message(handoff.created_at + timedelta(minutes=2), ANSWER, direction="INTERNAL", internal=True),
        _message(handoff.created_at + timedelta(minutes=3), ANSWER, sender="BOT"),
        _message(handoff.created_at + timedelta(hours=25), ANSWER),
    )

    await gap_detection.run(TENANT)

    assert harness["oracle_calls"] == []
    assert harness["processed"] == {handoff.id: "NO_REPLY"}


async def test_replies_are_found_by_paging_back_to_the_handoff(harness, monkeypatch):
    monkeypatch.setattr(gap_detection, "_MESSAGE_PAGE_SIZE", 2)
    handoff = _handoff()
    harness["handoffs"] = [handoff]
    harness["covered"] = {COVERED}
    start = handoff.created_at
    _add_messages(
        harness, handoff,
        _message(start - timedelta(minutes=1), "Customer question", sender="CUSTOMER", direction="INBOUND"),
        _message(start + timedelta(minutes=5), COVERED),
        *[_message(start + timedelta(hours=1, minutes=i), "ok", sender="CUSTOMER", direction="INBOUND")
          for i in range(4)],
    )

    await gap_detection.run(TENANT)

    assert len(harness["message_calls"]) == 3
    assert harness["processed"] == {handoff.id: "NOT_GAP"}


async def test_history_that_never_reaches_the_handoff_is_a_failure(harness, monkeypatch):
    monkeypatch.setattr(gap_detection, "_MESSAGE_PAGE_SIZE", 1)
    monkeypatch.setattr(gap_detection.settings, "gap_max_message_pages", 2)
    handoff = _handoff()
    harness["handoffs"] = [handoff]
    _add_messages(harness, handoff, *[
        _message(handoff.created_at + timedelta(hours=1, minutes=i), "ok", sender="CUSTOMER", direction="INBOUND")
        for i in range(3)
    ])

    result = await gap_detection.run(TENANT)

    assert harness["processed"] == {}
    assert [(f[0], f[2]) for f in harness["failures"]] == [(handoff.id, False)]
    assert "MessageHistoryIncomplete" in harness["failures"][0][1]
    assert result["handoffsFailed"] == 1


async def test_at_most_the_configured_number_of_replies_is_checked(harness):
    handoff = _handoff()
    harness["handoffs"] = [handoff]
    harness["covered"] = {COVERED}
    _add_messages(harness, handoff, *[
        _message(handoff.created_at + timedelta(minutes=i + 1), f"{ANSWER} #{i}") for i in range(5)
    ], _message(handoff.created_at + timedelta(minutes=30), COVERED))

    await gap_detection.run(TENANT)

    assert len(harness["oracle_calls"]) == 5
    assert harness["processed"] == {handoff.id: "GAP"}


async def test_failing_handoff_does_not_block_the_others(harness):
    broken = _handoff(query="Refund please")
    healthy = _handoff(query="Refund still missing")
    _with_reply(harness, broken, healthy)
    harness["message_error"] = {broken.conversation_id}

    result = await gap_detection.run(TENANT)

    assert harness["processed"] == {healthy.id: "GAP"}
    assert [(f[0], f[2]) for f in harness["failures"]] == [(broken.id, False)]
    assert result["handoffsFailed"] == 1
    assert result["suggestionsCreated"] == 1


async def test_handoff_is_given_up_after_max_attempts(harness):
    handoff = _handoff(attempts=2)
    _with_reply(harness, handoff)
    harness["message_error"] = {handoff.conversation_id}

    await gap_detection.run(TENANT)

    assert [(f[0], f[2]) for f in harness["failures"]] == [(handoff.id, True)]


async def test_embedding_failure_only_affects_its_own_handoff(harness):
    bad = _handoff(query="Refund?!")
    good = _handoff(query="Refund still not received")
    _with_reply(harness, bad, good)
    harness["embed_error"] = {"Refund?!"}

    result = await gap_detection.run(TENANT)

    assert harness["processed"] == {good.id: "GAP"}
    assert [f[0] for f in harness["failures"]] == [bad.id]
    assert harness["created"][0]["sample_queries"] == ["Refund still not received"]
    assert result["handoffsFailed"] == 1


async def test_semantically_similar_questions_become_one_named_suggestion(harness):
    first = _handoff(timedelta(hours=26), "When will I get my refund?")
    second = _handoff(timedelta(hours=27), "Refund still not received")
    other = _handoff(timedelta(hours=28), "How do I reset my password?")
    _with_reply(harness, first, second, other)

    result = await gap_detection.run(TENANT)

    assert result["suggestionsCreated"] == 2
    refund = next(c for c in harness["created"] if c["question_count"] == 2)
    assert refund["suggested_topic"] == "Refund timing"
    assert refund["sample_queries"] == ["When will I get my refund?", "Refund still not received"]
    assert refund["conversation_ids"] == [first.conversation_id, second.conversation_id]
    assert harness["processed"] == {first.id: "GAP", second.id: "GAP", other.id: "GAP"}
    assert len(harness["vectors"]) == 2


async def test_topic_falls_back_to_first_question_when_llm_fails(harness):
    _with_reply(harness, _handoff(query="Refund please"))
    harness["topic_error"] = True

    await gap_detection.run(TENANT)

    assert harness["created"][0]["suggested_topic"] == "Refund please"


async def test_cluster_matching_new_suggestion_is_merged(harness):
    harness["existing"]["NEW"] = [{"id": "s1", "suggestedTopic": "Refunds", "sampleQueries": ["refund?"],
                                   "questionCount": 3}]
    _with_reply(harness, _handoff(query="Where is my refund"))

    result = await gap_detection.run(TENANT)

    assert result["suggestionsMerged"] == 1
    assert harness["created"] == []
    assert harness["merged"] == [("s1", ["Where is my refund"], 1)]
    assert harness["vectors"]["s1"]["question_count"] == 2


async def test_cluster_matching_dismissed_suggestion_is_recorded_on_it_without_creating_one(harness):
    harness["existing"]["DISMISSED"] = [{"id": "d1", "suggestedTopic": "Refunds", "sampleQueries": ["refund?"],
                                         "questionCount": 2}]
    handoff = _handoff(query="Where is my refund")
    _with_reply(harness, handoff)

    result = await gap_detection.run(TENANT)

    assert result["clustersSkippedAsDismissed"] == 1
    assert result["suggestionsMerged"] == 0
    assert harness["created"] == []
    assert harness["merged"] == [("d1", ["Where is my refund"], 1)]
    assert harness["vectors"]["d1"]["question_count"] == 2
    assert harness["processed"] == {handoff.id: "GAP"}


async def test_dismissed_merge_conflict_still_skips_the_cluster(harness):
    harness["existing"]["DISMISSED"] = [{"id": "d1", "suggestedTopic": "Refunds", "sampleQueries": ["refund?"]}]
    harness["merge_conflict"] = True
    handoff = _handoff(query="Where is my refund")
    _with_reply(harness, handoff)

    result = await gap_detection.run(TENANT)

    assert result["clustersSkippedAsDismissed"] == 1
    assert harness["created"] == []
    assert harness["processed"] == {handoff.id: "GAP"}


async def test_stored_vector_with_another_dimension_is_re_embedded(harness):
    harness["existing"]["NEW"] = [{"id": "s1", "suggestedTopic": "Refunds", "sampleQueries": ["refund?"],
                                   "questionCount": 3}]
    harness["vectors"]["s1"] = {"vector": [0.1] * 8, "question_count": 3}
    _with_reply(harness, _handoff(query="Where is my refund"))

    result = await gap_detection.run(TENANT)

    assert result["suggestionsMerged"] == 1
    assert harness["created"] == []
    assert len(harness["vectors"]["s1"]["vector"]) == 3


async def test_stored_vector_with_the_current_dimension_is_kept(harness):
    harness["existing"]["NEW"] = [{"id": "s1", "suggestedTopic": "Shipping", "sampleQueries": ["refund?"],
                                   "questionCount": 3}]
    harness["vectors"]["s1"] = {"vector": [0.0, 0.0, 1.0], "question_count": 3}
    _with_reply(harness, _handoff(query="Where is my refund"))

    result = await gap_detection.run(TENANT)

    assert result["suggestionsCreated"] == 1
    assert harness["vectors"]["s1"]["vector"] == [0.0, 0.0, 1.0]


async def test_vectors_of_suggestions_no_longer_candidates_are_removed(harness):
    harness["existing"]["NEW"] = [{"id": "s1", "suggestedTopic": "Refunds", "sampleQueries": ["refund?"]}]
    harness["existing"]["DISMISSED"] = [{"id": "d1", "suggestedTopic": "Passwords", "sampleQueries": ["password?"]}]
    harness["vectors"]["gone"] = {"vector": [1.0, 0.0, 0.0], "question_count": 4}
    _with_reply(harness, _handoff(query="Where is my refund"))

    await gap_detection.run(TENANT)

    assert harness["vector_cleanup"] == [["d1", "s1"]]
    assert "gone" not in harness["vectors"]
    assert {"s1", "d1"} <= set(harness["vectors"])


async def test_merge_conflict_falls_back_to_creating_new_suggestion(harness):
    harness["existing"]["NEW"] = [{"id": "s1", "suggestedTopic": "Refunds", "sampleQueries": ["refund?"]}]
    harness["merge_conflict"] = True
    _with_reply(harness, _handoff(query="Where is my refund"))

    result = await gap_detection.run(TENANT)

    assert result["suggestionsCreated"] == 1
    assert result["suggestionsMerged"] == 0


async def test_handoffs_stay_unprocessed_when_writing_suggestion_fails(harness, monkeypatch):
    handoff = _handoff(query="Where is my refund")
    _with_reply(harness, handoff)

    async def failing_create(**kwargs):
        raise RuntimeError("knowledge-service down")

    monkeypatch.setattr(gap_detection.knowledge_service, "create_gap_suggestion", failing_create)

    with pytest.raises(RuntimeError):
        await gap_detection.run(TENANT)
    assert harness["processed"] == {}


def _promoted(content_id: str | None) -> dict:
    return {"id": "p1", "suggestedTopic": "Refunds", "sampleQueries": ["refund?"],
            "status": "PROMOTED", "promotedContentId": content_id}


async def test_cluster_matching_promoted_suggestion_with_draft_content_is_skipped(harness):
    harness["existing"]["PROMOTED"] = [_promoted("c1")]
    harness["contents"] = [{"id": "c1", "status": "DRAFT"}]
    handoff = _handoff(query="Where is my refund")
    _with_reply(harness, handoff)

    result = await gap_detection.run(TENANT)

    assert result["clustersSkippedAsPromoted"] == 1
    assert result["clustersSkippedAsDismissed"] == 0
    assert harness["created"] == []
    assert harness["merged"] == []
    assert harness["processed"] == {handoff.id: "GAP"}


@pytest.mark.parametrize("content_id, contents", [
    ("c1", [{"id": "c1", "status": "PUBLISHED"}]),
    ("c1", [{"id": "c1", "status": "ARCHIVED"}]),
    ("c1", []),
    (None, []),
])
async def test_promoted_suggestion_without_a_live_draft_does_not_block_new_suggestions(harness, content_id, contents):
    harness["existing"]["PROMOTED"] = [_promoted(content_id)]
    harness["contents"] = contents
    _with_reply(harness, _handoff(query="Where is my refund"))

    result = await gap_detection.run(TENANT)

    assert result["clustersSkippedAsPromoted"] == 0
    assert result["suggestionsCreated"] == 1


async def test_handoffs_of_clusters_written_before_a_failure_are_marked(harness, monkeypatch):
    refund = _handoff(query="Where is my refund")
    password = _handoff(query="How do I reset my password")
    _with_reply(harness, refund, password)
    created = []

    async def create_failing_on_password(**kwargs):
        if "password" in kwargs["sample_queries"][0]:
            raise RuntimeError("knowledge-service down")
        created.append(kwargs)
        return {"id": f"new-{len(created)}", **kwargs}

    monkeypatch.setattr(gap_detection.knowledge_service, "create_gap_suggestion", create_failing_on_password)

    with pytest.raises(RuntimeError):
        await gap_detection.run(TENANT)
    assert harness["processed"] == {refund.id: "GAP"}


async def test_handoff_with_questions_in_several_clusters_waits_for_all_of_them(harness, monkeypatch):
    handoff = _handoff(query="refund and password", tasks=[
        HandoffTask(query="Where is my refund", reason="unanswerable"),
        HandoffTask(query="How do I reset my password", reason="no_chunks_retrieved"),
    ])
    _with_reply(harness, handoff)
    calls = []

    async def create_failing_on_password(**kwargs):
        calls.append(harness["processed"].copy())
        if "password" in kwargs["sample_queries"][0]:
            raise RuntimeError("knowledge-service down")
        return {"id": f"new-{len(calls)}", **kwargs}

    monkeypatch.setattr(gap_detection.knowledge_service, "create_gap_suggestion", create_failing_on_password)

    with pytest.raises(RuntimeError):
        await gap_detection.run(TENANT)
    assert len(calls) == 2
    assert harness["processed"] == {}


async def test_handoff_with_questions_in_several_clusters_is_marked_once(harness):
    handoff = _handoff(query="refund and password", tasks=[
        HandoffTask(query="Where is my refund", reason="unanswerable"),
        HandoffTask(query="How do I reset my password", reason="no_chunks_retrieved"),
    ])
    _with_reply(harness, handoff)

    result = await gap_detection.run(TENANT)

    assert result["suggestionsCreated"] == 2
    assert result["handoffsProcessed"] == 1
    assert harness["processed"] == {handoff.id: "GAP"}
