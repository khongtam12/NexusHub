from datetime import datetime, time, timedelta, timezone
from secrets import compare_digest
from typing import Annotated

from fastapi import APIRouter, Depends, Header, HTTPException, Query, Response
from pymongo.errors import PyMongoError

from app.api.contracts.tenant_ai_usage import DailyUsage, DailyUsageResponse, UsageSummary, UsageTotals
from app.api.dependencies import require_tenant_id
from app.application import quota_guard
from app.config.settings import settings
from app.domain.observability.usage_models import (
    MeasurementType, QUOTA_TRACKED_SURFACES, UsageOperation, UsageSurface,
)
from app.infrastructure.http import plan_entitlements
from app.infrastructure.observability import usage_store
from app.infrastructure.observability.usage_context import default_billing_period_id

def require_gateway(
    token: Annotated[str | None, Header(alias="X-AI-Usage-Gateway-Token")] = None,
) -> None:
    expected = settings.ai_usage_gateway_token.get_secret_value()
    if not expected:
        raise HTTPException(503, "AI_USAGE_UNAVAILABLE: AI usage is temporarily unavailable.")
    if not token or not compare_digest(token.encode(), expected.encode()):
        raise HTTPException(403, "PERMISSION_DENIED: AI usage requires workspace billing access.")


router = APIRouter(
    prefix="/api/v1/fin-ai/usage", tags=["tenant-ai-usage"], dependencies=[Depends(require_gateway)],
)
TenantHeader = Annotated[str | None, Header(alias="X-Tenant-Id")]


def _add_totals(target: UsageTotals, values: UsageTotals) -> None:
    for field in UsageTotals.model_fields:
        setattr(target, field, getattr(target, field) + getattr(values, field))


@router.get("/summary")
async def usage_summary(response: Response, x_tenant_id: TenantHeader = None) -> UsageSummary:
    tenant = str(require_tenant_id(x_tenant_id))
    as_of = datetime.now(timezone.utc)
    try:
        entitlements = await plan_entitlements.get_ai_quota_entitlements(tenant)
        period_id = entitlements.billing_period_id or default_billing_period_id(as_of)
        rows = await usage_store.read_period_breakdown(
            tenant, period_id, entitlements.current_period_start, entitlements.current_period_end, as_of,
        )
    except (plan_entitlements.PlanEntitlementsUnavailable, PyMongoError) as exc:
        raise HTTPException(503, "AI_QUOTA_UNAVAILABLE: AI usage is temporarily unavailable.") from exc

    totals = UsageTotals()
    by_surface: dict[str, UsageTotals] = {}
    by_operation: dict[str, UsageTotals] = {}
    counts = dict.fromkeys(MeasurementType, 0)
    surfaces = {value.value: value for value in UsageSurface}
    operations = {value.value: value for value in UsageOperation}
    measurements = {value.value: value for value in MeasurementType}
    for row in rows:
        key = row["_id"]
        tally = UsageTotals.model_validate(row)
        surface = surfaces.get(key.get("surface"), UsageSurface.UNSPECIFIED).value
        operation = operations.get(key.get("operation"))
        measurement = measurements.get(key.get("measurement"), MeasurementType.UNKNOWN)
        _add_totals(totals, tally)
        _add_totals(by_surface.setdefault(surface, UsageTotals()), tally)
        _add_totals(by_operation.setdefault(operation.value if operation else "UNSPECIFIED", UsageTotals()), tally)
        counts[measurement] += tally.calls

    used_for_quota = sum(by_surface.get(surface.value, UsageTotals()).micro_credits for surface in QUOTA_TRACKED_SURFACES)
    rerank = by_operation.get(UsageOperation.RERANK.value, UsageTotals())
    base, adjustment, limit = quota_guard.credit_limits(entitlements)
    enforcing = quota_guard.is_enforcement_enabled()
    response.headers["Cache-Control"] = "private, no-store"
    return UsageSummary(
        as_of=as_of,
        enforcement_enabled=enforcing,
        billing_period_id=period_id,
        current_period_start=entitlements.current_period_start,
        current_period_end=entitlements.current_period_end,
        plan_code=entitlements.plan_code,
        subscription_status=entitlements.subscription_status,
        used_micro_credits=totals.micro_credits,
        quota_tracked_micro_credits=used_for_quota,
        indexing_observed_micro_credits=by_surface.get(UsageSurface.INDEXING.value, UsageTotals()).micro_credits,
        base_limit_micro_credits=base,
        admin_adjustment_micro_credits=adjustment,
        topup_granted_micro_credits=quota_guard.topup_granted_micro(entitlements),
        effective_limit_micro_credits=limit,
        unlimited=entitlements.ai_credits_unlimited,
        quota_status=quota_guard.quota_status(used_for_quota, limit, enforcing),
        measurement_counts=counts,
        measurement_ratios={key: count / totals.calls if totals.calls else 0 for key, count in counts.items()},
        total_input_tokens=totals.input_tokens,
        total_output_tokens=totals.output_tokens,
        total_rerank_documents=rerank.documents,
        total_rerank_billed_units=rerank.billed_units,
        total_provider_calls=totals.calls,
        by_surface=by_surface,
        by_operation=by_operation,
    )


@router.get("/daily")
async def daily_usage(
    response: Response, days: Annotated[int, Query(ge=7, le=90)] = 30, x_tenant_id: TenantHeader = None,
) -> DailyUsageResponse:
    tenant = str(require_tenant_id(x_tenant_id))
    as_of = datetime.now(timezone.utc)
    first_day = as_of.date() - timedelta(days=days - 1)
    rows = await usage_store.read_daily_breakdown(tenant, datetime.combine(first_day, time.min, timezone.utc), as_of)
    by_day = {row["_id"]: row for row in rows}
    dates = [first_day + timedelta(days=offset) for offset in range(days)]
    response.headers["Cache-Control"] = "private, no-store"
    return DailyUsageResponse(as_of=as_of, days=[
        DailyUsage(date_utc=day, **by_day.get(day.isoformat(), {})) for day in dates
    ])
