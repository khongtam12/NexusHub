"""Sanity checks for M2 demo content (seed_data/).

Not pipeline logic — just guards against typos/drift between the two
tool_code-keyed dicts, and against silently dropping one of the 5 tools
scope-v0.1.md §3.2/§3.3 commits to.
"""

from seed_data.confidence_thresholds import CONFIDENCE_THRESHOLDS_DEFAULT_CONSERVATIVE
from seed_data.tools_mock import ROUTER_EXAMPLES, TOOL_MOCK_DATA

_EXPECTED_TOOL_CODES = {
    "get_invoices",
    "get_subscription",
    "get_account_status",
    "update_notification_email",
    "send_password_reset_link",
}


def test_tool_mock_data_covers_exactly_the_5_v01_tools():
    assert set(TOOL_MOCK_DATA.keys()) == _EXPECTED_TOOL_CODES


def test_router_examples_cover_exactly_the_5_v01_tools():
    assert set(ROUTER_EXAMPLES.keys()) == _EXPECTED_TOOL_CODES


def test_every_tool_has_at_least_3_few_shot_examples():
    for tool_code, examples in ROUTER_EXAMPLES.items():
        assert len(examples) >= 3, f"{tool_code} has too few few-shot examples"


def test_tier_0_tools_are_read_tier_1_tools_are_action():
    read_tools = {"get_invoices", "get_subscription", "get_account_status"}
    action_tools = {"update_notification_email", "send_password_reset_link"}
    for tool_code in read_tools:
        assert TOOL_MOCK_DATA[tool_code]["tier"] == 0
    for tool_code in action_tools:
        assert TOOL_MOCK_DATA[tool_code]["tier"] == 1
        assert TOOL_MOCK_DATA[tool_code]["idempotency_required"] is True


def test_every_tool_has_a_param_schema():
    for tool_code, data in TOOL_MOCK_DATA.items():
        assert "param_schema" in data, f"{tool_code} missing param_schema"
        assert data["param_schema"]["type"] == "object"


def test_update_notification_email_requires_email_slot():
    schema = TOOL_MOCK_DATA["update_notification_email"]["param_schema"]
    assert schema["required"] == ["email"]


def test_confidence_thresholds_cover_all_3_signal_scopes():
    assert set(CONFIDENCE_THRESHOLDS_DEFAULT_CONSERVATIVE.keys()) == {
        "ROUTER",
        "ANSWERABILITY",
        "GROUNDING",
    }
    for value in CONFIDENCE_THRESHOLDS_DEFAULT_CONSERVATIVE.values():
        assert 0.0 < value < 1.0
