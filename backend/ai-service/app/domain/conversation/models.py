from __future__ import annotations

from datetime import datetime, timezone
from enum import Enum
from uuid import UUID

from pydantic import BaseModel, Field, field_validator

from app.domain.channels import ChannelType
from app.domain.deployment import DeploymentMode


class TurnStatus(str, Enum):
    PROCESSING = "PROCESSING"
    AWAITING_INFO = "AWAITING_INFO"
    AWAITING_CONFIRM = "AWAITING_CONFIRM"
    EXECUTING = "EXECUTING"
    DONE = "DONE"
    HANDOFF_PENDING = "HANDOFF_PENDING"
    FAILED = "FAILED"
    CANCELLED = "CANCELLED"


class CoverageStatus(str, Enum):
    COMPLETE = "COMPLETE"
    PARTIAL = "PARTIAL"


class Urgency(str, Enum):
    LOW = "LOW"
    MEDIUM = "MEDIUM"
    HIGH = "HIGH"


class UncoveredSpan(BaseModel):
    text: str
    reason: str | None = None


class Turn(BaseModel):
    id: UUID
    conversation_id: str
    contact_id: str
    tenant_id: UUID
    bot_version_id: UUID
    deployment_mode: DeploymentMode
    channel_type: ChannelType
    inbound_message_id: str
    input_text: str
    outbound_message_id: str | None = None
    status: TurnStatus
    coverage_status: CoverageStatus
    uncovered_spans: list[UncoveredSpan] = Field(default_factory=list)
    sentiment: float | None = None
    urgency: Urgency | None = None
    started_at: datetime
    updated_at: datetime
    ended_at: datetime | None = None

    @field_validator("started_at", "updated_at", "ended_at")
    @classmethod
    def normalize_datetimes_to_utc(cls, value: datetime | None) -> datetime | None:
        if value is None:
            return None
        if value.tzinfo is None:
            return value.replace(tzinfo=timezone.utc)
        return value.astimezone(timezone.utc)


class Track(str, Enum):
    INFO = "INFO"
    READ = "READ"
    ACTION = "ACTION"


class TaskStatus(str, Enum):
    DRAFT = "DRAFT"
    READY = "READY"
    RUNNING = "RUNNING"
    NEEDS_INFO = "NEEDS_INFO"
    NEEDS_CONFIRM = "NEEDS_CONFIRM"
    BLOCKED_ON_DEP = "BLOCKED_ON_DEP"
    DONE = "DONE"
    FAILED = "FAILED"
    CANCELLED = "CANCELLED"
    ESCALATED = "ESCALATED"


class Task(BaseModel):
    id: UUID
    origin_turn_id: UUID
    last_touched_turn_id: UUID
    conversation_id: str
    tenant_id: UUID
    bot_version_id: UUID
    track: Track
    task_code: str | None = None
    query: str | None = None
    tool_code: str | None = None
    tier: int | None = None
    status: TaskStatus
    params: dict[str, object] = Field(default_factory=dict)
    depends_on: list[UUID] = Field(default_factory=list)
    confidence_raw: dict[str, object] | None = None
    confidence_calibrated: float | None = None
    result: dict[str, object] | None = None
    needs_info_prompt: str | None = None
    confirm_expires_at: datetime | None = None
    created_at: datetime
    updated_at: datetime
    resolved_at: datetime | None = None

    @field_validator("confirm_expires_at", "created_at", "updated_at", "resolved_at")
    @classmethod
    def normalize_datetimes_to_utc(cls, value: datetime | None) -> datetime | None:
        if value is None:
            return None
        if value.tzinfo is None:
            return value.replace(tzinfo=timezone.utc)
        return value.astimezone(timezone.utc)
