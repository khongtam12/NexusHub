from __future__ import annotations

from datetime import datetime
from uuid import UUID

from pydantic import BaseModel, Field, field_validator, model_validator

from app.domain.channels import ChannelType
from app.domain.deployment import DeploymentMode


class UpdateDeploymentSettingsRequest(BaseModel):
    mode: DeploymentMode
    channel_type_modes: dict[ChannelType, DeploymentMode] = Field(default_factory=dict)
    channel_modes: dict[str, DeploymentMode] = Field(default_factory=dict)
    reason: str | None = Field(default=None, max_length=500)

    @model_validator(mode="before")
    @classmethod
    def migrate_legacy_type_overrides(cls, value):
        data = dict(value or {})
        if "channel_type_modes" in data:
            return data
        legacy_modes = data.get("channel_modes") or {}
        type_modes: dict[str, DeploymentMode] = {}
        channel_modes: dict[str, DeploymentMode] = {}
        for key, mode in legacy_modes.items():
            try:
                type_modes[ChannelType.parse(key).value] = mode
            except ValueError:
                channel_modes[str(key)] = mode
        data["channel_type_modes"] = type_modes
        data["channel_modes"] = channel_modes
        return data

    @field_validator("channel_type_modes", mode="before")
    @classmethod
    def normalize_channel_types(cls, value: dict[str, DeploymentMode]) -> dict[ChannelType, DeploymentMode]:
        return {ChannelType.parse(key): mode for key, mode in (value or {}).items() if key.strip()}

    @field_validator("channel_modes", mode="before")
    @classmethod
    def normalize_channel_ids(cls, value: dict[str, DeploymentMode]) -> dict[str, DeploymentMode]:
        result: dict[str, DeploymentMode] = {}
        for key, mode in (value or {}).items():
            channel_id = str(key).strip()
            if not channel_id:
                continue
            if len(channel_id) > 255:
                raise ValueError("channel ID must not exceed 255 characters")
            result[channel_id] = mode
        return result


class DeploymentSettingsResponse(BaseModel):
    tenant_id: UUID
    bot_version_id: UUID
    mode: DeploymentMode
    channel_type_modes: dict[ChannelType, DeploymentMode] = Field(default_factory=dict)
    channel_modes: dict[str, DeploymentMode] = Field(default_factory=dict)
    updated_by: str | None = None
    updated_at: datetime | None = None
    reason: str | None = None
    global_enabled: bool = True
