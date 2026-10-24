from __future__ import annotations

from datetime import datetime, timezone
from typing import Any, Awaitable, Callable, TypeVar
from uuid import UUID, uuid4

from pydantic import BaseModel

from app.domain.observability.models import SpanType, TraceSpan
from app.infrastructure.observability import trace_store
from app.infrastructure.llm import gateway as llm_gateway

T = TypeVar("T")


def now() -> datetime:
    return datetime.now(timezone.utc)


def summarize(value: Any) -> dict[str, Any] | None:
    if value is None:
        return None
    if isinstance(value, BaseModel):
        return value.model_dump(mode="json")
    if isinstance(value, dict):
        return value
    return {"value": str(value)}


async def traced(
    operation: Callable[[], Awaitable[T]],
    *,
    turn_id: UUID,
    tenant_id: UUID,
    bot_version_id: UUID,
    span_type: SpanType,
    input_obj: Any,
    task_id: UUID | None = None,
    provider_used: str | None = None,
    model_used: str | None = None,
) -> T:
    started = now()
    if model_used is not None:
        llm_gateway.clear_last_call_metadata()
    result = await operation()
    if model_used is not None:
        call = llm_gateway.get_last_call_metadata()
        if call is not None:
            provider_used = call.provider.value
            model_used = call.model
    await trace_store.emit(
        TraceSpan(
            id=uuid4(),
            turn_id=turn_id,
            task_id=task_id,
            tenant_id=tenant_id,
            bot_version_id=bot_version_id,
            span_type=span_type,
            input_summary=summarize(input_obj),
            output_summary=summarize(result),
            provider_used=provider_used,
            model_used=model_used,
            latency_ms=int((now() - started).total_seconds() * 1000),
            started_at=started,
        )
    )
    return result
