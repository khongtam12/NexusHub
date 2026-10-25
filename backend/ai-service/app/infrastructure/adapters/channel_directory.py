from __future__ import annotations

from uuid import UUID

import httpx

from app.application.ports.channel_directory import ChannelDirectoryUnavailableError
from app.infrastructure.http import channel_gateway


class HttpChannelDirectoryAdapter:
    async def list_channel_ids(self, tenant_id: UUID) -> set[str]:
        try:
            channels = await channel_gateway.list_tenant_channels(str(tenant_id))
        except httpx.HTTPError as exc:
            raise ChannelDirectoryUnavailableError(str(exc)) from exc
        if not isinstance(channels, list) or any(not isinstance(channel, dict) for channel in channels):
            raise ChannelDirectoryUnavailableError("Channel Service returned an invalid channel list")
        return {
            str(channel["id"]).strip()
            for channel in channels
            if channel.get("id") and str(channel["id"]).strip()
        }
