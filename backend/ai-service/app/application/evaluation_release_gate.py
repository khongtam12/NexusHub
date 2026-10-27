from __future__ import annotations

import asyncio
from uuid import UUID

from app.infrastructure.persistence import test_lab_store


async def status(tenant_id: UUID, bot_version_id: UUID) -> dict[str, object]:
    counts, latest = await asyncio.gather(
        test_lab_store.golden_summary(tenant_id, bot_version_id),
        test_lab_store.latest_suite_run(tenant_id, bot_version_id),
    )
    total = counts["draft"] + counts["approved"]
    suite_ready = counts["approved"] > 0 and counts["draft"] == 0
    release_ready = bool(
        suite_ready and latest and latest.total > 0
        and latest.passed == latest.total and latest.failed == 0 and latest.errored == 0
    )
    return {
        "total": total,
        "draft": counts["draft"],
        "approved": counts["approved"],
        "suite_ready": suite_ready,
        "release_ready": release_ready,
        "last_run_total": latest.total if latest else 0,
        "last_run_passed": latest.passed if latest else 0,
        "last_run_failed": (latest.failed + latest.errored) if latest else 0,
        "last_run_at": latest.created_at if latest else None,
    }
