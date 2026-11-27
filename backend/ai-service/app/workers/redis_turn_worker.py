

from __future__ import annotations

import asyncio
import json
import logging
from collections.abc import Awaitable, Callable
from dataclasses import dataclass, field
from uuid import UUID

import redis.asyncio as redis

from app.config.settings import settings

logger = logging.getLogger(__name__)

TOPIC = "conversation:last-message-topic"
DEBOUNCE_WINDOW_SECONDS = 4.0


@dataclass(frozen=True)
class InboundMessageEvent:
    id: str
    conversation_id: str
    tenant_id: str
    sender_id: str
    content: str
    sender_type: str
    sent_at: str


@dataclass(frozen=True)
class CoalescedTurn:
    conversation_id: str
    tenant_id: str
    inbound_message_id: str
    turn_raw_text: str
    sender_id: str


FlushHandler = Callable[[CoalescedTurn], Awaitable[None]]


@dataclass
class _Pending:
    events: list[InboundMessageEvent] = field(default_factory=list)
    task: "asyncio.Task[None] | None" = None


class Debouncer:
    

    def __init__(self, on_flush: FlushHandler, window_seconds: float = DEBOUNCE_WINDOW_SECONDS):
        self._on_flush = on_flush
        self._window_seconds = window_seconds
        self._pending: dict[tuple[str, str], _Pending] = {}

    def on_event(self, event: InboundMessageEvent) -> None:
        try:
            tenant = str(UUID(str(event.tenant_id)))
        except ValueError:
            logger.warning("event rejected: invalid tenant, conversation=%s", event.conversation_id)
            return
        key = (tenant, event.conversation_id)
        pending = self._pending.setdefault(key, _Pending())
        pending.events.append(event)
        if pending.task is not None:
            pending.task.cancel()
        pending.task = asyncio.ensure_future(self._flush_after_delay(key))

    async def _flush_after_delay(self, key: tuple[str, str]) -> None:
        try:
            await asyncio.sleep(self._window_seconds)
        except asyncio.CancelledError:
            return
        await self.flush(*key)

    async def flush(self, tenant_id: str, conversation_id: str) -> None:
        
        pending = self._pending.pop((tenant_id, conversation_id), None)
        if pending is None or not pending.events:
            return
        if pending.task is not None and pending.task is not asyncio.current_task():
            pending.task.cancel()
        events = pending.events
        turn = CoalescedTurn(
            conversation_id=conversation_id,
            tenant_id=tenant_id,
            inbound_message_id=events[-1].id,
            turn_raw_text="\n".join(e.content for e in events),
            sender_id=events[-1].sender_id,
        )
        try:
            await self._on_flush(turn)
        except Exception:
            logger.exception("turn handler failed for conversation_id=%s", conversation_id)

    async def aclose(self) -> None:
        
        for pending in self._pending.values():
            if pending.task is not None:
                pending.task.cancel()
        self._pending.clear()


def _parse_event(raw: bytes | str) -> InboundMessageEvent | None:
    try:
        data = json.loads(raw)
        return InboundMessageEvent(
            id=data["id"],
            conversation_id=data["conversationId"],
            tenant_id=data.get("tenantId", ""),
            sender_id=data.get("senderId", ""),
            content=data["content"],
            sender_type=data["senderType"],
            sent_at=data["sentAt"],
        )
    except (KeyError, TypeError, json.JSONDecodeError) as exc:
        logger.warning("malformed event on %s (%s)", TOPIC, type(exc).__name__)
        return None


async def run(on_flush: FlushHandler) -> None:
    
    client = redis.Redis.from_url(f"redis://{settings.redis_addr}")
    pubsub = client.pubsub()
    debouncer = Debouncer(on_flush)
    try:
        await pubsub.subscribe(TOPIC)
        async for message in pubsub.listen():
            if message["type"] != "message":
                continue
            event = _parse_event(message["data"])
            if event is None or event.sender_type != "CUSTOMER":
                continue
            debouncer.on_event(event)
    finally:
        await debouncer.aclose()
        await pubsub.unsubscribe(TOPIC)
        await pubsub.aclose()
        await client.aclose()
