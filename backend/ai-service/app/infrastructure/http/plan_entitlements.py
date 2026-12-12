from __future__ import annotations

import logging
from dataclasses import dataclass
from time import monotonic

import httpx

from app.config.settings import settings
from app.infrastructure.http.client import client


logger = logging.getLogger(__name__)


class PlanEntitlementsUnavailable(RuntimeError):
    pass


@dataclass(frozen=True)
class CachedEntitlements:
    features: dict[str, bool]
    plan_code: str
    access_mode: str
    expires_at: float


_cache: dict[str, CachedEntitlements] = {}


def invalidate(tenant_id: str) -> None:
    """Evict one tenant immediately after workspace changes its subscription."""
    _cache.pop(tenant_id, None)


async def require_feature(tenant_id: str, feature_key: str) -> tuple[bool, str]:
    entitlements = _cache.get(tenant_id)
    now = monotonic()
    if entitlements is None or entitlements.expires_at <= now:
        entitlements = await _load(tenant_id, now)
    if entitlements.access_mode != "FULL":
        return False, entitlements.plan_code
    return bool(entitlements.features.get(feature_key)), entitlements.plan_code


async def _load(tenant_id: str, now: float) -> CachedEntitlements:
    url = (
        f"{settings.workspace_service_base_url.rstrip('/')}"
        f"/api/v1/tenant/{tenant_id}/subscription/entitlements"
    )
    try:
        response = await client.get(url, timeout=5.0)
        response.raise_for_status()
        payload = response.json().get("data") or {}
        resolved = CachedEntitlements(
            features=dict(payload.get("features") or {}),
            plan_code=str(payload.get("planCode") or "UNKNOWN"),
            access_mode=str(payload.get("accessMode") or "FULL"),
            expires_at=now + settings.plan_entitlement_cache_ttl_seconds,
        )
        _cache[tenant_id] = resolved
        return resolved
    except (httpx.HTTPError, ValueError, TypeError) as error:
        logger.warning("Could not resolve AI plan entitlement tenant_id=%s: %s", tenant_id, error)
        raise PlanEntitlementsUnavailable from error
