from __future__ import annotations

import json
import logging
from datetime import datetime, timedelta, timezone
from typing import Any

from pymongo import ASCENDING, DESCENDING, AsyncMongoClient
from pymongo.errors import DuplicateKeyError, PyMongoError

from app.config.settings import settings
from app.domain.observability.usage_models import (
    MeasurementType,
    PeriodUsageSummary,
    QUOTA_TRACKED_SURFACES,
    UsageEvent,
    UsageEventPhase,
)

logger = logging.getLogger(__name__)

_client = AsyncMongoClient(settings.mongo_uri_trace)
_events_collection = _client.get_default_database().get_collection("ai_usage_events")
_daily_collection = _client.get_default_database().get_collection("ai_usage_daily")

_REDIS_USAGE_TTL_SECONDS = 3600
_write_failure_count = 0
_registered_redis_client: Any | None = None


def set_redis_client(redis_client: Any | None) -> None:
    global _registered_redis_client
    _registered_redis_client = redis_client


def get_write_failure_count() -> int:
    return _write_failure_count


def reset_write_failure_count() -> None:
    global _write_failure_count
    _write_failure_count = 0


async def close() -> None:
    await _client.close()


async def ensure_indexes() -> None:
   
    await _events_collection.create_index(
        [("provider_attempt_id", ASCENDING), ("event_phase", ASCENDING)],
        unique=True,
    )
    await _events_collection.create_index(
        [("tenant_id", ASCENDING), ("billing_period_id", ASCENDING), ("recorded_at", ASCENDING)]
    )
    await _events_collection.create_index([("tenant_id", ASCENDING), ("recorded_at", ASCENDING)])
    await _events_collection.create_index(
        [("event_phase", ASCENDING), ("recorded_at", DESCENDING)]
    )
    await _daily_collection.create_index(
        [
            ("tenant_id", ASCENDING),
            ("billing_period_id", ASCENDING),
            ("date_utc", ASCENDING),
            ("surface", ASCENDING),
            ("operation", ASCENDING),
            ("provider", ASCENDING),
            ("model", ASCENDING),
        ],
        unique=True,
    )


def _redis_key(tenant_id: str, billing_period_id: str) -> str:
    return f"ai:usage:{tenant_id}:{billing_period_id}"


def _parse_iso(value: Any) -> datetime | None:
    if value is None:
        return None
    if isinstance(value, datetime):
        return value if value.tzinfo is not None else value.replace(tzinfo=timezone.utc)
    if isinstance(value, str):
        dt = datetime.fromisoformat(value.replace("Z", "+00:00"))
        return dt if dt.tzinfo is not None else dt.replace(tzinfo=timezone.utc)
    return None


async def record_event(event: UsageEvent, *, redis_client: Any | None = None) -> bool:
    global _write_failure_count
    doc = event.model_dump(mode="json")
    doc["recorded_at"] = event.recorded_at
    try:
        await _events_collection.insert_one(doc)
    except DuplicateKeyError:
        logger.debug(
            "Duplicate usage event ignored provider_attempt_id=%s phase=%s",
            event.provider_attempt_id,
            event.event_phase.value,
        )
        return False
    except PyMongoError as exc:
        _write_failure_count += 1
        logger.warning(
            "Failed to persist usage event provider_attempt_id=%s phase=%s failure_count=%d: %s",
            event.provider_attempt_id,
            event.event_phase.value,
            _write_failure_count,
            exc,
        )
        return False

    active_redis = redis_client if redis_client is not None else _registered_redis_client
    if (
        active_redis is not None
        and event.tenant_id
        and event.event_phase in (UsageEventPhase.COMPLETED, UsageEventPhase.UNKNOWN)
    ):
        try:
            await active_redis.delete(_redis_key(event.tenant_id, event.billing_period_id))
        except Exception as exc:
            logger.warning("Could not invalidate Redis usage cache: %s", exc)
    return True


