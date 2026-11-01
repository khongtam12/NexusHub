from __future__ import annotations

from typing import Protocol
from uuid import UUID

from app.domain.channels import ChannelIdentity


class ChannelDirectoryUnavailableError(RuntimeError):
    pass


class ChannelDirectoryPort(Protocol):
    async def list_channel_ids(self, tenant_id: UUID) -> set[str]: ...
    async def list_channels(self, tenant_id: UUID) -> list[ChannelIdentity]: ...


_channel_directory: ChannelDirectoryPort | None = None


def configure_channel_directory(port: ChannelDirectoryPort) -> None:
    global _channel_directory
    _channel_directory = port


def get_channel_directory() -> ChannelDirectoryPort:
    if _channel_directory is None:
        raise ChannelDirectoryUnavailableError("Channel directory has not been configured")
    return _channel_directory
