from __future__ import annotations

import asyncio
from uuid import UUID

import pytest

from app.application.analytics import gap_detection_jobs

TENANT_A = UUID("00000000-0000-0000-0000-00000000000a")
TENANT_B = UUID("00000000-0000-0000-0000-00000000000b")


@pytest.fixture
def harness(monkeypatch):
    state = {"locked": set(), "runs": {}, "released": [], "tenants": [], "fail": set()}

    async def try_acquire_lock(tenant_id, owner, now, ttl):
        if tenant_id in state["locked"]:
            return False
        state["locked"].add(tenant_id)
        return True

    async def release_lock(tenant_id, owner):
        state["locked"].discard(tenant_id)
        state["released"].append(tenant_id)

    async def insert_run(run):
        state["runs"][run.id] = run.model_copy()

    async def save_run(run):
        state["runs"][run.id] = run.model_copy()

    async def detect(tenant_id):
        if tenant_id in state["fail"]:
            raise RuntimeError("boom")
        return {"handoffsProcessed": 3, "handoffsWaitingForReply": 1, "handoffsFailed": 4, "suggestionsCreated": 2,
                "clustersSkippedAsDismissed": 5, "clustersSkippedAsPromoted": 6}

    async def tenants(created_before):
        return list(state["tenants"])

    store = gap_detection_jobs.gap_detection_store
    monkeypatch.setattr(store, "try_acquire_lock", try_acquire_lock)
    monkeypatch.setattr(store, "release_lock", release_lock)
    monkeypatch.setattr(store, "insert_run", insert_run)
    monkeypatch.setattr(store, "save_run", save_run)
    monkeypatch.setattr(gap_detection_jobs.gap_detection, "run", detect)
    monkeypatch.setattr(
        gap_detection_jobs.analytics_store, "list_tenants_with_pending_handoffs", tenants
    )
    return state


async def test_successful_run_records_counts_and_releases_lock(harness):
    run = await gap_detection_jobs.run_for_tenant(TENANT_A)

    assert run.status == "SUCCEEDED"
    assert (run.handoffs_processed, run.handoffs_waiting_for_reply, run.suggestions_created) == (3, 1, 2)
    assert run.handoffs_failed == 4
    assert (run.clusters_skipped_as_dismissed, run.clusters_skipped_as_promoted) == (5, 6)
    assert run.finished_at is not None
    assert harness["runs"][run.id].status == "SUCCEEDED"
    assert TENANT_A not in harness["locked"]


async def test_failed_run_is_recorded_and_still_releases_lock(harness):
    harness["fail"].add(TENANT_A)

    run = await gap_detection_jobs.run_for_tenant(TENANT_A)

    assert run.status == "FAILED"
    assert run.error == "boom"
    assert TENANT_A not in harness["locked"]


async def test_locked_tenant_raises_already_running(harness):
    harness["locked"].add(TENANT_A)

    with pytest.raises(gap_detection_jobs.GapDetectionAlreadyRunning):
        await gap_detection_jobs.run_for_tenant(TENANT_A)
    assert harness["runs"] == {}


async def test_manual_run_returns_running_then_finishes_in_background(harness):
    run = await gap_detection_jobs.start_manual_run(TENANT_A, "user-1")

    assert run.status == "RUNNING"
    assert run.trigger == "MANUAL"
    assert run.triggered_by == "user-1"
    await asyncio.gather(*gap_detection_jobs._background_tasks)
    assert harness["runs"][run.id].status == "SUCCEEDED"


async def test_scan_once_skips_locked_tenants_and_counts_failures(harness):
    harness["tenants"] = [TENANT_A, TENANT_B]
    harness["locked"].add(TENANT_A)
    harness["fail"].add(TENANT_B)

    summary = await gap_detection_jobs.scan_once()

    assert summary == {"tenants": 2, "skippedLocked": 1, "failed": 1}


async def test_lock_is_released_even_when_saving_the_run_fails(harness, monkeypatch):
    async def failing_save(run):
        raise RuntimeError("mongo down")

    monkeypatch.setattr(gap_detection_jobs.gap_detection_store, "save_run", failing_save)

    run = await gap_detection_jobs.run_for_tenant(TENANT_A)

    assert run.status == "SUCCEEDED"
    assert TENANT_A in harness["released"]
    assert TENANT_A not in harness["locked"]
