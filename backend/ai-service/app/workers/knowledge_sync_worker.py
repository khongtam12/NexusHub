
from __future__ import annotations

import json
import logging
import asyncio
from collections.abc import Awaitable, Callable
from dataclasses import dataclass

import aio_pika
import httpx

from app.config.settings import settings

logger = logging.getLogger(__name__)

QUEUE_NAME = "knowledge.content.changed"


@dataclass(frozen=True)
class ContentChangedEvent:
    content_id: str
    tenant_id: str
    action: str
    fin_enabled: bool
    copilot_enabled: bool


OnMessageHandler = Callable[[ContentChangedEvent], Awaitable[None]]


def _parse_event(raw: bytes) -> ContentChangedEvent | None:
    try:
        data = json.loads(raw)
        return ContentChangedEvent(
            content_id=data["contentId"],
            tenant_id=data["tenantId"],
            action=data["action"],
            fin_enabled=bool(data.get("finEnabled", False)),
            copilot_enabled=bool(data.get("copilotEnabled", False)),
        )
    except (KeyError, TypeError, json.JSONDecodeError) as exc:
        logger.warning("malformed event on %s: %r (%s)", QUEUE_NAME, raw, exc)
        return None


def _amqp_url() -> str:
    return (
        f"amqp://{settings.rabbitmq_username}:{settings.rabbitmq_password}"
        f"@{settings.rabbitmq_host}:{settings.rabbitmq_port}/"
    )


def _is_retryable(error: Exception) -> bool:
    """Do not retry bad requests; infrastructure and rate-limit errors are transient."""
    if isinstance(error, httpx.HTTPStatusError):
        status_code = error.response.status_code
        return status_code == 408 or status_code == 429 or status_code >= 500
    if isinstance(error, (ValueError, TypeError, KeyError)):
        return False
    return True


def _retry_delay_seconds(attempt: int) -> float:
    """Return capped exponential backoff before the next one-based attempt."""
    return min(
        settings.knowledge_sync_retry_base_seconds * (2 ** (attempt - 1)),
        settings.knowledge_sync_retry_max_seconds,
    )


async def _handle_with_retry(event: ContentChangedEvent, on_message: OnMessageHandler) -> None:
    max_attempts = max(1, settings.knowledge_sync_max_attempts)
    for attempt in range(1, max_attempts + 1):
        try:
            await on_message(event)
            return
        except Exception as exc:
            retryable = _is_retryable(exc)
            if not retryable or attempt == max_attempts:
                logger.exception(
                    "content-changed handler failed permanently content_id=%s action=%s attempt=%s/%s retryable=%s",
                    event.content_id, event.action, attempt, max_attempts, retryable,
                )
                raise

            delay = _retry_delay_seconds(attempt)
            logger.warning(
                "content-changed handler failed; retrying content_id=%s action=%s attempt=%s/%s delay_seconds=%s error=%s",
                event.content_id, event.action, attempt, max_attempts, delay, type(exc).__name__,
            )
            await asyncio.sleep(delay)


async def run(on_message: OnMessageHandler) -> None:
    """Consume tới khi task này bị cancel — app.main's lifespan sở hữu task
    (giống hệt task Redis đã có), cancel lúc shutdown.

    Bọc toàn bộ thân hàm bằng try/except log+re-raise: task nền asyncio chết
    vì exception (không phải bị cancel) thì KHÔNG ai tự log gì cả trừ khi có
    người await lại kết quả của nó -- gặp thật lúc test (2026-08-20): task
    chết hoàn toàn im lặng, `docker logs` sạch trơn, chỉ phát hiện được qua
    `/health` báo `degraded`. Log tường minh ở đây để lỗi hiện ra ngay,
    không phải suy luận ngược từ health check."""
    try:
        connection = await aio_pika.connect_robust(_amqp_url())
        try:
            channel = await connection.channel()









            queue = await channel.declare_queue(QUEUE_NAME, passive=True)








            async with queue.iterator() as queue_iter:
                async for message in queue_iter:
                    event = _parse_event(message.body)
                    if event is None:
                        await message.reject(requeue=False)
                        continue
                    try:
                        logger.info(
                            "Received ContentChanged event: content_id=%s, action=%s, fin_enabled=%s, copilot_enabled=%s",
                            event.content_id, event.action, event.fin_enabled, event.copilot_enabled
                        )
                        await _handle_with_retry(event, on_message)
                        await message.ack()
                    except Exception:
                        logger.exception(
                            "content-changed handler failed for content_id=%s action=%s",
                            event.content_id, event.action,
                        )
                        await message.reject(requeue=False)
        finally:
            await connection.close()
    except Exception:
        logger.exception("rabbitmq subscriber task ended with an error")
        raise
