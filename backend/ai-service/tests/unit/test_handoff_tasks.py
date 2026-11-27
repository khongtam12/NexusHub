from app.application.conversations.escalation_service import handoff_tasks_from
from app.domain.analytics import HandoffTask


def test_handoff_tasks_keep_query_and_reason_of_each_task():
    tasks = handoff_tasks_from([
        {"query": " How long does a refund take? ", "status": "ESCALATED", "reason": "unanswerable", "sources": []},
        {"query": "Where is order 123?", "status": "ESCALATED", "reason": "unknown_tool"},
        {"query": "Thanks", "status": "DONE", "reason": None},
    ])

    assert tasks == [
        HandoffTask(query="How long does a refund take?", reason="unanswerable"),
        HandoffTask(query="Where is order 123?", reason="unknown_tool"),
        HandoffTask(query="Thanks", reason=None),
    ]


def test_handoff_tasks_drop_tasks_without_query():
    assert handoff_tasks_from([{"query": "  ", "reason": "unanswerable"}, {"reason": "empty_draft"}]) == []
