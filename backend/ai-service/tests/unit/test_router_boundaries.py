import json
from dataclasses import replace
from types import SimpleNamespace
from unittest.mock import AsyncMock
from uuid import uuid4

import pytest

from app.application.conversations import turn_handler
from app.application.pipeline import router
from app.application.pipeline.router_validation import validate_plan, validate_spans, validation_diagnostic
from app.domain.pipeline.contracts import RouterExample, RouterInput
from app.infrastructure.adapters.pipeline import LlmGatewayAdapter
from app.infrastructure.llm import gateway
from app.infrastructure.llm.types import ModelRoute, Provider, Role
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
    mock_routes(monkeypatch, call)
    result = await router.check_coverage("Đơn đang ở đâu và " + fragment, [])
    assert result.status.value == "PARTIAL"
    assert [s.text for s in result.uncovered_spans] == [fragment]
    assert call.await_count == 2
    assert validate_spans('{"uncovered_spans":[]}', "xin chào") == []


async def test_invalid_coverage_after_repair_has_dedicated_failure_reason(monkeypatch):
    call = AsyncMock(return_value="{}")
    mock_routes(monkeypatch, call)
    with pytest.raises(router.InvalidModelOutput, match="coverage_output_invalid"):
        await router.check_coverage("xin chào", [])
    assert call.await_count == 2


def mock_routes(monkeypatch, primary, fallback=None):
    routes = [ModelRoute(Provider.GEMINI, "gemini-test")]
    monkeypatch.setitem(gateway._CALLERS, Provider.GEMINI, primary)
    if fallback is not None:
        routes.append(ModelRoute(Provider.OPENAI, "openai-test"))
        monkeypatch.setitem(gateway._CALLERS, Provider.OPENAI, fallback)
    monkeypatch.setitem(gateway.ROLE_ROUTES, Role.ROUTER, tuple(routes))
    monkeypatch.setattr(gateway.usage_store, "record_event", AsyncMock())
    monkeypatch.setattr(gateway, "_MAX_RETRIES_PER_PROVIDER", 2)
    llm = LlmGatewayAdapter()
    monkeypatch.setattr(llm, "embed_text", AsyncMock(return_value=[1.0]))
    monkeypatch.setattr(router, "get_pipeline_dependencies", lambda: SimpleNamespace(llm=llm, embedding_profile_id="test-v1"))


async def test_coverage_falls_back_after_invalid_gemini_output(monkeypatch, caplog):
    secret = "private-customer-data"
    primary = AsyncMock(return_value=json.dumps({"uncovered_spans": [secret]}))
    fallback = AsyncMock(return_value='{"uncovered_spans":[]}')
    mock_routes(monkeypatch, primary, fallback)
    result = await router.check_coverage("So sánh thời tiết Hà Nội và Hồ Chí Minh", [])
    assert result.status.value == "COMPLETE"
    assert primary.await_count == 2
    fallback.assert_awaited_once()
    assert "exact case-sensitive substring" in fallback.await_args.args[1]
    assert "stage=coverage" in caplog.text
    assert "exact case-sensitive substring" in caplog.text
    assert secret not in caplog.text
    assert secret not in fallback.await_args.args[1]
    assert gateway.get_last_call_metadata().provider is Provider.OPENAI
    # Both rejected provider replies and the accepted one remain billable.
    assert gateway.usage_store.record_event.await_count == 6


@pytest.mark.parametrize("same_tool", [False, True])
async def test_multi_task_router_fallback(monkeypatch, same_tool):
    data = RouterInput(
        redacted_text="So sánh thời tiết Hà Nội và Hồ Chí Minh" if same_tool else "SOLID là gì và giá Bitcoin bao nhiêu?",
        bot_version_id=uuid4(), open_tasks=[], router_examples=[],
        tool_tracks={"current_weather": "read", "coin_price": "read"},
        tool_param_schemas={
            "current_weather": {"properties": {"city": {"type": "string"}}, "required": ["city"]},
            "coin_price": {"properties": {"coin": {"type": "string"}}, "required": ["coin"]},
        },
    )
    first = step(id="a", track="read", task="current_weather", query="Thời tiết Hà Nội",
                 params=[{"key": "city", "value": "Hà Nội"}]) if same_tool else step(
        id="a", track="info", task="NONE", query="SOLID là gì")
    second = step(id="b", track="read", task="current_weather", query="Thời tiết Hồ Chí Minh",
                  params=[{"key": "city", "value": "Hồ Chí Minh"}]) if same_tool else step(
        id="b", track="read", task="coin_price", query="Giá Bitcoin",
        params=[{"key": "coin", "value": "bitcoin"}])
    primary = AsyncMock(return_value=plan(first, dict(second, id="a")))
    fallback = AsyncMock(return_value=plan(first, second))
    mock_routes(monkeypatch, primary, fallback)
    result = await router.route(data)
    assert [task.track.value for task in result.tasks] == (["READ", "READ"] if same_tool else ["INFO", "READ"])
    assert len({task.id for task in result.tasks}) == 2
    assert primary.await_count == 2
    fallback.assert_awaited_once()
    assert "duplicate task id" in fallback.await_args.args[1]


async def test_all_routes_invalid_still_fail_closed(monkeypatch):
    primary = AsyncMock(return_value="{}")
    fallback = AsyncMock(return_value='{"uncovered_spans":["not in original"]}')
    mock_routes(monkeypatch, primary, fallback)
    with pytest.raises(router.InvalidModelOutput, match="coverage_output_invalid"):
        await router.check_coverage("xin chào", [])
    assert primary.await_count == fallback.await_count == 2


def test_validation_diagnostic_does_not_echo_extra_field_name_or_value():
    raw = '{"uncovered_spans":[],"private-field-name":"private-field-value"}'
    with pytest.raises(ValueError) as error:
        validate_spans(raw, "hello")
    diagnostic = validation_diagnostic(error.value)
    assert "extra_forbidden" in diagnostic
    assert "private-field" not in diagnostic
