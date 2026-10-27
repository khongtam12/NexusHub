from __future__ import annotations

from datetime import datetime
from enum import Enum
from uuid import UUID

from pydantic import BaseModel


class QualityReviewVerdict(str, Enum):
    CORRECT = "CORRECT"
    INCORRECT = "INCORRECT"
    NEEDS_REVIEW = "NEEDS_REVIEW"


class QualityReview(BaseModel):
    tenant_id: UUID
    trace_id: UUID
    verdict: QualityReviewVerdict
    note: str | None = None
    reviewed_by: str
    reviewed_at: datetime
    golden_case_id: UUID | None = None
