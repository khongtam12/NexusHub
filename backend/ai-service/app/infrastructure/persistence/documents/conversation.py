from __future__ import annotations

from datetime import datetime

from pydantic import BaseModel, Field


class TurnDocument(BaseModel):
    id: str
    conversation_id: str
    contact_id: str
    tenant_id: str
    bot_version_id: str
    deployment_mode: str
    channel_type: str
    inbound_message_id: str
    input_text: str
    outbound_message_id: str | None = None
    status: str
    coverage_status: str
    uncovered_spans: list[dict[str, object]] = Field(default_factory=list)
    sentiment: float | None = None
    urgency: str | None = None
    started_at: datetime
    updated_at: datetime
    ended_at: datetime | None = None


class TaskDocument(BaseModel):
    id: str
    origin_turn_id: str
    last_touched_turn_id: str
    conversation_id: str
    tenant_id: str
    bot_version_id: str
    track: str
    task_code: str | None = None
    query: str | None = None
    tool_code: str | None = None
    tier: int | None = None
    status: str
    params: dict[str, object] = Field(default_factory=dict)
    depends_on: list[str] = Field(default_factory=list)
    confidence_raw: dict[str, object] | None = None
    confidence_calibrated: float | None = None
    result: dict[str, object] | None = None
    needs_info_prompt: str | None = None
    confirm_expires_at: datetime | None = None
    created_at: datetime
    updated_at: datetime
    resolved_at: datetime | None = None

