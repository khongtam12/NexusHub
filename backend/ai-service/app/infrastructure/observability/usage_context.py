from __future__ import annotations

from contextlib import contextmanager
from contextvars import ContextVar
from dataclasses import dataclass
from datetime import datetime, timezone
from typing import Iterator
from uuid import UUID

from app.domain.observability.usage_models import UsageOperation, UsageSurface


@dataclass(frozen=True)
class UsageContext:
    tenant_id: str | None = None
    surface: UsageSurface = UsageSurface.UNSPECIFIED
    operation: UsageOperation | None = None
    billing_period_id: str | None = None
    trace_id: str | None = None
    turn_id: str | None = None
    logical_request_id: str | None = None


_USAGE_CONTEXT: ContextVar[UsageContext] = ContextVar("ai_usage_context", default=UsageContext())


def current_usage_context() -> UsageContext:
    return _USAGE_CONTEXT.get()


def default_billing_period_id(now: datetime | None = None) -> str:
    dt = now or datetime.now(timezone.utc)
    return dt.strftime("%Y-%m")


def _normalize_id(value: str | UUID | None) -> str | None:
    if value is None:
        return None
    text = str(value).strip()
    return text or None


@contextmanager
def usage_scope(
    *,
    tenant_id: str | UUID | None = None,
    surface: UsageSurface | None = None,
    operation: UsageOperation | None = None,
    billing_period_id: str | None = None,
    trace_id: str | UUID | None = None,
    turn_id: str | UUID | None = None,
    logical_request_id: str | None = None,
) -> Iterator[UsageContext]:
    parent = _USAGE_CONTEXT.get()
    merged = UsageContext(
        tenant_id=_normalize_id(tenant_id) if tenant_id is not None else parent.tenant_id,
        surface=surface if surface is not None else parent.surface,
        operation=operation if operation is not None else parent.operation,
        billing_period_id=(
            billing_period_id.strip()
            if isinstance(billing_period_id, str) and billing_period_id.strip()
            else parent.billing_period_id
        ),
        trace_id=_normalize_id(trace_id) if trace_id is not None else parent.trace_id,
        turn_id=_normalize_id(turn_id) if turn_id is not None else parent.turn_id,
        logical_request_id=(
            logical_request_id if logical_request_id is not None else parent.logical_request_id
        ),
    )
    token = _USAGE_CONTEXT.set(merged)
    try:
        yield merged
    finally:
        _USAGE_CONTEXT.reset(token)

