from datetime import date, datetime
from typing import Literal

from pydantic import BaseModel

from app.domain.observability.usage_models import MeasurementType


class UsageTotals(BaseModel):
    calls: int = 0
    input_tokens: int = 0
    output_tokens: int = 0
    billed_units: int = 0
    documents: int = 0
    micro_credits: int = 0


class UsageSummary(BaseModel):
    as_of: datetime
    enforcement_enabled: bool
    billing_period_id: str
    current_period_start: datetime | None
    current_period_end: datetime | None
    plan_code: str
    subscription_status: str
    used_micro_credits: int
    quota_tracked_micro_credits: int
    indexing_observed_micro_credits: int
    base_limit_micro_credits: int | None
    admin_adjustment_micro_credits: int
    topup_granted_micro_credits: int = 0
    effective_limit_micro_credits: int | None
    unlimited: bool
    quota_status: Literal["ALLOWED", "WARNING_80", "AI_QUOTA_EXCEEDED", "AI_QUOTA_UNAVAILABLE"]
    measurement_counts: dict[MeasurementType, int]
    measurement_ratios: dict[MeasurementType, float]
    total_input_tokens: int
    total_output_tokens: int
    total_rerank_documents: int
    total_rerank_billed_units: int
    total_provider_calls: int
    by_surface: dict[str, UsageTotals]
    by_operation: dict[str, UsageTotals]


class DailyUsage(UsageTotals):
    date_utc: date


class DailyUsageResponse(BaseModel):
    as_of: datetime
    days: list[DailyUsage]
