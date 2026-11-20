"""Single source of truth for deciding whether the agent may run or reply."""

from __future__ import annotations

import logging
from uuid import UUID

from app.config.settings import settings
from app.domain.channels import ChannelType
from app.infrastructure.persistence import deployment_store
from app.domain.deployment import DeploymentMode, RuntimeDeploymentContext
from app.domain.deployment import DeploymentSettings
from app.application.ports.channel_directory import get_channel_directory

logger = logging.getLogger(__name__)


class UnknownChannelIdsError(ValueError):
    def __init__(self, channel_ids: set[str]):
        self.channel_ids = channel_ids
        super().__init__(f"Unknown channels for tenant: {', '.join(sorted(channel_ids))}")


async def get_settings(tenant_id: UUID, bot_version_id: UUID | None = None) -> DeploymentSettings:
    return await deployment_store.get(tenant_id, bot_version_id)


async def resolve_mode(
    tenant_id: UUID,
    bot_version_id: UUID | None,
    channel_type: ChannelType | str | None,
    channel_id: str | None = None,
) -> DeploymentMode:
    if not settings.fin_ai_global_enabled:
        return DeploymentMode.OFF
    try:
        deployment = await get_settings(tenant_id, bot_version_id)
    except Exception:
        logger.exception("deployment lookup failed; failing closed tenant_id=%s", tenant_id)
        return DeploymentMode.OFF
    # Tenant OFF is an emergency halt and must dominate every saved override.
    if deployment.mode is DeploymentMode.OFF:
        return DeploymentMode.OFF
    channel = ChannelType.parse(channel_type)
    normalized_channel_id = (channel_id or "").strip()
    if normalized_channel_id and normalized_channel_id in deployment.channel_modes:
        return deployment.channel_modes[normalized_channel_id]
    return deployment.channel_type_modes.get(channel, deployment.mode)


async def resolve_context(
    tenant_id: UUID,
    bot_version_id: UUID,
    channel_type: ChannelType | str | None,
    channel_id: str | None = None,
) -> RuntimeDeploymentContext:
    channel = ChannelType.parse(channel_type)
    normalized_channel_id = (channel_id or "").strip() or None
    return RuntimeDeploymentContext(
        tenant_id=tenant_id,
        bot_version_id=bot_version_id,
        channel_id=normalized_channel_id,
        channel_type=channel,
        mode=await resolve_mode(tenant_id, bot_version_id, channel, normalized_channel_id),
    )


async def update_settings(
    tenant_id: UUID,
    bot_version_id: UUID | None,
    mode: DeploymentMode,
    channel_type_modes: dict[ChannelType, DeploymentMode],
    channel_modes: dict[str, DeploymentMode],
    actor: str,
    reason: str | None,
) -> DeploymentSettings:
    if channel_modes:
        known_ids = await get_channel_directory().list_channel_ids(tenant_id)
        unknown_ids = set(channel_modes) - known_ids
        if unknown_ids:
            raise UnknownChannelIdsError(unknown_ids)
    return await deployment_store.update(
        tenant_id,
        bot_version_id,
        mode,
        channel_type_modes,
        channel_modes,
        actor,
        reason,
    )
