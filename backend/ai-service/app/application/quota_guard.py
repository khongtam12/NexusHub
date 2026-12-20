from __future__ import annotations

import logging
import os
from contextlib import contextmanager
from dataclasses import dataclass
from enum import Enum
from time import monotonic
from typing import Iterator

from app.domain.observability.rate_card import (
    MICRO_CREDITS_PER_CREDIT,
    credits_to_micro_credits,
    default_plan_credits,
)
from app.domain.observability.usage_models import UsageSurface
from app.infrastructure.http import plan_entitlements
from app.infrastructure.http.plan_entitlements import CachedEntitlements, PlanEntitlementsUnavailable
from app.infrastructure.observability import usage_store
from app.infrastructure.observability.usage_context import default_billing_period_id

logger = logging.getLogger(__name__)

MAX_CONCURRENT_TURNS_PER_TENANT = 5
MAX_PROVIDER_CALLS_PER_TURN = 25
INDEXING_RATE_LIMIT_PER_MINUTE = 120

_active_turns_by_tenant: dict[str, int] = {}
_indexing_window: dict[str, list[float]] = {}


class QuotaStatus(str, Enum):
    ALLOWED = "ALLOWED"
    WARNING_80 = "WARNING_80"
    AI_QUOTA_EXCEEDED = "AI_QUOTA_EXCEEDED"
    AI_QUOTA_UNAVAILABLE = "AI_QUOTA_UNAVAILABLE"
    INDEXING_RATE_LIMITED = "INDEXING_RATE_LIMITED"


@dataclass(frozen=True)
class QuotaDecision:
    status: QuotaStatus
    billing_period_id: str | None = None
    plan_code: str | None = None
    used_micro_credits: int = 0
    limit_micro_credits: int | None = None
    warning_threshold_reached: bool = False
    reason: str | None = None

    @property
    def allowed(self) -> bool:
        return self.status in (QuotaStatus.ALLOWED, QuotaStatus.WARNING_80)


def is_enforcement_enabled() -> bool:
    return os.getenv("AI_QUOTA_ENFORCEMENT_ENABLED", "false").strip().lower() in {
        "1",
        "true",
        "yes",
        "on",
    }


def topup_granted_micro(entitlements: CachedEntitlements) -> int:
    return max(0, int(getattr(entitlements, "ai_credits_topup_granted_micro", 0) or 0))


def credit_limits(entitlements: CachedEntitlements) -> tuple[int | None, int, int | None]:
    adjustment = entitlements.ai_credits_adjustment_delta * MICRO_CREDITS_PER_CREDIT
    topup_micro = topup_granted_micro(entitlements)
    if entitlements.ai_credits_unlimited:
        return None, adjustment, None
    base = entitlements.ai_credits_limit
    if base is None:
        base = default_plan_credits(entitlements.plan_code, entitlements.subscription_status)
    base_micro = credits_to_micro_credits(base)
    return base_micro, adjustment, max(0, base_micro + adjustment) + topup_micro


def quota_status(used_micro: int, limit_micro: int | None, enforcing: bool) -> QuotaStatus:
    if not enforcing or limit_micro is None:
        return QuotaStatus.ALLOWED
    if used_micro >= limit_micro:
        return QuotaStatus.AI_QUOTA_EXCEEDED
    if used_micro * 100 >= limit_micro * 80:
        return QuotaStatus.WARNING_80
    return QuotaStatus.ALLOWED


@contextmanager
def track_tenant_turn_concurrency(tenant_id: str) -> Iterator[bool]:
    current = _active_turns_by_tenant.get(tenant_id, 0)
    if current >= MAX_CONCURRENT_TURNS_PER_TENANT:
        yield False
        return
    _active_turns_by_tenant[tenant_id] = current + 1
    try:
        yield True
    finally:
        remaining = _active_turns_by_tenant.get(tenant_id, 1) - 1
        if remaining <= 0:
            _active_turns_by_tenant.pop(tenant_id, None)
        else:
            _active_turns_by_tenant[tenant_id] = remaining


