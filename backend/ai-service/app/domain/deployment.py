"""Deployment state used by the Fin AI runtime."""

from __future__ import annotations

from datetime import datetime
from enum import Enum
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field

from app.domain.channels import ChannelType


class DeploymentMode(str, Enum):
    """Whether an agent is disabled, evaluated silently, or customer-facing."""

    OFF = "OFF"
    SHADOW = "SHADOW"
    LIVE = "LIVE"


class RuntimeDeploymentContext(BaseModel):

    model_config = ConfigDict(frozen=True)

    tenant_id: UUID
    bot_version_id: UUID
    channel_id: str | None = None
    channel_type: ChannelType
    mode: DeploymentMode

    @property
    def customer_visible(self) -> bool:
        return self.mode == DeploymentMode.LIVE


class DeploymentSettings(BaseModel):
    tenant_id: UUID
    bot_version_id: UUID
    mode: DeploymentMode = DeploymentMode.OFF
    channel_type_modes: dict[ChannelType, DeploymentMode] = Field(default_factory=dict)
    channel_modes: dict[str, DeploymentMode] = Field(default_factory=dict)
    updated_by: str | None = None
    updated_at: datetime | None = None
    reason: str | None = None
