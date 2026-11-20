"""Integration test for app/pipeline/router.py (build-plan-v0.1.md task 3.2).

Needs GEMINI_API_KEY. Costs real API calls (route + embeddings) each run.
Uses the real M2 seed content (seed_data/tools_mock.py) as router_examples
and tool_param_schemas — same data the demo tenant would actually have.
"""

from uuid import uuid4
import pytest

from app.application.pipeline.router import check_coverage, route
from app.domain.conversation.models import CoverageStatus, Track
from app.domain.pipeline.contracts import RouterExample, RouterInput
from seed_data.tools_mock import ROUTER_EXAMPLES, TOOL_MOCK_DATA

_BOT_VERSION_ID = uuid4()


def _router_input(text: str) -> RouterInput:
    examples = [
        RouterExample(bot_version_id=_BOT_VERSION_ID, tool_code=code, sample_text=sample)
        for code, samples in ROUTER_EXAMPLES.items()
        for sample in samples
    ]
    param_schemas = {code: data["param_schema"] for code, data in TOOL_MOCK_DATA.items()}
    return RouterInput(
        redacted_text=text,
        open_tasks=[],
        bot_version_id=_BOT_VERSION_ID,
        router_examples=examples,
        tool_param_schemas=param_schemas,
        tool_tracks={code: tool["track"] for code, tool in TOOL_MOCK_DATA.items()},
    )


async def test_multi_intent_message_splits_into_correct_tracks_and_tools():
    text = (
        "tôi muốn đổi email nhận thông báo sang abc@xyz.com, với lại cho hỏi sao tháng này "
        "hoá đơn tính 2 lần, à mà cho hỏi luôn gói Pro với Team khác gì"
    )
    result = await route(_router_input(text))

    tracks_and_tools = {(t.track, t.task) for t in result.tasks}
    assert (Track.ACTION, "update_notification_email") in tracks_and_tools
    assert (Track.READ, "get_invoices") in tracks_and_tools
    assert (Track.INFO, None) in tracks_and_tools


async def test_info_task_gets_fixed_neutral_confidence():
    result = await route(_router_input("gói Pro với Team khác gì?"))

    info_tasks = [t for t in result.tasks if t.track is Track.INFO]
    assert info_tasks
    assert all(t.confidence == 0.85 for t in info_tasks)


async def test_read_task_confidence_is_in_valid_range():
    result = await route(_router_input("tôi đang dùng gói gì?"))

    read_tasks = [t for t in result.tasks if t.track is Track.READ]
    assert read_tasks
    assert all(0.0 <= t.confidence <= 1.0 for t in read_tasks)


async def test_action_task_extracts_email_slot():
    result = await route(_router_input("đổi email nhận thông báo sang new@example.com giúp tôi"))

    action_tasks = [t for t in result.tasks if t.track is Track.ACTION]
    assert action_tasks
    assert action_tasks[0].params is not None
    assert action_tasks[0].params.get("email") == "new@example.com"


async def test_coverage_check_flags_untouched_span():
    text = "đổi email nhận thông báo sang abc@xyz.com, với lại gói Pro với Team khác gì"
    routed = await route(_router_input(text))

    partial_tasks = [t for t in routed.tasks if t.track is not Track.INFO]

    coverage = await check_coverage(text, partial_tasks)

    assert coverage.status is CoverageStatus.PARTIAL
    assert len(coverage.uncovered_spans) > 0


async def test_coverage_check_reports_complete_when_nothing_missed():
    text = "gói Pro với Team khác gì?"
    routed = await route(_router_input(text))

    coverage = await check_coverage(text, routed.tasks)

    assert coverage.status is CoverageStatus.COMPLETE
    assert coverage.uncovered_spans == []


@pytest.mark.parametrize(("text", "expected"), [
    ("Shop cho mình hỏi gói nào có báo cáo?", {(Track.INFO, None)}),
    ("Chào shop, tài khoản của tôi đang dùng gói gì?", {(Track.READ, "get_subscription")}),
    ("Gói của tôi gia hạn khi nào, và gửi lại link đặt mật khẩu giúp tôi.",
     {(Track.READ, "get_subscription"), (Track.ACTION, "send_password_reset_link")}),
])
async def test_labelled_vietnamese_intents(text, expected):
    result = await route(_router_input(text))
    assert {(task.track, task.task) for task in result.tasks} == expected
