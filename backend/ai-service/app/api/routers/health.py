import asyncio

from fastapi import APIRouter, Request
from fastapi.responses import JSONResponse

router = APIRouter(tags=["health"])


@router.get("/health")
@router.get("/actuator/health")
async def health(request: Request) -> JSONResponse:
    redis_task: asyncio.Task | None = getattr(request.app.state, "subscriber_task", None)
    knowledge_task: asyncio.Task | None = getattr(request.app.state, "knowledge_sync_task", None)
    redis_alive = redis_task is not None and not redis_task.done()
    knowledge_alive = knowledge_task is not None and not knowledge_task.done()
    is_healthy = redis_alive and knowledge_alive
    body = {
        "status": "UP" if is_healthy else "DEGRADED",
        "redis_subscriber_alive": redis_alive,
        "knowledge_sync_subscriber_alive": knowledge_alive,
    }
    return JSONResponse(body, status_code=200 if is_healthy else 503)
