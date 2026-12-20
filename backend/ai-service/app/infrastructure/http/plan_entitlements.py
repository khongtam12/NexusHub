from __future__ import annotations

import logging
from dataclasses import dataclass
from datetime import datetime, timezone
from time import monotonic

import httpx

from app.config.settings import settings
from app.infrastructure.http.client import client


logger = logging.getLogger(__name__)


class PlanEntitlementsUnavailable(RuntimeError):
    pass


_ENTITLEMENT_STALE_GRACE_SECONDS = 300.0


@dataclass(frozen=True)
class CachedEntitlements:
    features: dict[str, bool]
    plan_code: str
    access_mode: str
    expires_at: float
    subscription_status: str = "ACTIVE"
    billing_period_id: str | None = None
    ai_credits_limit: int | None = None
    ai_credits_unlimited: bool = False
    ai_credits_adjustment_delta: int = 0
    ai_credits_topup_granted_micro: int = 0
    stale_until: float = 0.0
    current_period_start: datetime | None = None
    current_period_end: datetime | None = None


@dataclass(frozen=True)
class CachedKnowledgeQuotaStatus:
    over_quota: bool
    used_bytes: int
    limit_bytes: int | None
    expires_at: float


_KNOWLEDGE_QUOTA_CACHE_TTL_SECONDS = 15.0
_cache: dict[str, CachedEntitlements] = {}
_quota_cache: dict[str, CachedKnowledgeQuotaStatus] = {}


def invalidate(tenant_id: str) -> None:
    _cache.pop(tenant_id, None)
    _quota_cache.pop(tenant_id, None)


async def is_knowledge_over_quota(tenant_id: str) -> bool:
    now = monotonic()
    cached = _quota_cache.get(tenant_id)
    if cached is not None and cached.expires_at > now:
        return cached.over_quota

    url = (
        f"{settings.knowledge_service_base_url.rstrip('/')}"
        f"/api/v1/knowledge/internal/tenants/{tenant_id}/quota-status"
    )
    try:
        response = await client.get(url, timeout=3.0)
        response.raise_for_status()
        payload = response.json() or {}
        over_quota = bool(payload.get("overQuota", False))
        used_bytes = int(payload.get("usedBytes") or 0)
        raw_limit = payload.get("limitBytes")
        limit_bytes = int(raw_limit) if raw_limit is not None else None
        _quota_cache[tenant_id] = CachedKnowledgeQuotaStatus(
            over_quota=over_quota,
            used_bytes=used_bytes,
            limit_bytes=limit_bytes,
            expires_at=now + _KNOWLEDGE_QUOTA_CACHE_TTL_SECONDS,
        )
        return over_quota
    except (httpx.HTTPError, ValueError, TypeError) as error:
        logger.warning("Could not resolve knowledge quota status tenant_id=%s: %s", tenant_id, error)
        return False


async def require_feature(tenant_id: str, feature_key: str) -> tuple[bool, str]:
    entitlements = _cache.get(tenant_id)
    now = monotonic()
    if entitlements is None or entitlements.expires_at <= now:
        entitlements = await _load(tenant_id, now)
    if entitlements.access_mode != "FULL":
        return False, entitlements.plan_code
    return bool(entitlements.features.get(feature_key)), entitlements.plan_code


def _derive_billing_period_id(payload: dict) -> str | None:
    status = str(payload.get("subscriptionStatus") or "").strip().upper()
    start = str(payload.get("currentPeriodStart") or "").strip()
    end = str(payload.get("currentPeriodEnd") or "").strip()
    if status == "TRIAL" and start:
        return f"trial:{start}"
    if start and end:
        return f"{start}..{end}"
    return None


def _period_boundary(value: str | None) -> datetime | None:
    if not value:
        return None
    boundary = datetime.fromisoformat(value)
    return boundary.replace(tzinfo=timezone.utc) if boundary.tzinfo is None else boundary.astimezone(timezone.utc)


async def get_ai_quota_entitlements(tenant_id: str) -> CachedEntitlements:
    cached = _cache.get(tenant_id)
    now = monotonic()
    if cached is not None and cached.expires_at > now:
        return cached
    try:
        return await _load(tenant_id, now)
    except PlanEntitlementsUnavailable:
        if cached is not None and cached.stale_until > now:
            logger.warning(
                "Using last-confirmed entitlements within grace window tenant_id=%s",
                tenant_id,
            )
            return cached
        raise


async def _load(tenant_id: str, now: float) -> CachedEntitlements:
    url = (
        f"{settings.workspace_service_base_url.rstrip('/')}"
        f"/api/v1/tenant/{tenant_id}/subscription/entitlements"
    )
    try:
        response = await client.get(url, timeout=5.0)
        response.raise_for_status()
        payload = response.json().get("data") or {}
        quotas = payload.get("quotas") or {}
        ai_quota = quotas.get("AI_CREDITS") or {}
        raw_limit = ai_quota.get("limit")
        ai_credits_limit = int(raw_limit) if raw_limit is not None else None
        ai_credits_unlimited = bool(ai_quota.get("unlimited", False))
        raw_delta = payload.get("aiCreditsAdjustmentDelta")
        ai_credits_delta = int(raw_delta) if raw_delta is not None else 0
        raw_topup = payload.get("aiCreditsTopupGrantedMicro")
        ai_credits_topup_granted_micro = max(0, int(raw_topup)) if raw_topup is not None else 0
        ttl = settings.plan_entitlement_cache_ttl_seconds
        resolved = CachedEntitlements(
            features=dict(payload.get("features") or {}),
            plan_code=str(payload.get("planCode") or "UNKNOWN"),
            access_mode=str(payload.get("accessMode") or "FULL"),
            expires_at=now + ttl,
            subscription_status=str(payload.get("subscriptionStatus") or "ACTIVE"),
            billing_period_id=_derive_billing_period_id(payload),
            ai_credits_limit=ai_credits_limit,
            ai_credits_unlimited=ai_credits_unlimited,
            ai_credits_adjustment_delta=ai_credits_delta,
            ai_credits_topup_granted_micro=ai_credits_topup_granted_micro,
            stale_until=now + ttl + _ENTITLEMENT_STALE_GRACE_SECONDS,
            current_period_start=_period_boundary(payload.get("currentPeriodStart")),
            current_period_end=_period_boundary(payload.get("currentPeriodEnd")),
        )
        _cache[tenant_id] = resolved
        return resolved
    except (httpx.HTTPError, ValueError, TypeError) as error:
        logger.warning("Could not resolve AI plan entitlement tenant_id=%s: %s", tenant_id, error)
        raise PlanEntitlementsUnavailable from error
