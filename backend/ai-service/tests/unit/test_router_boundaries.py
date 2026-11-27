import json
from dataclasses import replace
from types import SimpleNamespace
from unittest.mock import AsyncMock
from uuid import uuid4

import pytest

from app.application.conversations import turn_handler
from app.application.pipeline import router
from app.application.pipeline.router_validation import validate_plan, validate_spans
from app.domain.pipeline.contracts import RouterExample, RouterInput
from app.workers.redis_turn_worker import Debouncer, InboundMessageEvent


@pytest.mark.parametrize("tenant", ["", "invalid", None])
async def test_invalid_tenant_never_reads_conversation(monkeypatch, tenant):
    lookup = AsyncMock()
    monkeypatch.setattr(turn_handler.external_services, "get_conversation", lookup)
    await turn_handler.handle_turn("same-conversation", "message", "hello", tenant)
    lookup.assert_not_awaited()


@pytest.mark.parametrize("other", [None, "bad", str(uuid4())])
async def test_wrong_conversation_owner_stops_before_bot_lookup(monkeypatch, other):
    lookup = AsyncMock(return_value={"data": {"tenantId": other}})
    bot = AsyncMock()
    monkeypatch.setattr(turn_handler.external_services, "get_conversation", lookup)
    monkeypatch.setattr(turn_handler, "_resolve_active_bot_version", bot)
    await turn_handler.handle_turn("shared", "m1", "hello", str(uuid4()))
    bot.assert_not_awaited()


async def test_debounce_isolated_by_tenant():
    record = AsyncMock()
    worker = Debouncer(record, window_seconds=30)
    a, b = str(uuid4()), str(uuid4())
    event = InboundMessageEvent("1", "same", a, "u", "first", "CUSTOMER", "")
    worker.on_event(event)
    worker.on_event(replace(event, tenant_id="", content="invalid"))
    worker.on_event(replace(event, tenant_id=b, content="second"))
    await worker.flush(a, "same")
    await worker.flush(b, "same")
    assert [(c.args[0].tenant_id, c.args[0].turn_raw_text) for c in record.await_args_list] == [
        (a, "first"), (b, "second")]
    assert not worker._pending


def inputs():
    bot = uuid4()
    return RouterInput(redacted_text="Đổi email nhận thông báo x@y.io", bot_version_id=bot, open_tasks=[],
                       router_examples=[RouterExample(bot_version_id=bot, tool_code="update_email", sample_text="đổi email")],
                       tool_tracks={"update_email": "action"}, tool_param_schemas={"update_email": {
                           "properties": {"email": {"type": "string", "format": "email"}}, "required": ["email"]}})


def step(**updates):
    return {"id": "a", "track": "action", "task": "update_email", "query": "Đổi email",
            "params": [], "depends_on": [], **updates}


def plan(*steps):
    return json.dumps({"tasks": steps, "signals": {"sentiment": 0, "urgency": "LOW"}})


@pytest.mark.parametrize("tasks", [
    [step(), step()], [step(task="not_a_tool")], [step(track="read")],
    [step(depends_on=["missing"])], [step(depends_on=["b"]), step(id="b", depends_on=["a"])],
    [step(params=[{"key": "email", "value": "x@y.io"}]*2)],
    [step(params=[{"key": "email", "value": "wrong"}])],
    [step(params=[{"key": "email", "value": "invented@example.com"}])],
    [step(params=[{"key": "not_a_slot", "value": "a"}])],
    [step(query=" ")], [step(id=str(i)) for i in range(13)],
])
def test_invalid_plan(tasks):
    with pytest.raises(ValueError):
        validate_plan(plan(*tasks), inputs())


async def test_multi_intent_missing_slot_and_example_cache(monkeypatch):
    data = inputs()
    answer = plan(step(), step(id="b", task="NONE", track="info", query="Giá gói Pro"))
    llm = SimpleNamespace(route_call=AsyncMock(return_value=answer), embed_text=AsyncMock(return_value=[1.0]))
    deps = SimpleNamespace(llm=llm, embedding_profile_id="test-v1")
    monkeypatch.setattr(router, "get_pipeline_dependencies", lambda: deps)
    for _ in range(2):
        result = await router.route(data)
        assert [t.query for t in result.tasks] == ["Đổi email", "Giá gói Pro"]
        assert result.tasks[0].missing_params == ["email"]
    assert llm.embed_text.await_count == 3  # two user queries, one example
    deps.embedding_profile_id = "test-v2"
    await router.route(data)
    assert llm.embed_text.await_count == 5


@pytest.mark.parametrize("raw", ["{}", "null", "not JSON", '{"uncovered_spans":[" "]}',
                                '{"uncovered_spans":["điều không có trong tin nhắn"]}'])
def test_invalid_coverage_cannot_be_complete(raw):
    with pytest.raises(ValueError):
        validate_spans(raw, "Đơn đang ở đâu?")


async def test_coverage_repairs_once_and_checks_evidence(monkeypatch):
    fragment = "đổi địa chỉ được không?"
    call = AsyncMock(side_effect=["{}", json.dumps({"uncovered_spans": [fragment, fragment]})])
    monkeypatch.setattr(router, "get_pipeline_dependencies", lambda: SimpleNamespace(llm=SimpleNamespace(route_call=call)))
    result = await router.check_coverage("Đơn đang ở đâu và " + fragment, [])
    assert result.status.value == "PARTIAL"
    assert [s.text for s in result.uncovered_spans] == [fragment]
    assert call.await_count == 2
    assert validate_spans('{"uncovered_spans":[]}', "xin chào") == []


async def test_invalid_coverage_after_repair_has_dedicated_failure_reason(monkeypatch):
    call = AsyncMock(return_value="{}")
    monkeypatch.setattr(router, "get_pipeline_dependencies", lambda: SimpleNamespace(llm=SimpleNamespace(route_call=call)))
    with pytest.raises(router.InvalidModelOutput, match="coverage_output_invalid"):
        await router.check_coverage("xin chào", [])
    assert call.await_count == 2
