"""Persisted identity and lifecycle of a tenant AI agent version."""

from datetime import datetime
from enum import Enum
from uuid import UUID

from pydantic import BaseModel


class BotVersionStatus(str, Enum):
    ACTIVE = "ACTIVE"
    ARCHIVED = "ARCHIVED"


class BotVersionRecord(BaseModel):
    id: UUID
    tenant_id: UUID
    version: int
    status: BotVersionStatus
    created_at: datetime
    updated_at: datetime
