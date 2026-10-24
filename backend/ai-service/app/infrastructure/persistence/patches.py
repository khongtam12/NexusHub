from __future__ import annotations

from datetime import datetime
from uuid import UUID

from pydantic import BaseModel, ConfigDict

from app.domain.conversation.models import CoverageStatus, TaskStatus, TurnStatus, UncoveredSpan, Urgency


class TurnPatch(BaseModel):
    model_config = ConfigDict(extra="forbid")

    status: TurnStatus | None = None
    coverage_status: CoverageStatus | None = None
    uncovered_spans: list[UncoveredSpan] | None = None
    sentiment: float | None = None
    urgency: Urgency | None = None
    outbound_message_id: str | None = None
    ended_at: datetime | None = None


class TaskPatch(BaseModel):
    model_config = ConfigDict(extra="forbid")

    last_touched_turn_id: UUID | None = None
    status: TaskStatus | None = None
    task_code: str | None = None
    query: str | None = None
    params: dict[str, object] | None = None
    confidence_raw: dict[str, object] | None = None
    confidence_calibrated: float | None = None
    result: dict[str, object] | None = None
    needs_info_prompt: str | None = None
    resolved_at: datetime | None = None