def check_indexing_policy(tenant_id: str, *, now: float | None = None) -> QuotaDecision:
    ts = now if now is not None else monotonic()
    cutoff = ts - 60.0
    timestamps = [t for t in _indexing_window.get(tenant_id, []) if t >= cutoff]
    if len(timestamps) >= INDEXING_RATE_LIMIT_PER_MINUTE:
        _indexing_window[tenant_id] = timestamps
        logger.warning("Indexing rate limit reached tenant_id=%s count=%d/min", tenant_id, len(timestamps))
        return QuotaDecision(
            status=QuotaStatus.INDEXING_RATE_LIMITED,
            reason="INDEXING_RATE_LIMITED",
        )
    timestamps.append(ts)
    _indexing_window[tenant_id] = timestamps
    return QuotaDecision(status=QuotaStatus.ALLOWED)


async def check_quota(
    tenant_id: str,
    surface: UsageSurface,
) -> QuotaDecision:
    
    if surface is UsageSurface.INDEXING:
        return check_indexing_policy(tenant_id)

    try:
        entitlements = await plan_entitlements.get_ai_quota_entitlements(tenant_id)
    except PlanEntitlementsUnavailable:
        if not is_enforcement_enabled():
            return QuotaDecision(
                status=QuotaStatus.ALLOWED,
                billing_period_id=default_billing_period_id(),
                reason="ENFORCEMENT_DISABLED",
            )
        logger.warning(
            "AI quota unavailable (entitlements unreachable) tenant_id=%s surface=%s",
            tenant_id,
            surface.value,
        )
        return QuotaDecision(
            status=QuotaStatus.AI_QUOTA_UNAVAILABLE,
            reason="ENTITLEMENTS_UNAVAILABLE",
        )

    billing_period_id = entitlements.billing_period_id or default_billing_period_id()
    if entitlements.ai_credits_unlimited:
        return QuotaDecision(
            status=QuotaStatus.ALLOWED,
            billing_period_id=billing_period_id,
            plan_code=entitlements.plan_code,
        )

    _, _, limit_micro = credit_limits(entitlements)

    try:
        used_micro = await usage_store.read_quota_usage(
            tenant_id, billing_period_id,
            entitlements.current_period_start, entitlements.current_period_end,
        )
    except Exception as exc:
        if not is_enforcement_enabled():
            return QuotaDecision(
                status=QuotaStatus.ALLOWED,
                billing_period_id=billing_period_id,
                plan_code=entitlements.plan_code,
                limit_micro_credits=limit_micro,
                reason="ENFORCEMENT_DISABLED",
            )
        logger.warning(
            "AI quota unavailable (usage ledger error) tenant_id=%s surface=%s: %s",
            tenant_id,
            surface.value,
            exc,
        )
        return QuotaDecision(
            status=QuotaStatus.AI_QUOTA_UNAVAILABLE,
            billing_period_id=billing_period_id,
            plan_code=entitlements.plan_code,
            limit_micro_credits=limit_micro,
            reason="USAGE_LEDGER_UNAVAILABLE",
        )

    status = quota_status(used_micro, limit_micro, is_enforcement_enabled())
    warning = status in (QuotaStatus.WARNING_80, QuotaStatus.AI_QUOTA_EXCEEDED)
    if warning:
        logger.warning(
            "AI quota status=%s tenant_id=%s surface=%s period=%s used_micro=%d limit_micro=%d",
            status.value, tenant_id, surface.value, billing_period_id, used_micro, limit_micro,
        )
    return QuotaDecision(
        status=status,
        billing_period_id=billing_period_id,
        plan_code=entitlements.plan_code,
        used_micro_credits=used_micro,
        limit_micro_credits=limit_micro,
        warning_threshold_reached=warning,
        reason=status.value if status is QuotaStatus.AI_QUOTA_EXCEEDED else None,
    )

