from __future__ import annotations

from app.config.settings import settings
from app.infrastructure.http.client import client
from app.infrastructure.http.contracts import CHANNELS_BY_TENANT

_TIMEOUT = 10.0


async def list_tenant_channels(tenant_id: str) -> list[dict]:
    response = await client.get(
        f"{settings.channel_service_base_url}{CHANNELS_BY_TENANT.format(tenant_id=tenant_id)}",
        headers={"X-Tenant-Id": tenant_id},
        timeout=_TIMEOUT,
    )
    response.raise_for_status()
    return response.json()
