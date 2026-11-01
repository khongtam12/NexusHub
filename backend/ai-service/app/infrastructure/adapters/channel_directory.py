from __future__ import annotations

from uuid import UUID

import httpx

from app.application.ports.channel_directory import ChannelDirectoryUnavailableError
from app.infrastructure.http import channel_gateway
from app.domain.channels import ChannelIdentity, ChannelType


class HttpChannelDirectoryAdapter:
    async def list_channels(self, tenant_id: UUID) -> list[ChannelIdentity]:
        try:
            channels = await channel_gateway.list_tenant_channels(str(tenant_id))
        except httpx.HTTPError as exc:
            raise ChannelDirectoryUnavailableError(str(exc)) from exc
        if not isinstance(channels, list) or any(not isinstance(channel, dict) for channel in channels):
            raise ChannelDirectoryUnavailableError("Channel Service returned an invalid channel list")
        return [
            ChannelIdentity(
                id=str(channel["id"]).strip(),
                channel_type=ChannelType.parse(channel.get("channelType")),
                display_name=str(channel.get("displayName") or channel["id"]),
                active=bool(channel.get("isActive", True)),
                target_inbox_id=str((channel.get("config") or {}).get("targetInboxId") or "").strip() or None,
            )
            for channel in channels
            if channel.get("id") and str(channel["id"]).strip()
        ]

    async def list_channel_ids(self, tenant_id: UUID) -> set[str]:
        return {channel.id for channel in await self.list_channels(tenant_id)}
