"""Verified Web Widget customer identity resolution via Redis orderGrant."""

from __future__ import annotations

import asyncio
import hashlib
import hmac
import time
from dataclasses import dataclass
from uuid import UUID

from redis.asyncio import Redis
from redis.exceptions import RedisError

from app.config.settings import settings


@dataclass(frozen=True)
class VerifiedCustomer:
    """Internal assertion from the Widget identity boundary; never deserialized from LLM/chat."""

    tenant_id: str
    customer_ref: str


async def resolve_widget_identity(
    grant: tuple[str, str] | None,
    scope: tuple[str, str, str, str],
) -> VerifiedCustomer | None:
    if not grant:
        return None
    pointer, message = grant
    tenant, channel, conversation, contact = scope
    try:
        if str(UUID(pointer)) != pointer:
            return None
        async with asyncio.timeout(1), Redis.from_url(
            f"redis://{settings.redis_addr}", decode_responses=True
        ) as redis:
            raw = await redis.get("widget:grant:order:" + pointer)
            fields = raw.split("\n") if raw else []
            prefix = f"widget:order:{{{tenant}:{channel}}}:visitor:"
            if (
                len(fields) != 9
                or fields[:5] != [tenant, channel, conversation, contact, message]
                or not fields[6].startswith(prefix)
                or int(fields[8]) <= time.time()
            ):
                return None
            value = await redis.get(fields[6])
            if not value or not hmac.compare_digest(
                hashlib.sha256(value.encode()).hexdigest(), fields[7]
            ):
                return None
            return VerifiedCustomer(tenant, value.split(":", 1)[1])
    except (RedisError, TimeoutError, ValueError, IndexError, TypeError):
        return None
