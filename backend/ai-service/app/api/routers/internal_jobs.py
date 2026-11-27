from uuid import UUID

from fastapi import APIRouter
from fastapi.responses import JSONResponse

from app.application.analytics import gap_detection_jobs
from app.application.knowledge.knowledge_sync import resync_tenant

router = APIRouter(prefix="/internal/jobs", tags=["internal-jobs"])


@router.post("/gap-detection")
async def trigger_gap_detection(tenantId: str) -> JSONResponse:
    try:
        run = await gap_detection_jobs.run_for_tenant(UUID(tenantId), trigger="INTERNAL")
    except gap_detection_jobs.GapDetectionAlreadyRunning:
        return JSONResponse({"detail": "Gap detection is already running"}, status_code=409)
    return JSONResponse({
        "status": run.status,
        "handoffsProcessed": run.handoffs_processed,
        "handoffsWaitingForReply": run.handoffs_waiting_for_reply,
        "handoffsFailed": run.handoffs_failed,
        "clustersSkippedAsDismissed": run.clusters_skipped_as_dismissed,
        "clustersSkippedAsPromoted": run.clusters_skipped_as_promoted,
        "suggestionsCreated": run.suggestions_created,
        "suggestionsMerged": run.suggestions_merged,
    })


@router.post("/knowledge-resync")
async def trigger_knowledge_resync(tenantId: str) -> JSONResponse:
    return JSONResponse(await resync_tenant(tenantId))
