import asyncio
from dataclasses import replace
import os
from uuid import uuid4

import pytest
from redis.asyncio import Redis

from app.application.conversations.ticket_confirmation import TicketScope, propose, claim


pytestmark = pytest.mark.skipif(os.getenv("RUN_LOCAL_TICKET_CONFIRM") != "1", reason="requires local Redis")


@pytest.mark.asyncio
async def test_confirm_is_scoped_literal_and_single_use():
    scope = TicketScope(str(uuid4()), "messenger", "conversation", "customer")
    async with Redis(host="127.0.0.1", socket_timeout=4) as redis:
        live = dict(verified=True, live=True)
        args = (redis, scope, "original", "Không nhận được hàng")
        for flag in live:
            assert await propose(*args, ttl_seconds=60, **(live | {flag: False})) is None
        offer = await propose(*args, ttl_seconds=60, **live)
        assert offer == await propose(*args, ttl_seconds=600, **live)
        assert 0 < await redis.ttl(scope.key()) <= 60
        assert await propose(redis, scope, "second", "different", ttl_seconds=60, **live) is None
        reply = offer.prompt().splitlines()[-1]
        for field in ("tenant", "channel", "conversation", "contact"):
            assert await claim(redis, replace(scope, **{field: "other"}), "next", reply, **live) is None
        for flag in live:
            assert await claim(redis, scope, "next", reply, **(live | {flag: False})) is None
        assert await claim(redis, scope, "original", reply, **live) is None
        assert await claim(redis, scope, "next", "đồng ý", **live) is None
        assert await claim(redis, scope, "next", "không " + reply, **live) is None
        results = await asyncio.gather(*(claim(redis, scope, "next", reply, **live) for _ in range(5)))
        assert results.count(offer) == 1 and results.count(None) == 4


@pytest.mark.asyncio
async def test_expired_consent_does_not_confirm_a_later_proposal():
    scope = TicketScope(str(uuid4()), "messenger", "conversation", "customer")
    live = dict(verified=True, live=True)
    async with Redis(host="127.0.0.1", socket_timeout=4) as redis:
        old = await propose(redis, scope, "one", "A", ttl_seconds=1, **live)
        await asyncio.sleep(1.1)
        assert await claim(redis, scope, "two", old.prompt().splitlines()[-1], **live) is None
        new = await propose(redis, scope, "three", "B", ttl_seconds=10, **live)
        assert await claim(redis, scope, "four", old.prompt().splitlines()[-1], **live) is None
        assert await claim(redis, scope, "five", f"Xác nhận  {new.code}.", **live) == new
