"""Opt-in integration test using unique, expiring keys on local Redis only."""
import os
from uuid import uuid4

import pytest
import redis.asyncio as redis

from app.domain.knowledge.access import KnowledgeScope
from app.infrastructure.cache import verified_answers as cache


@pytest.mark.skipif(os.getenv("RUN_LOCAL_REDIS_SCOPE") != "1", reason="requires local Redis")
async def test_staff_hit_is_not_reused_by_customer_or_other_tenant():
    tenant, other, bot = uuid4(), uuid4(), uuid4()
    client = redis.Redis(host="127.0.0.1", port=6379, socket_timeout=4)
    answer = cache.CachedAnswer("staff-only fixture", (), ())
    staff = dict(scope=KnowledgeScope.STAFF_COPILOT, epoch="0", client=client)
    customer = dict(staff, scope=KnowledgeScope.CUSTOMER_FIN)
    try:
        assert await cache.put(tenant, bot, "same", answer, **staff)
        assert await cache.get(tenant, bot, "same", **staff) == answer
        assert await cache.get(tenant, bot, "same", **customer) is None
        assert await cache.get(other, bot, "same", **staff) is None
        await cache.invalidate_tenant(tenant, client=client)
        assert await cache.get(tenant, bot, "same", **staff) is None
        assert not await cache.put(tenant, bot, "late", answer, **staff)
    finally:
        await client.delete(cache._epoch_key(tenant), cache._answer_key(tenant, bot, "0", "same", KnowledgeScope.STAFF_COPILOT))
        await client.aclose()
