"""Điều phối job phát hiện gap: chạy định kỳ cho mọi tenant có handoff chờ
xử lý, hoặc chạy tay cho một tenant (docs/knowledge-completion-plan.md GĐ2).

Mỗi lần chạy giữ khoá theo tenant (`gap_detection_store`) và ghi một bản
`GapDetectionRun` để UI hiện "lần chạy gần nhất".
"""

from __future__ import annotations

import asyncio
import logging
from datetime import datetime, timedelta, timezone
from uuid import UUID, uuid4

from app.application.analytics import gap_detection
from app.config.settings import settings
from app.domain.analytics import GapDetectionRun
from app.infrastructure.persistence import analytics_store, gap_detection_store

logger = logging.getLogger(__name__)

LOCK_TTL = timedelta(minutes=30)
STARTUP_DELAY_SECONDS = 60
_OWNER = f"ai-service-{uuid4()}"
# Giữ tham chiếu tới task chạy tay để không bị GC giữa chừng.
_background_tasks: set[asyncio.Task] = set()


class GapDetectionAlreadyRunning(Exception):
    pass


def _now() -> datetime:
    return datetime.now(timezone.utc)


async def _execute(run: GapDetectionRun) -> GapDetectionRun:
    try:
        result = await gap_detection.run(run.tenant_id)
        run.status = "SUCCEEDED"
        run.handoffs_processed = result["handoffsProcessed"]
        run.handoffs_waiting_for_reply = result.get("handoffsWaitingForReply", 0)
        run.handoffs_failed = result.get("handoffsFailed", 0)
        run.clusters_skipped_as_dismissed = result.get("clustersSkippedAsDismissed", 0)
        run.clusters_skipped_as_promoted = result.get("clustersSkippedAsPromoted", 0)
        run.suggestions_created = result["suggestionsCreated"]
        run.suggestions_merged = result.get("suggestionsMerged", 0)
    except Exception as error:
        logger.exception("Gap detection failed tenant=%s", run.tenant_id)
        run.status = "FAILED"
        run.error = str(error)[:500]
    finally:
        run.finished_at = _now()
        try:
            await gap_detection_store.save_run(run)
        except Exception:
            logger.exception("Could not save gap detection run=%s tenant=%s", run.id, run.tenant_id)
        finally:
            await gap_detection_store.release_lock(run.tenant_id, _OWNER)
    return run


async def _begin(tenant_id: UUID, trigger: str, triggered_by: str | None) -> GapDetectionRun:
    now = _now()
    if not await gap_detection_store.try_acquire_lock(tenant_id, _OWNER, now, LOCK_TTL):
        raise GapDetectionAlreadyRunning(str(tenant_id))
    run = GapDetectionRun(
        id=uuid4(), tenant_id=tenant_id, trigger=trigger, triggered_by=triggered_by,
        status="RUNNING", started_at=now,
    )
    try:
        await gap_detection_store.insert_run(run)
    except Exception:
        await gap_detection_store.release_lock(tenant_id, _OWNER)
        raise
    return run


async def run_for_tenant(tenant_id: UUID, trigger: str = "SCHEDULED") -> GapDetectionRun:
    return await _execute(await _begin(tenant_id, trigger, None))


async def start_manual_run(tenant_id: UUID, triggered_by: str | None) -> GapDetectionRun:
    """Lấy khoá + ghi bản RUNNING ngay (để trả 202 kèm run), phần quét chạy nền."""
    run = await _begin(tenant_id, "MANUAL", triggered_by)
    task = asyncio.create_task(_execute(run.model_copy()))
    _background_tasks.add(task)
    task.add_done_callback(_background_tasks.discard)
    return run


async def latest_run(tenant_id: UUID) -> GapDetectionRun | None:
    return await gap_detection_store.latest_run(tenant_id)


async def scan_once() -> dict:
    tenant_ids = await analytics_store.list_tenants_with_pending_handoffs(
        _now() - gap_detection.reply_window()
    )
    summary = {"tenants": len(tenant_ids), "skippedLocked": 0, "failed": 0}
    for tenant_id in tenant_ids:
        try:
            run = await run_for_tenant(tenant_id)
            if run.status == "FAILED":
                summary["failed"] += 1
        except GapDetectionAlreadyRunning:
            summary["skippedLocked"] += 1
    return summary


async def run_forever() -> None:
    await asyncio.sleep(STARTUP_DELAY_SECONDS)
    while True:
        try:
            summary = await scan_once()
            if summary["tenants"]:
                logger.info("Gap detection scan result=%s", summary)
        except asyncio.CancelledError:
            raise
        except Exception:
            logger.exception("Gap detection scan failed")
        await asyncio.sleep(settings.gap_detection_interval_seconds)
