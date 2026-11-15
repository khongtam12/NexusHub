from __future__ import annotations

import asyncio
import json
import logging

import aio_pika

from app.config.settings import settings
from app.infrastructure.http.plan_entitlements import invalidate

logger = logging.getLogger(__name__)
EXCHANGE_NAME = "subscription.events"
ROUTING_KEY = "subscription.entitlements.changed"
QUEUE_NAME = "ai.subscription.entitlements"


def _amqp_url() -> str:
    return (f"amqp://{settings.rabbitmq_username}:{settings.rabbitmq_password}"
            f"@{settings.rabbitmq_host}:{settings.rabbitmq_port}/")


async def run() -> None:
    connection = await aio_pika.connect_robust(_amqp_url())
    try:
        channel = await connection.channel()
        await channel.set_qos(prefetch_count=20)
        exchange = await channel.declare_exchange(EXCHANGE_NAME, aio_pika.ExchangeType.TOPIC, durable=True)
        queue = await channel.declare_queue(QUEUE_NAME, durable=True)
        await queue.bind(exchange, routing_key=ROUTING_KEY)
        async with queue.iterator() as iterator:
            async for message in iterator:
                try:
                    payload = json.loads(message.body)
                    tenant_id = payload.get("tenantId")
                    if not isinstance(tenant_id, str) or not tenant_id.strip():
                        await message.reject(requeue=False)
                        continue
                    invalidate(tenant_id)
                    await message.ack()
                    logger.info("Invalidated AI entitlement cache tenant_id=%s", tenant_id)
                except asyncio.CancelledError:
                    raise
                except (TypeError, ValueError, json.JSONDecodeError):
                    logger.warning("Malformed subscription entitlement event: %r", message.body)
                    await message.reject(requeue=False)
                except Exception:
                    logger.exception("Subscription entitlement invalidation failed; retrying")
                    await message.reject(requeue=True)
    finally:
        await connection.close()
