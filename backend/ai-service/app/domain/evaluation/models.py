from __future__ import annotations

from datetime import datetime
from enum import Enum
from uuid import UUID

from pydantic import BaseModel


class VerifierVerdict(str, Enum):
    SUPPORTED = "SUPPORTED"
    UNSUPPORTED = "UNSUPPORTED"
    CONFLICTING = "CONFLICTING"
    NOT_CHECKED = "NOT_CHECKED"


class Citation(BaseModel):
    id: UUID
    task_id: UUID
    chunk_id: UUID
    quoted_span: str
    rerank_score: float | None = None
    verifier_verdict: VerifierVerdict
    created_at: datetime


class ConfidenceSignalScope(str, Enum):
    ROUTER = "ROUTER"
    ANSWERABILITY = "ANSWERABILITY"
    GROUNDING = "GROUNDING"


class ConfidenceThresholdSource(str, Enum):
    DEFAULT_CONSERVATIVE = "DEFAULT_CONSERVATIVE"
    CALIBRATED = "CALIBRATED"


class ConfidenceThreshold(BaseModel):
    id: UUID
    bot_version_id: UUID
    signal_scope: ConfidenceSignalScope
    threshold_value: float
    source: ConfidenceThresholdSource
    calibrated_at: datetime | None = None
    sample_size: int | None = None

