from __future__ import annotations

from datetime import datetime, timezone
from enum import Enum
from uuid import uuid4

from pydantic import BaseModel, Field


class UsageSurface(str, Enum):
    FIN = "FIN"
    COPILOT = "COPILOT"
    TEST_LAB = "TEST_LAB"
    GOLDEN_SUITE = "GOLDEN_SUITE"
    INDEXING = "INDEXING"
    GAP_DETECTION = "GAP_DETECTION"
    BACKGROUND_WORKER = "BACKGROUND_WORKER"
    UNSPECIFIED = "UNSPECIFIED"


class UsageOperation(str, Enum):
    ROUTER = "ROUTER"
    COVERAGE = "COVERAGE"
    GENERATE = "GENERATE"
    VERIFY_B = "VERIFY_B"
    VERIFIED_CLAIM = "VERIFIED_CLAIM"
    JUDGE = "JUDGE"
    TRANSLATE = "TRANSLATE"
    QUERY_EMBEDDING = "QUERY_EMBEDDING"
    INDEX_EMBEDDING = "INDEX_EMBEDDING"
    RERANK = "RERANK"


QUOTA_TRACKED_SURFACES = (
    UsageSurface.FIN,
    UsageSurface.COPILOT,
    UsageSurface.TEST_LAB,
    UsageSurface.GOLDEN_SUITE,
    UsageSurface.GAP_DETECTION,
    UsageSurface.BACKGROUND_WORKER,
)


class UsageEventPhase(str, Enum):
    STARTED = "STARTED"
    COMPLETED = "COMPLETED"
    UNKNOWN = "UNKNOWN"


class MeasurementType(str, Enum):
    ACTUAL = "ACTUAL"
    ESTIMATED = "ESTIMATED"
    UNKNOWN = "UNKNOWN"


class UsageEvent(BaseModel):

    event_id: str = Field(default_factory=lambda: str(uuid4()))
    provider_attempt_id: str
    logical_request_id: str
    event_phase: UsageEventPhase
    tenant_id: str | None = None
    billing_period_id: str
    surface: UsageSurface = UsageSurface.UNSPECIFIED
    operation: UsageOperation
    provider: str
    model: str
    attempt_number: int = 1
    measurement_type: MeasurementType = MeasurementType.UNKNOWN
    input_units: int | None = None
    output_units: int | None = None
    documents_sent: int | None = None
    billed_units: int | None = None
    http_status: int | None = None
    error_code: str | None = None
    latency_ms: int | None = None
    rate_card_version: str | None = None
    micro_credits: int | None = None
    trace_id: str | None = None
    turn_id: str | None = None
    recorded_at: datetime = Field(default_factory=lambda: datetime.now(timezone.utc))


class DailyUsageRollup(BaseModel):

    tenant_id: str
    billing_period_id: str
    date_utc: str
    surface: str
    operation: str
    provider: str
    model: str
    completed_attempts: int = 0
    unknown_attempts: int = 0
    actual_count: int = 0
    estimated_count: int = 0
    input_units: int = 0
    output_units: int = 0
    documents_sent: int = 0
    billed_units: int = 0
    micro_credits: int = 0
    watermark_at: datetime


class PeriodUsageSummary(BaseModel):

    tenant_id: str
    billing_period_id: str
    completed_attempts: int = 0
    unknown_attempts: int = 0
    actual_count: int = 0
    estimated_count: int = 0
    input_units: int = 0
    output_units: int = 0
    documents_sent: int = 0
    billed_units: int = 0
    micro_credits: int = 0
    watermark_at: datetime | None = None
    hydrated_at: datetime = Field(default_factory=lambda: datetime.now(timezone.utc))

