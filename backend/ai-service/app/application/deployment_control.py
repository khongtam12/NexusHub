"""Single source of truth for deciding whether the agent may run or reply."""

from __future__ import annotations

import logging
from uuid import UUID

from app.config.settings import settings
from app.domain.channels import ChannelType
from app.infrastructure.persistence import deployment_store
from app.domain.deployment import DeploymentMode, RuntimeDeploymentContext
from app.schemas.deployment import DeploymentSettings

logger = logging.getLogger(__name__)


async def get_settings(tenant_id: UUID, bot_version_id: UUID) -> DeploymentSettings:
    return await deployment_store.get(tenant_id, bot_version_id)


async def resolve_mode(
    tenant_id: UUID,
    bot_version_id: UUID,
    channel_type: ChannelType | str | None,
) -> DeploymentMode:
    if not settings.fin_ai_global_enabled:
        return DeploymentMode.OFF
    try:
        deployment = await get_settings(tenant_id, bot_version_id)
    except Exception:
        logger.exception("deployment lookup failed; failing closed tenant_id=%s", tenant_id)
        return DeploymentMode.OFF
    channel = ChannelType.parse(channel_type)
    return deployment.channel_modes.get(channel, deployment.mode)


async def resolve_context(
    tenant_id: UUID,
    bot_version_id: UUID,
    channel_type: ChannelType | str | None,
) -> RuntimeDeploymentContext:
    channel = ChannelType.parse(channel_type)
    return RuntimeDeploymentContext(
        tenant_id=tenant_id,
        bot_version_id=bot_version_id,
        channel_type=channel,
        mode=await resolve_mode(tenant_id, bot_version_id, channel),
    )
