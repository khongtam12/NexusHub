from __future__ import annotations

import asyncio
import json
import logging
from collections.abc import Awaitable, Callable
from dataclasses import dataclass

import aio_pika

from app.config.settings import settings

logger = logging.getLogger(__name__)


@dataclass(frozen=True)
class GoldenSuiteRunEvent:
    run_id: str
    tenant_id: str
    bot_version_id: str | None = None
    billing_period_id: str | None = None


Handler = Callable[[GoldenSuiteRunEvent], Awaitable[None]]


def _amqp_url() -> str:
    return (
        f"amqp://{settings.rabbitmq_username}:{settings.rabbitmq_password}"
        f"@{settings.rabbitmq_host}:{settings.rabbitmq_port}/"
    )


def _parse(body: bytes) -> GoldenSuiteRunEvent | None:
    try:
        value = json.loads(body)
        return GoldenSuiteRunEvent(
            run_id=value["runId"],
            tenant_id=value["tenantId"],
            bot_version_id=value.get("botVersionId"),
            billing_period_id=value.get("billingPeriodId"),
        )
    except (KeyError, TypeError, json.JSONDecodeError):
        logger.warning("Malformed Golden Suite event: %r", body)
        return None


async def publish(event: GoldenSuiteRunEvent) -> None:
    connection = await aio_pika.connect_robust(_amqp_url())
    try:
        channel = await connection.channel(publisher_confirms=True)
        queue = await channel.declare_queue(settings.golden_suite_queue_name, durable=True)
        payload: dict[str, str] = {
            "runId": event.run_id,
            "tenantId": event.tenant_id,
        }
        if event.bot_version_id:
            payload["botVersionId"] = event.bot_version_id
        if event.billing_period_id:
            payload["billingPeriodId"] = event.billing_period_id
        body = json.dumps(payload).encode()
        await channel.default_exchange.publish(
            aio_pika.Message(
                body=body,
                content_type="application/json",
                delivery_mode=aio_pika.DeliveryMode.PERSISTENT,
                message_id=event.run_id,
            ),
            routing_key=queue.name,
        )
    finally:
        await connection.close()


async def run(handler: Handler) -> None:
    connection = await aio_pika.connect_robust(_amqp_url())
    try:
        channel = await connection.channel()
        await channel.set_qos(prefetch_count=1)
        queue = await channel.declare_queue(settings.golden_suite_queue_name, durable=True)
        async with queue.iterator() as iterator:
            async for message in iterator:
                event = _parse(message.body)
                if event is None:
                    await message.reject(requeue=False)
                    continue
                try:
                    await handler(event)
                    await message.ack()
                except asyncio.CancelledError:
                    raise
                except Exception:
                    logger.exception("Golden Suite job failed run_id=%s; message will be retried", event.run_id)
                    await asyncio.sleep(2)
                    await message.reject(requeue=True)
    finally:
        await connection.close()
