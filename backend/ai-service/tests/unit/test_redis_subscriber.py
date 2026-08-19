"""Unit tests for app/clients/redis_subscriber.py — pure debounce/coalesce
logic (build-plan-v0.1.md task 4.1's own test criterion: "không cần Redis
thật cho phần logic thuần"). The real `run()` pubsub loop needs a live
Redis and is exercised separately (integration test, not here).
"""

import asyncio

from app.clients.redis_subscriber import CoalescedTurn, Debouncer, InboundMessageEvent, _parse_event

_WINDOW = 0.05  # short window so tests run fast — production default is 4s


def _event(conv_id: str, msg_id: str, content: str, sender_id: str = "u1") -> InboundMessageEvent:
    return InboundMessageEvent(
        id=msg_id,
        conversation_id=conv_id,
        sender_id=sender_id,
        content=content,
        sender_type="CUSTOMER",
        sent_at="2026-08-18T00:00:00Z",
    )


async def test_single_event_flushes_after_window():
    flushed: list[CoalescedTurn] = []

    async def on_flush(turn: CoalescedTurn) -> None:
        flushed.append(turn)

    debouncer = Debouncer(on_flush, window_seconds=_WINDOW)
    debouncer.on_event(_event("c1", "m1", "hello"))

    assert flushed == []  # not yet — window hasn't elapsed
    await asyncio.sleep(_WINDOW * 3)

    assert len(flushed) == 1
    assert flushed[0].conversation_id == "c1"
    assert flushed[0].inbound_message_id == "m1"
    assert flushed[0].turn_raw_text == "hello"


async def test_rapid_messages_coalesce_into_one_flush_joined_in_order():
    flushed: list[CoalescedTurn] = []

    async def on_flush(turn: CoalescedTurn) -> None:
        flushed.append(turn)

    debouncer = Debouncer(on_flush, window_seconds=_WINDOW)
    debouncer.on_event(_event("c1", "m1", "phần 1"))
    await asyncio.sleep(_WINDOW / 2)
    debouncer.on_event(_event("c1", "m2", "phần 2"))
    await asyncio.sleep(_WINDOW / 2)
    debouncer.on_event(_event("c1", "m3", "phần 3"))

    await asyncio.sleep(_WINDOW * 3)

    assert len(flushed) == 1
    assert flushed[0].turn_raw_text == "phần 1\nphần 2\nphần 3"
    assert flushed[0].inbound_message_id == "m3"  # anchors on the latest message


async def test_new_event_resets_the_timer_true_debounce():
    flushed: list[CoalescedTurn] = []

    async def on_flush(turn: CoalescedTurn) -> None:
        flushed.append(turn)

    debouncer = Debouncer(on_flush, window_seconds=_WINDOW)
    debouncer.on_event(_event("c1", "m1", "a"))
    # Keep restarting the timer just before it would fire — flush must never
    # happen while events keep arriving inside the window.
    for _ in range(4):
        await asyncio.sleep(_WINDOW * 0.6)
        debouncer.on_event(_event("c1", "m2", "b"))
    assert flushed == []

    await asyncio.sleep(_WINDOW * 3)
    assert len(flushed) == 1


async def test_different_conversations_flush_independently():
    flushed: list[CoalescedTurn] = []

    async def on_flush(turn: CoalescedTurn) -> None:
        flushed.append(turn)

    debouncer = Debouncer(on_flush, window_seconds=_WINDOW)
    debouncer.on_event(_event("c1", "m1", "x"))
    debouncer.on_event(_event("c2", "m2", "y"))

    await asyncio.sleep(_WINDOW * 3)

    assert len(flushed) == 2
    by_conv = {t.conversation_id: t for t in flushed}
    assert by_conv["c1"].turn_raw_text == "x"
    assert by_conv["c2"].turn_raw_text == "y"


async def test_manual_flush_bypasses_and_cancels_the_timer():
    flushed: list[CoalescedTurn] = []

    async def on_flush(turn: CoalescedTurn) -> None:
        flushed.append(turn)

    debouncer = Debouncer(on_flush, window_seconds=10.0)  # would never fire naturally in this test
    debouncer.on_event(_event("c1", "m1", "hi"))

    await debouncer.flush("c1")

    assert len(flushed) == 1
    # Flushing again with nothing pending is a no-op, not a duplicate call.
    await debouncer.flush("c1")
    assert len(flushed) == 1


async def test_aclose_cancels_pending_without_flushing():
    flushed: list[CoalescedTurn] = []

    async def on_flush(turn: CoalescedTurn) -> None:
        flushed.append(turn)

    debouncer = Debouncer(on_flush, window_seconds=_WINDOW)
    debouncer.on_event(_event("c1", "m1", "hi"))

    await debouncer.aclose()
    await asyncio.sleep(_WINDOW * 3)

    assert flushed == []


async def test_auto_flush_completes_when_handler_actually_suspends():
    # Regression test (2026-08-18): a handler with a real internal `await`
    # (unlike the trivial sync-body fakes used elsewhere in this file) is
    # what exposed the self-cancellation bug in `flush()` — the timer task
    # cancelling itself right before this await point silently aborted the
    # handler. Must complete normally, not get cut off partway through.
    started = asyncio.Event()
    finished: list[CoalescedTurn] = []

    async def on_flush(turn: CoalescedTurn) -> None:
        started.set()
        await asyncio.sleep(_WINDOW)  # a real suspension point, like an HTTP call
        finished.append(turn)

    debouncer = Debouncer(on_flush, window_seconds=_WINDOW)
    debouncer.on_event(_event("c1", "m1", "hi"))

    await asyncio.wait_for(started.wait(), timeout=_WINDOW * 5)
    await asyncio.sleep(_WINDOW * 2)

    assert len(finished) == 1  # handler ran to completion, not cancelled mid-flight


async def test_on_flush_exception_does_not_propagate():
    async def on_flush(turn: CoalescedTurn) -> None:
        raise RuntimeError("handler exploded")

    debouncer = Debouncer(on_flush, window_seconds=_WINDOW)
    debouncer.on_event(_event("c1", "m1", "hi"))

    await asyncio.sleep(_WINDOW * 3)  # must not raise out of the sleep/task machinery


def test_parse_event_valid_payload():
    raw = (
        '{"id":"m1","conversationId":"c1","senderId":"u1","content":"hi",'
        '"senderType":"CUSTOMER","sentAt":"2026-08-18T00:00:00Z"}'
    )
    event = _parse_event(raw)

    assert event is not None
    assert event.id == "m1"
    assert event.conversation_id == "c1"
    assert event.sender_type == "CUSTOMER"


def test_parse_event_malformed_returns_none():
    assert _parse_event("not json") is None
    assert _parse_event("{}") is None  # missing required keys
    assert _parse_event('{"id":"m1"}') is None  # partial