async def rollup_daily(
    tenant_id: str,
    billing_period_id: str,
    *,
    up_to: datetime | None = None,
) -> int:
    watermark = up_to or datetime.now(timezone.utc)
    cursor = _events_collection.find({
        "tenant_id": tenant_id,
        "billing_period_id": billing_period_id,
        "event_phase": {"$in": [UsageEventPhase.COMPLETED.value, UsageEventPhase.UNKNOWN.value]},
        "recorded_at": {"$lte": watermark},
    })

    buckets: dict[tuple[str, str, str, str, str], dict[str, int]] = {}
    async for doc in cursor:
        recorded_at = _parse_iso(doc.get("recorded_at")) or watermark
        date_utc = recorded_at.astimezone(timezone.utc).strftime("%Y-%m-%d")
        key = (
            date_utc,
            str(doc.get("surface") or "UNSPECIFIED"),
            str(doc.get("operation") or "GENERATE"),
            str(doc.get("provider") or "unknown"),
            str(doc.get("model") or "unknown"),
        )
        bucket = buckets.setdefault(
            key,
            {
                "completed_attempts": 0,
                "unknown_attempts": 0,
                "actual_count": 0,
                "estimated_count": 0,
                "input_units": 0,
                "output_units": 0,
                "documents_sent": 0,
                "billed_units": 0,
                "micro_credits": 0,
            },
        )
        phase = doc.get("event_phase")
        measurement = doc.get("measurement_type")
        if phase == UsageEventPhase.COMPLETED.value:
            bucket["completed_attempts"] += 1
        elif phase == UsageEventPhase.UNKNOWN.value:
            bucket["unknown_attempts"] += 1
        if measurement == MeasurementType.ACTUAL.value:
            bucket["actual_count"] += 1
        elif measurement == MeasurementType.ESTIMATED.value:
            bucket["estimated_count"] += 1
        bucket["input_units"] += int(doc.get("input_units") or 0)
        bucket["output_units"] += int(doc.get("output_units") or 0)
        bucket["documents_sent"] += int(doc.get("documents_sent") or 0)
        bucket["billed_units"] += int(doc.get("billed_units") or 0)
        bucket["micro_credits"] += int(doc.get("micro_credits") or 0)

    upserted = 0
    for (date_utc, surface, operation, provider, model), counts in buckets.items():
        await _daily_collection.update_one(
            {
                "tenant_id": tenant_id,
                "billing_period_id": billing_period_id,
                "date_utc": date_utc,
                "surface": surface,
                "operation": operation,
                "provider": provider,
                "model": model,
            },
            {
                "$set": {
                    **counts,
                    "watermark_at": watermark,
                }
            },
            upsert=True,
        )
        upserted += 1
    return upserted


async def hydrate_period_usage(
    tenant_id: str,
    billing_period_id: str,
    redis_client: Any | None = None,
) -> PeriodUsageSummary:
    
    totals = {
        "completed_attempts": 0,
        "unknown_attempts": 0,
        "actual_count": 0,
        "estimated_count": 0,
        "input_units": 0,
        "output_units": 0,
        "documents_sent": 0,
        "billed_units": 0,
        "micro_credits": 0,
    }
    watermark: datetime | None = None

    daily_cursor = _daily_collection.find({
        "tenant_id": tenant_id,
        "billing_period_id": billing_period_id,
    })
    daily_rows: list[dict[str, Any]] = []
    async for row in daily_cursor:
        daily_rows.append(row)

    if daily_rows:
        watermarks = [_parse_iso(row.get("watermark_at")) for row in daily_rows]
        valid_watermarks = [w for w in watermarks if w is not None]
        
        if len(valid_watermarks) == len(daily_rows) and len(set(valid_watermarks)) == 1:
            watermark = valid_watermarks[0]
            for row in daily_rows:
                for field in totals:
                    totals[field] += int(row.get(field) or 0)

    event_query: dict[str, Any] = {
        "tenant_id": tenant_id,
        "billing_period_id": billing_period_id,
        "event_phase": {"$in": [UsageEventPhase.COMPLETED.value, UsageEventPhase.UNKNOWN.value]},
    }
    if watermark is not None:
        event_query["recorded_at"] = {"$gt": watermark}

    events_cursor = _events_collection.find(event_query)
    async for doc in events_cursor:
        phase = doc.get("event_phase")
        measurement = doc.get("measurement_type")
        if phase == UsageEventPhase.COMPLETED.value:
            totals["completed_attempts"] += 1
        elif phase == UsageEventPhase.UNKNOWN.value:
            totals["unknown_attempts"] += 1
        if measurement == MeasurementType.ACTUAL.value:
            totals["actual_count"] += 1
        elif measurement == MeasurementType.ESTIMATED.value:
            totals["estimated_count"] += 1
        totals["input_units"] += int(doc.get("input_units") or 0)
        totals["output_units"] += int(doc.get("output_units") or 0)
        totals["documents_sent"] += int(doc.get("documents_sent") or 0)
        totals["billed_units"] += int(doc.get("billed_units") or 0)
        totals["micro_credits"] += _normalized_micro_credits(doc)

    summary = PeriodUsageSummary(
        tenant_id=tenant_id,
        billing_period_id=billing_period_id,
        watermark_at=watermark,
        **totals,
    )

    if redis_client is not None:
        try:
            await redis_client.set(
                _redis_key(tenant_id, billing_period_id),
                summary.model_dump_json(),
                ex=_REDIS_USAGE_TTL_SECONDS,
            )
        except Exception as exc:
            logger.warning("Could not cache hydrated usage in Redis: %s", exc)

    return summary


