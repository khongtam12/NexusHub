"""RabbitMQ subscriber — Epic 2 (knowledge-epic2-ai-sync-plan-v0.1.md §3.1).

Cùng cấu trúc `app/clients/redis_subscriber.py` (task chạy nền, sở hữu bởi
`app.main`'s lifespan, cancel + await lúc shutdown) — KHÔNG debounce, khác
`redis_subscriber`: mỗi event content-changed xử lý độc lập ngay, không cần
gộp nhiều event của cùng 1 content trong 1 cửa sổ thời gian.

Queue "knowledge.content.changed" do knowledge-service khai báo topology
(RabbitMQConfig.java, kèm dead-letter exchange/queue) — module này chỉ khai
báo lại đúng tên queue để consume, KHÔNG tự tạo topology mới (đúng convention
`AttributeDefinitionDeletedEventListener` bên contact-service: "Khong tu khai
bao lai Queue bean - topology do service khac khai bao duy nhat").
"""

from __future__ import annotations

import json
import logging
from collections.abc import Awaitable, Callable
from dataclasses import dataclass

import aio_pika

from app.config import settings

logger = logging.getLogger(__name__)

QUEUE_NAME = "knowledge.content.changed"


@dataclass(frozen=True)
class ContentChangedEvent:
    content_id: str
    tenant_id: str
    action: str  # "PUBLISHED" | "ARCHIVED" | "DELETED"
    fin_enabled: bool
    # B0.5 (knowledge-b0-index-sync-fix-plan-v0.1.md §4) -- trước B0 knowledge
    # -service đã gửi copilotEnabled=false ngầm định trong mọi payload cũ hơn
    # (field chưa tồn tại phía producer); default False ở _parse_event giữ
    # đúng hành vi cũ cho message tồn đọng trong queue lúc deploy.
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
            # passive=True -- chỉ KIỂM TRA queue đã tồn tại, không tự khai
            # báo lại thuộc tính. knowledge-service (RabbitMQConfig.java) là
            # chủ sở hữu topology thật (queue durable + x-dead-letter-exchange
            # /x-dead-letter-routing-key trỏ DLQ riêng). declare_queue
            # thường (không passive) ở đây từng gây lỗi thật lúc test:
            # "PRECONDITION_FAILED - inequivalent arg 'x-dead-letter-exchange'"
            # -- RabbitMQ coi khai báo lại queue đã tồn tại với argument khác
            # là xung đột, đóng channel ngay. passive=True tránh hẳn lớp lỗi
            # này.
            queue = await channel.declare_queue(QUEUE_NAME, passive=True)
            # Ack/reject thủ công thay vì `async with message.process()`: nếu
            # bắt exception BÊN TRONG context đó, message.process() không
            # còn thấy exception nào -> tự ACK thành công, message lỗi bị
            # mất thay vì vào DLQ (ngược đúng mục đích DLX/DLQ đã khai báo ở
            # RabbitMQConfig.java). Ngược lại nếu để exception lọt ra ngoài
            # `async with`, nó phá luôn vòng lặp `async for` bên ngoài (dừng
            # cả consumer). Ack/reject tay cho toàn quyền: reject(requeue=
            # False) -> đúng route sang DLQ, vòng lặp không bị phá.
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
                        await on_message(event)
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
