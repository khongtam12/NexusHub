import logging
from enum import Enum
from typing import Any
import redis.asyncio as redis
import json
from app.config import settings

logger = logging.getLogger(__name__)

CHANNEL_PREFIX = "ai:process:"

class ProcessEventType(str, Enum):
    STARTED       = "agent.started"         # Agent tiếp nhận yêu cầu
    STEP          = "agent.processing.step" # Đang thực hiện bước nào đó
    COMPLETED     = "agent.completed"       # Hoàn thành, kết quả ở trường data
    FAILED        = "agent.failed"          # Thất bại / handoff



def _make_event(event_type: ProcessEventType, *, step: str | None = None, data: Any = None) -> dict:
    """
    Tạo payload chuẩn cho 1 sự kiện.
    Cấu trúc:
    {
        "type": "agent.processing.step",
        "step": "Đang tìm kiếm tài liệu...",   // chỉ có khi type=STEP
        "data": { ... }                           // chỉ có khi type=COMPLETED
    }
    """
    payload: dict[str, Any] = {"type": event_type.value}
    if step is not None:
        payload["step"] = step
    if data is not None:
        payload["data"] = data
    return payload


_publish_client: redis.Redis | None = None


def _get_client() -> redis.Redis:
    global _publish_client
    if _publish_client is None:
        _publish_client = redis.Redis.from_url(f"redis://{settings.redis_addr}")
    return _publish_client


async def emit_event(
        conversation_id: str,
        event_type: ProcessEventType,
        *,
        step: str | None = None,
        data: Any = None,
) -> None:

    try:
        channel = f"{CHANNEL_PREFIX}{conversation_id}"
        payload = _make_event(event_type, step=step, data=data)
        client = _get_client()
        await client.publish(channel, json.dumps(payload, ensure_ascii=False))
    except Exception:
        logger.warning("Failed to emit process event for conversation_id=%s", conversation_id)


# --- Clarification retry counter ------------------------------------------------
# Lưu số lần AI đã hỏi lại người dùng cho mỗi cuộc hội thoại.
# Key tự hết hạn sau 1 giờ (TTL=3600s) để tránh tích luỹ dữ liệu rác.
_CLARIFY_KEY_PREFIX = "ai:clarify_count:"
_CLARIFY_TTL_SECONDS = 3600  # 1 giờ


async def increment_clarification_count(conversation_id: str) -> int:
    """Tăng đếm số lần hỏi lại và trả về giá trị mới (bắt đầu từ 1)."""
    try:
        client = _get_client()
        key = f"{_CLARIFY_KEY_PREFIX}{conversation_id}"
        count = await client.incr(key)
        await client.expire(key, _CLARIFY_TTL_SECONDS)
        return int(count)
    except Exception:
        logger.warning("Failed to increment clarification count for conversation_id=%s", conversation_id)
        return 1  # fail-open: coi như lần đầu để không bỏ lỡ cơ hội hỏi lại


async def reset_clarification_count(conversation_id: str) -> None:
    """Xóa counter khi AI đã HANDOFF hoặc trả lời thành công."""
    try:
        client = _get_client()
        key = f"{_CLARIFY_KEY_PREFIX}{conversation_id}"
        await client.delete(key)
    except Exception:
        logger.warning("Failed to reset clarification count for conversation_id=%s", conversation_id)


async def close() -> None:
    global _publish_client
    if _publish_client is not None:
        await _publish_client.aclose()
        _publish_client = None