async def get_or_hydrate_period_usage(
    tenant_id: str,
    billing_period_id: str,
    redis_client: Any | None = None,
) -> PeriodUsageSummary:
    if redis_client is not None:
        try:
            raw = await redis_client.get(_redis_key(tenant_id, billing_period_id))
            if raw:
                payload = raw.decode("utf-8") if isinstance(raw, (bytes, bytearray)) else str(raw)
                return PeriodUsageSummary.model_validate(json.loads(payload))
        except Exception as exc:
            logger.warning("Redis usage read failed; hydrating from MongoDB: %s", exc)
    return await hydrate_period_usage(tenant_id, billing_period_id, redis_client=redis_client)


def _normalized_micro_credits(doc: dict[str, Any]) -> int:
    raw = int(doc.get("micro_credits") or 0)
    if raw <= 0:
        return 0
    if str(doc.get("rate_card_version") or "").strip().lower() == "v1":
        return raw * 1_000
    return raw


_MICRO_CREDITS_SUM_EXPR = {
    "$sum": {
        "$cond": [
            {"$eq": ["$rate_card_version", "v1"]},
            {"$multiply": [{"$ifNull": ["$micro_credits", 0]}, 1000]},
            {"$ifNull": ["$micro_credits", 0]},
        ]
    }
}


_SUMMARY_FIELDS = {
    "input_tokens": "input_units",
    "output_tokens": "output_units",
    "documents": "documents_sent",
    "billed_units": "billed_units",
}


def _period_event_filter(
    billing_period_id: str,
    period_start: datetime | None,
    period_end: datetime | None,
) -> dict[str, Any]:
    exact = {"billing_period_id": billing_period_id}
    if period_start is None or period_end is None:
        return exact
    # Older events and independent workers used a UTC calendar-month key.
    return {"$or": [exact, {
        "billing_period_id": {"$regex": r"^[0-9]{4}-[0-9]{2}$"},
        "recorded_at": {"$gte": period_start, "$lt": period_end},
    }]}


async def aggregate_usage(
    tenant_id: str,
    event_filter: dict[str, Any],
    group_by: Any,
    *,
    as_of: datetime,
) -> list[dict[str, Any]]:
    match = {
        **event_filter,
        "tenant_id": tenant_id,
        "event_phase": {"$in": [UsageEventPhase.COMPLETED.value, UsageEventPhase.UNKNOWN.value]},
        "recorded_at": {**event_filter.get("recorded_at", {}), "$lte": as_of},
    }
    cursor = await _events_collection.aggregate([
        {"$match": match},
        {"$group": {
            "_id": group_by,
            "calls": {"$sum": 1},
            **{name: {"$sum": f"${field}"} for name, field in _SUMMARY_FIELDS.items()},
            "micro_credits": _MICRO_CREDITS_SUM_EXPR,
        }},
    ], maxTimeMS=5000)
    return [row async for row in cursor]


async def read_period_breakdown(
    tenant_id: str,
    billing_period_id: str,
    period_start: datetime | None,
    period_end: datetime | None,
    as_of: datetime,
) -> list[dict[str, Any]]:
    return await aggregate_usage(
        tenant_id, _period_event_filter(billing_period_id, period_start, period_end),
        {"surface": "$surface", "operation": "$operation", "measurement": "$measurement_type"},
        as_of=as_of,
    )


async def read_quota_usage(
    tenant_id: str,
    billing_period_id: str,
    period_start: datetime | None,
    period_end: datetime | None,
) -> int:
    match = _period_event_filter(billing_period_id, period_start, period_end)
    match["surface"] = {"$in": [surface.value for surface in QUOTA_TRACKED_SURFACES]}
    rows = await aggregate_usage(tenant_id, match, None, as_of=datetime.now(timezone.utc))
    return rows[0]["micro_credits"] if rows else 0


