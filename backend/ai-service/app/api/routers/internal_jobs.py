from uuid import UUID

from fastapi import APIRouter
from fastapi.responses import JSONResponse

from app.application.analytics import gap_detection
from app.application.knowledge.knowledge_sync import resync_tenant

router = APIRouter(prefix="/internal/jobs", tags=["internal-jobs"])


@router.post("/gap-detection")
async def trigger_gap_detection(tenantId: str) -> JSONResponse:
    return JSONResponse(await gap_detection.run(UUID(tenantId)))


@router.post("/knowledge-resync")
async def trigger_knowledge_resync(tenantId: str) -> JSONResponse:
    return JSONResponse(await resync_tenant(tenantId))
