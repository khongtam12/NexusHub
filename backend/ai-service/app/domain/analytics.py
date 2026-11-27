from __future__ import annotations

from datetime import datetime
from uuid import UUID

from pydantic import BaseModel, Field


class HandoffTask(BaseModel):
    query: str
    reason: str | None = None


class HandoffRecord(BaseModel):
    id: UUID
    turn_id: UUID
    conversation_id: str
    tenant_id: UUID
    query: str
    reason: str
    handoff_message_id: str | None = None
    created_at: datetime
    processed: bool = False
    tasks: list[HandoffTask] = Field(default_factory=list)
    gap_outcome: str | None = None
    attempts: int = 0
    last_error: str | None = None


class GapDetectionRun(BaseModel):
    id: UUID
    tenant_id: UUID
    trigger: str  # SCHEDULED | MANUAL | INTERNAL
    triggered_by: str | None = None
    status: str  # RUNNING | SUCCEEDED | FAILED
    started_at: datetime
    finished_at: datetime | None = None
    handoffs_processed: int = 0
    handoffs_waiting_for_reply: int = 0
    handoffs_failed: int = 0
    clusters_skipped_as_dismissed: int = 0
    clusters_skipped_as_promoted: int = 0
    suggestions_created: int = 0
    suggestions_merged: int = 0
    error: str | None = None


class CitationRecord(BaseModel):
    id: UUID
    # Copilot không có turn của Fin → None; task_id là id của lần gợi ý.
    turn_id: UUID | None = None
    task_id: UUID
    tenant_id: UUID
    query: str
    chunk_id: UUID
    document_id: UUID
    verifier_verdict: str
    task_status: str
    created_at: datetime
    # FIN | COPILOT. Bản ghi cũ không có trường này được coi là FIN.
    source: str = "FIN"