async def read_daily_breakdown(
    tenant_id: str, first_day: datetime, as_of: datetime,
) -> list[dict[str, Any]]:
    return await aggregate_usage(
        tenant_id, {"recorded_at": {"$gte": first_day}},
        {"$dateToString": {"format": "%Y-%m-%d", "date": "$recorded_at", "timezone": "UTC"}},
        as_of=as_of,
    )


async def get_reconciliation_report(
    *,
    tenant_id: str | None = None,
    billing_period_id: str | None = None,
    stale_started_seconds: int = 120,
    now: datetime | None = None,
) -> dict[str, Any]:
    query: dict[str, Any] = {}
    if tenant_id:
        query["tenant_id"] = tenant_id
    if billing_period_id:
        query["billing_period_id"] = billing_period_id

    started_by_attempt: dict[str, dict[str, Any]] = {}
    terminal_attempts: set[str] = set()
    measurement_counts = {
        MeasurementType.ACTUAL.value: 0,
        MeasurementType.ESTIMATED.value: 0,
        MeasurementType.UNKNOWN.value: 0,
    }
    unmeasured_sources: dict[tuple[str, str, str, str, str], int] = {}
    by_surface: dict[str, dict[str, int]] = {}

    cursor = _events_collection.find(query)
    async for doc in cursor:
        attempt_id = str(doc.get("provider_attempt_id") or "")
        phase = str(doc.get("event_phase") or "")
        surface = str(doc.get("surface") or "UNSPECIFIED")
        operation = str(doc.get("operation") or "GENERATE")
        provider = str(doc.get("provider") or "unknown")
        model = str(doc.get("model") or "unknown")

        if phase == UsageEventPhase.STARTED.value:
            started_by_attempt[attempt_id] = doc
            continue

        terminal_attempts.add(attempt_id)
        measurement = str(doc.get("measurement_type") or MeasurementType.UNKNOWN.value)
        if measurement in measurement_counts:
            measurement_counts[measurement] += 1

        surface_stats = by_surface.setdefault(
            surface,
            {"attempts": 0, "input_units": 0, "output_units": 0, "documents_sent": 0, "billed_units": 0},
        )
        surface_stats["attempts"] += 1
        surface_stats["input_units"] += int(doc.get("input_units") or 0)
        surface_stats["output_units"] += int(doc.get("output_units") or 0)
        surface_stats["documents_sent"] += int(doc.get("documents_sent") or 0)
        surface_stats["billed_units"] += int(doc.get("billed_units") or 0)

        if measurement in (MeasurementType.ESTIMATED.value, MeasurementType.UNKNOWN.value):
            key = (surface, operation, provider, model, measurement)
            unmeasured_sources[key] = unmeasured_sources.get(key, 0) + 1

    cutoff = (now or datetime.now(timezone.utc)) - timedelta(seconds=stale_started_seconds)
    orphaned_started: list[dict[str, Any]] = []
    for attempt_id, doc in started_by_attempt.items():
        if attempt_id in terminal_attempts:
            continue
        recorded_at = _parse_iso(doc.get("recorded_at"))
        if recorded_at is not None and recorded_at <= cutoff:
            orphaned_started.append({
                "provider_attempt_id": attempt_id,
                "logical_request_id": doc.get("logical_request_id"),
                "tenant_id": doc.get("tenant_id"),
                "billing_period_id": doc.get("billing_period_id"),
                "surface": doc.get("surface"),
                "operation": doc.get("operation"),
                "provider": doc.get("provider"),
                "model": doc.get("model"),
                "started_at": recorded_at.isoformat(),
            })

    total_terminal = sum(measurement_counts.values())
    ratios = {
        key: round(count / total_terminal, 4) if total_terminal > 0 else 0.0
        for key, count in measurement_counts.items()
    }

    return {
        "tenant_id": tenant_id,
        "billing_period_id": billing_period_id,
        "total_terminal_attempts": total_terminal,
        "write_failure_count": _write_failure_count,
        "measurement_counts": measurement_counts,
        "measurement_ratios": ratios,
        "orphaned_started_count": len(orphaned_started),
        "orphaned_started": orphaned_started,
        "by_surface": by_surface,
        "unmeasured_sources": [
            {
                "surface": s,
                "operation": op,
                "provider": p,
                "model": m,
                "measurement_type": mt,
                "count": c,
            }
            for (s, op, p, m, mt), c in sorted(unmeasured_sources.items())
        ],
    }

