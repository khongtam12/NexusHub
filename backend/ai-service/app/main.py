

import logging
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))




logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")
logging.getLogger("httpx").setLevel(logging.WARNING)

from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse
from pymongo.errors import PyMongoError
from app.infrastructure.llm.errors import LLMProviderUnavailable
from app.infrastructure.http.plan_entitlements import PlanEntitlementsUnavailable, require_feature

from app.api.routers import admin_ai_evaluation, context_reconstruction, deployment, handoff, health, internal_jobs, knowledge_ai, knowledge_generations, policy_versions, prompt_versions, quality, release, test_lab
from app.bootstrap.lifespan import lifespan

app = FastAPI(title="ai-service", version="0.1.0", lifespan=lifespan)


@app.middleware("http")
async def enforce_fin_ai_plan(request: Request, call_next):
    if request.method != "OPTIONS" and request.url.path.startswith("/api/v1/fin-ai/"):
        tenant_id = request.headers.get("X-Tenant-Id")
        if not tenant_id:
            return JSONResponse(status_code=400, content={"detail": "X-Tenant-Id is required"})
        try:
            allowed, plan_code = await require_feature(tenant_id, "FIN_AI_AGENT")
        except PlanEntitlementsUnavailable:
            return JSONResponse(
                status_code=503,
                content={
                    "detail": "Plan entitlements are temporarily unavailable.",
                    "code": "PLAN_ENTITLEMENTS_UNAVAILABLE",
                },
            )
        if not allowed:
            return JSONResponse(
                status_code=403,
                content={
                    "detail": f"FIN_AI_AGENT is not included in plan {plan_code}",
                    "code": "PLAN_UPGRADE_REQUIRED",
                    "featureKey": "FIN_AI_AGENT",
                },
            )
    return await call_next(request)


@app.exception_handler(PyMongoError)
async def handle_mongo_unavailable(_request: Request, error: PyMongoError) -> JSONResponse:
    """Expose persistence outages as retryable service failures, not application bugs."""
    logging.getLogger(__name__).exception("MongoDB operation failed", exc_info=error)
    return JSONResponse(
        status_code=503,
        content={
            "detail": "AI persistence is temporarily unavailable. Please retry shortly.",
            "code": "AI_PERSISTENCE_UNAVAILABLE",
        },
    )


@app.exception_handler(LLMProviderUnavailable)
async def handle_llm_provider_unavailable(
    _request: Request,
    error: LLMProviderUnavailable,
) -> JSONResponse:
    """Return a retryable service error instead of exposing provider failures as HTTP 500."""
    logging.getLogger(__name__).warning(
        "All LLM routes are temporarily unavailable role=%s",
        error.role,
    )
    return JSONResponse(
        status_code=503,
        headers={"Retry-After": "5"},
        content={
            "detail": "The AI provider is temporarily unavailable. Please retry shortly.",
            "code": "AI_PROVIDER_UNAVAILABLE",
        },
    )


app.include_router(health.router)
app.include_router(internal_jobs.router)
app.include_router(admin_ai_evaluation.router)
app.include_router(knowledge_ai.router)
app.include_router(knowledge_generations.router)
app.include_router(context_reconstruction.router)
app.include_router(policy_versions.router)
app.include_router(prompt_versions.router)
app.include_router(test_lab.router)
app.include_router(deployment.router)
app.include_router(quality.router)
app.include_router(release.router)
app.include_router(handoff.router)


if __name__ == "__main__":
    import uvicorn

    from app.config.settings import settings

    uvicorn.run("app.main:app", host="0.0.0.0", port=settings.port, reload=True)
