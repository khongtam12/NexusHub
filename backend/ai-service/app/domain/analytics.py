from __future__ import annotations

from datetime import datetime
from uuid import UUID

from pydantic import BaseModel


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


class CitationRecord(BaseModel):
    id: UUID
    turn_id: UUID
    task_id: UUID
    tenant_id: UUID
    query: str
    chunk_id: UUID
    document_id: UUID
    verifier_verdict: str
    task_status: str
    created_at: datetime

