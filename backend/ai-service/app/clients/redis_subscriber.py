"""Redis subscriber — api-contract-v0.1.md §2.1, build-plan-v0.1.md task 4.1.

Two responsibilities, kept apart so the coalescing rule is unit-testable
without a live Redis (build-plan task 4.1's own test criterion — "không cần
Redis thật cho phần logic thuần"):
- `Debouncer`: the coalescing logic — one flush per `conversation_id`,
  `window_seconds` after the *last* event for that conversation, joining
  every message that arrived in between into one Turn's `turn_raw_text`.
- `run()`: the actual `redis` pubsub loop, turning raw wire events into
  `Debouncer.on_event()` calls and wiring the flush callback to
  `app.orchestrator.handle_turn()` (task 4.2) at the call site in
  `app.main`'s lifespan — this module never imports orchestrator.py itself,
  so the debounce logic stays testable in isolation.

Mandatory filter (§2.1 rule 1): `senderType != CUSTOMER` is dropped before
it ever reaches the debouncer. Publish is unconditional on every sender type
(confirmed in message-service's `message_service.go` — no guard), including
ai-service's own BOT replies (§3.5) landing back on this same topic; not
filtering here means the bot re-triggers itself on its own answer.

Payload shape (confirmed against `internal/dto/message_event.go`,
2026-08-18 — includes `id`/`senderId`, closing api-contract §6 gap #1 which
predates that field being added): `{id, conversationId, senderId, content,
senderType, sentAt, reply?}`.

Debounce window (design-criteria.md §5.6 only says "vài giây", no exact
number — build-plan task 4.1 defers the exact figure to code time): 4s
chosen here — long enough to catch someone typing 2-3 short messages in a
row, short enough not to visibly stall a single-message reply. Coalesce
join: newline-joined, in arrival order — multiple rapid messages read most
naturally as separate lines of the same thought, not force-joined into one
run-on sentence (no contract/spec dictates the join character; a reasonable
code-time choice per the same task note).
"""

from __future__ import annotations

import asyncio
import json
import logging
from collections.abc import Awaitable, Callable
from dataclasses import dataclass, field

import redis.asyncio as redis

from app.config import settings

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
    inbound_message_id: str  # last message's id — anchors Turn.inbound_message_id
    turn_raw_text: str
    sender_id: str


FlushHandler = Callable[[CoalescedTurn], Awaitable[None]]


@dataclass
class _Pending:
    events: list[InboundMessageEvent] = field(default_factory=list)
    task: "asyncio.Task[None] | None" = None


class Debouncer:
    """Coalesces events per `conversation_id` — one flush `window_seconds`
    after the *last* event received for that conversation, not on a fixed
    tick. Each new event for the same conversation restarts the timer (true
    debounce, not a fixed-interval batch window)."""

    def __init__(self, on_flush: FlushHandler, window_seconds: float = DEBOUNCE_WINDOW_SECONDS):
        self._on_flush = on_flush
        self._window_seconds = window_seconds
        self._pending: dict[str, _Pending] = {}

    def on_event(self, event: InboundMessageEvent) -> None:
        pending = self._pending.setdefault(event.conversation_id, _Pending())
        pending.events.append(event)
        if pending.task is not None:
            pending.task.cancel()
        pending.task = asyncio.ensure_future(self._flush_after_delay(event.conversation_id))

    async def _flush_after_delay(self, conversation_id: str) -> None:
        try:
            await asyncio.sleep(self._window_seconds)
        except asyncio.CancelledError:
            return
        await self.flush(conversation_id)

    async def flush(self, conversation_id: str) -> None:
        """Flush immediately regardless of the timer — normal path is via
        `_flush_after_delay`; exposed directly so tests don't need to sleep
        through the real window.

        Real bug found running this live (2026-08-18): `_flush_after_delay`
        itself calls `flush()` from inside `pending.task` — at that point
        `pending.task` IS the currently running task. Cancelling it
        unconditionally self-cancels the task we're executing in, and the
        pending `CancelledError` gets delivered at the next `await` — which
        is `self._on_flush(turn)` one line down, silently aborting
        `handle_turn()` before it does anything. Invisible in unit tests
        because the mocked pipeline functions there have no real internal
        `await` suspension point for the cancellation to land on. Only
        cancel when `flush()` is invoked from a *different* task (the manual
        early-flush path, e.g. tests calling `debouncer.flush()` directly)."""
        pending = self._pending.pop(conversation_id, None)
        if pending is None or not pending.events:
            return
        if pending.task is not None and pending.task is not asyncio.current_task():
            pending.task.cancel()
        events = pending.events
        turn = CoalescedTurn(
            conversation_id=conversation_id,
            tenant_id=events[-1].tenant_id,
            inbound_message_id=events[-1].id,
            turn_raw_text="\n".join(e.content for e in events),
            sender_id=events[-1].sender_id,
        )
        try:
            await self._on_flush(turn)
        except Exception:
            logger.exception("turn handler failed for conversation_id=%s", conversation_id)

    async def aclose(self) -> None:
        """Cancel every pending flush timer without running them — used on
        shutdown so a half-elapsed debounce window doesn't fire after the
        rest of the app has already started tearing down."""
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
        logger.warning("malformed event on %s: %r (%s)", TOPIC, raw, exc)
        return None


async def run(on_flush: FlushHandler) -> None:
    """Subscribes to TOPIC and processes messages until this task is
    cancelled — app.main's lifespan owns the task and cancels it on
    shutdown (Giai đoạn B.1, phase4-orchestrator-plan-v0.1.md)."""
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
