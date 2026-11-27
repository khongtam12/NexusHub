"""Real Redis confirmation + simulated network boundary; no calls to Messenger."""
import os
from types import SimpleNamespace
from unittest.mock import AsyncMock
from uuid import uuid4

import httpx
import pytest
from pydantic import SecretStr
from app.application.conversations import ticket_action as action
from app.application.conversations.ticket_confirmation import TicketScope
from app.domain.deployment import DeploymentMode

pytestmark = [pytest.mark.asyncio, pytest.mark.skipif(os.getenv("RUN_LOCAL_TICKET_CONFIRM") != "1",
                                                     reason="requires local Redis")]


@pytest.mark.parametrize("case", ["timeout_then_receipt", "cancel", "takeover", "policy", "unknown"])
async def test_customer_consent_and_writer_boundary(monkeypatch, case):
    tenant, channel = uuid4(), str(uuid4())
    scope = TicketScope(str(tenant), channel, "chat", "customer")
    dep = SimpleNamespace(tenant_id=tenant, mode=DeploymentMode.LIVE, channel_id=channel,
                          bot_version_id=uuid4(), channel_type="FACEBOOK")
    for key, value in dict(fin_ticket_write_enabled=True, redis_addr="127.0.0.1:6379",
                           fin_ticket_write_secret=SecretStr("local-test-only")).items():
        monkeypatch.setattr(action.settings, key, value)
    monkeypatch.setattr(action.deployment_control, "resolve_mode", AsyncMock(return_value=DeploymentMode.LIVE))
    data = dict(tenantId=str(tenant), contactId="customer", channelId=channel, status="BOT_HANDLED")
    monkeypatch.setattr(action.platform_gateway, "get_conversation", AsyncMock(return_value={"data": data}))
    published = AsyncMock(return_value=SimpleNamespace(rules=[]))
    monkeypatch.setattr(action.policy_store, "published", published)
    writes = []

    async def post(url, *, headers, json, timeout):
        assert headers == {"X-Fin-Write-Key": "local-test-only"}
        if url.endswith("/ready"):
            return httpx.Response(204)
        writes.append(json)
        if len(writes) == 1 or case == "unknown":
            raise httpx.ReadTimeout("response lost")
        return httpx.Response(200, json=dict(created=True,ticketNumber=12,status="SUBMITTED"))

    monkeypatch.setattr(action.client, "post", post)

    async def send(message, text):
        return await action.execute(scope, dep, message, text, 10, verified=True)

    state, prompt = await send("one", "Tạo phiếu: Hỗ trợ")
    assert state == "needs_confirm" and not writes
    reply = prompt.splitlines()[-1]
    assert reply.startswith("Gửi ")
    # Shorten the deadline so a reset to the original TTL is detectable.
    async with action.Redis.from_url("redis://127.0.0.1:6379") as redis:
        await redis.pexpire(scope.key(), 7000)
        before = await redis.pttl(scope.key())
        outcome, reminder = await action.pending_reminder(scope, "Ừ", verified=True, live=True)
        assert outcome == "needs_confirm" and reply in reminder
        assert 0 < await redis.pttl(scope.key()) <= before
    assert not writes
    if case == "cancel":
        assert (await send("two", reply.replace("Gửi", "Huỷ")))[0] == "cancelled"
        assert (await send("three", reply))[0] == "unavailable"
        assert await action.pending_reminder(scope, "OK", verified=True, live=True) is None
    elif case == "takeover":
        data["status"] = "AGENT_HANDLED"
        assert (await send("two", reply))[0] == "suppressed"
    elif case == "policy":
        published.return_value = None
        assert (await send("two", reply))[0] == "handoff"
    else:
        assert (await send("two", reply))[0] == ("unknown" if case == "unknown" else "created")
        assert len(writes) == 2 and writes[0] == writes[1]
        assert writes[0]["title"] == "Hỗ trợ" and writes[0]["actionId"]
        assert (await send("again", reply))[0] == "unavailable"
        assert len(writes) == 2
        return
    assert not writes


@pytest.mark.parametrize("case", ["natural_problem", "vague_request", "existing_on_ready", "ready_timeout"])
async def test_natural_customer_flow_without_ticket_jargon(monkeypatch, case):
    tenant, channel = uuid4(), str(uuid4())
    scope = TicketScope(str(tenant), channel, "chat-natural", "customer")
    dep = SimpleNamespace(tenant_id=tenant, mode=DeploymentMode.LIVE, channel_id=channel,
                          bot_version_id=uuid4(), channel_type="FACEBOOK")
    for key, value in dict(fin_ticket_write_enabled=True, redis_addr="127.0.0.1:6379",
                           fin_ticket_write_secret=SecretStr("local-test-only")).items():
        monkeypatch.setattr(action.settings, key, value)
    monkeypatch.setattr(action.deployment_control, "resolve_mode", AsyncMock(return_value=DeploymentMode.LIVE))
    data = dict(tenantId=str(tenant), contactId="customer", channelId=channel, status="BOT_HANDLED")
    monkeypatch.setattr(action.platform_gateway, "get_conversation", AsyncMock(return_value={"data": data}))
    monkeypatch.setattr(action.policy_store, "published", AsyncMock(return_value=SimpleNamespace(rules=[])))
    writes = []

    async def post(url, *, headers, json, timeout):
        if url.endswith("/ready"):
            if case == "ready_timeout":
                raise httpx.ReadTimeout("ready timeout")
            if case == "existing_on_ready":
                return httpx.Response(200, json=dict(ticketNumber=12, status="IN_PROGRESS", created=False))
            return httpx.Response(204)
        writes.append(json)
        return httpx.Response(200, json=dict(created=True, ticketNumber=15, status="SUBMITTED"))

    monkeypatch.setattr(action.client, "post", post)

    if case == "vague_request":
        state, msg = await action.propose_from_turn(scope, dep, "m1", "Giúp mình với", 10, verified=True)
        assert state == "needs_info" and "vấn đề" in msg and not writes
        # Same message ID cannot consume awaiting_title; next message ID consumes it once
        assert not await action.consume_awaiting_title(scope, "m1", verified=True, live=True)
        assert await action.consume_awaiting_title(scope, "m2", verified=True, live=True)
        assert not await action.consume_awaiting_title(scope, "m3", verified=True, live=True)
        return
    if case == "existing_on_ready":
        state, msg = await action.propose_from_turn(scope, dep, "m1", "Đơn mình quá hẹn ba ngày rồi, kiểm tra giúp.", 10, verified=True)
        assert state == "existing" and "#12" in msg and "đang xử lý" in msg and not writes
        return
    if case == "ready_timeout":
        state, msg = await action.propose_from_turn(scope, dep, "m1", "Đơn mình quá hẹn ba ngày rồi, kiểm tra giúp.", 10, verified=True)
        assert state == "handoff" and msg == "" and not writes
        return

    # Customer never uses the word "ticket" or "Tạo phiếu:" syntax
    text = "Đơn mình quá hẹn ba ngày rồi, nhờ bên bạn kiểm tra giúp."
    state, prompt = await action.propose_from_turn(scope, dep, "m1", text, 10, verified=True)
    assert state == "needs_confirm" and text in prompt and not writes
    reply = prompt.splitlines()[-1]
    assert reply.startswith("Gửi ")
    state2, msg2 = await action.execute(scope, dep, "m2", reply, 10, verified=True)
    assert state2 == "created" and "#15" in msg2 and "tiến độ" in msg2
    assert len(writes) == 1 and writes[0]["title"] == text
