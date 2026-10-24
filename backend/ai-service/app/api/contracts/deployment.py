from __future__ import annotations

from datetime import datetime
from uuid import UUID

from pydantic import BaseModel, Field, field_validator

from app.domain.channels import ChannelType
from app.domain.deployment import DeploymentMode


class UpdateDeploymentSettingsRequest(BaseModel):
    mode: DeploymentMode
    channel_modes: dict[ChannelType, DeploymentMode] = Field(default_factory=dict)
    reason: str | None = Field(default=None, max_length=500)

    @field_validator("channel_modes", mode="before")
    @classmethod
    def normalize_channels(cls, value: dict[str, DeploymentMode]) -> dict[ChannelType, DeploymentMode]:
        return {ChannelType.parse(key): mode for key, mode in (value or {}).items() if key.strip()}


class DeploymentSettingsResponse(BaseModel):
    tenant_id: UUID
    bot_version_id: UUID
    mode: DeploymentMode
    channel_modes: dict[ChannelType, DeploymentMode] = Field(default_factory=dict)
    updated_by: str | None = None
    updated_at: datetime | None = None
    reason: str | None = None
    global_enabled: bool = True

