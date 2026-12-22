import pytest

from app.application.conversations.escalation_service import _format_handoff_note


@pytest.mark.parametrize("message", [
    "Tôi muốn gặp nhân viên hỗ trợ.",
    "Cho mình gặp người thật được không? Mình bị trừ tiền hai lần.",
    "Can someone from your team check my order?",
])
def test_explicit_reason_has_same_title_regardless_of_wording(message):
    note = _format_handoff_note("customer_requested_human", message, include_summary=True)
    assert note.startswith("Khách muốn gặp nhân viên\n\n")
    assert f"Tin nhắn của khách: “{message}”" in note
    assert "Chỉ hỏi thêm nếu chưa rõ" in note
    assert "customer_requested_human" not in note
    assert "Bot Version" not in note


@pytest.mark.parametrize("message", [
    "Tôi muốn gặp nhân viên hỗ trợ.",
    "Tôi không muốn gặp nhân viên hỗ trợ.",
    "Tôi bị trừ tiền hai lần.",
])
def test_ticket_failure_does_not_infer_customer_intent(message):
    note = _format_handoff_note("ticket_action_unavailable", message, include_summary=True)
    assert note.startswith("Hội thoại cần nhân viên hỗ trợ")
    assert message in note
    assert "tiếp tục hỗ trợ từ thông tin khách đã cung cấp" in note
    assert "ticket_action_unavailable" not in note


def test_policy_review_takes_priority_over_customer_phrasing():
    note = _format_handoff_note("policy_pre_escalate", "Tôi muốn gặp nhân viên.", include_summary=True)
    assert note.startswith("Yêu cầu cần được xem xét")
    assert "policy_pre_escalate" not in note


def test_context_is_optional_and_bounded():
    message = "Yêu cầu riêng\n" + "x" * 600
    assert "Yêu cầu riêng" not in _format_handoff_note("new_internal_code", message, include_summary=False)
    note = _format_handoff_note("new_internal_code", message, include_summary=True)
    assert "Yêu cầu riêng x" in note
    assert len(note.split("“", 1)[1].split("”", 1)[0]) == 500
    assert "new_internal_code" not in note


@pytest.mark.parametrize("reason,title", [
    ("router_output_invalid", "Fin chưa xác định được cách xử lý yêu cầu"),
    ("coverage_output_invalid", "Fin chưa kiểm tra được mức độ đầy đủ của câu trả lời"),
])
def test_router_failure_note_is_actionable_without_internal_code(reason, title):
    note = _format_handoff_note(reason, "SOLID là gì và giá Bitcoin?", include_summary=True)
    assert note.startswith(title)
    assert reason not in note
