

import logging
import sys
from uuid import UUID, uuid4
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))




logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")
logging.getLogger("httpx").setLevel(logging.WARNING)

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from starlette.exceptions import HTTPException as StarletteHTTPException
from pymongo.errors import PyMongoError
from app.infrastructure.llm.errors import LLMProviderUnavailable
from app.infrastructure.http.plan_entitlements import PlanEntitlementsUnavailable, require_feature

from app.api.routers import admin_ai_evaluation, context_reconstruction, deployment, handoff, health, integrations, internal_jobs, knowledge_ai, knowledge_generations, policy_versions, prompt_versions, quality, release, test_lab
from app.bootstrap.lifespan import lifespan
from app.api.routers import tenant_ai_usage

app = FastAPI(title="ai-service", version="0.1.0", lifespan=lifespan)


def _trace_id(request: Request) -> str:
    candidate = request.headers.get("X-Trace-Id")
    if candidate:
        try:
            return str(UUID(candidate))
        except ValueError:
            pass
    return str(uuid4())


def _http_error_code(detail: object, status_code: int) -> str:
    if isinstance(detail, str):
        candidate = detail.split(":", 1)[0].strip()
        if candidate.replace("_", "").isalnum() and candidate.upper() == candidate:
            return candidate
    return "REQUEST_REJECTED" if status_code < 500 else "INTERNAL_ERROR"


def _http_error_message(detail: object, status_code: int) -> str:
    if status_code >= 500:
        return "An unexpected error occurred. Please try again."
    if not isinstance(detail, str) or not detail.strip():
        return "The request could not be completed."
    message = detail.split(":", 1)[1].strip() if ":" in detail else detail.strip()
    technical_markers = (
        "sqlstate", "psqlexception", "pymongo", "traceback", "caused by:",
        "org.springframework", "java.lang.", "select ", "insert into ",
        "update ", "delete from ", "duplicate key", "constraint ",
        "connection refused", "ssl handshake", "node_modules",
    )
    if any(marker in message.lower() for marker in technical_markers):
        return "The request could not be completed."
    return message


@app.middleware("http")
async def enforce_fin_ai_plan(request: Request, call_next):
    if (request.method != "OPTIONS" and request.url.path.startswith("/api/v1/fin-ai/")
            and not request.url.path.startswith("/api/v1/fin-ai/usage/")):
        tenant_id = request.headers.get("X-Tenant-Id")
        if not tenant_id:
            trace_id = _trace_id(request)
            return JSONResponse(
                status_code=400,
                headers={"X-Trace-Id": trace_id},
                content={"code": "TENANT_ID_REQUIRED", "message": "X-Tenant-Id is required", "traceId": trace_id},
            )
        try:
            allowed, plan_code = await require_feature(tenant_id, "FIN_AI_AGENT")
        except PlanEntitlementsUnavailable:
            trace_id = _trace_id(request)
            return JSONResponse(
                status_code=503,
                headers={"X-Trace-Id": trace_id},
                content={
                    "code": "PLAN_ENTITLEMENTS_UNAVAILABLE",
                    "message": "Plan entitlements are temporarily unavailable.",
                    "traceId": trace_id,
                },
            )
        if not allowed:
            trace_id = _trace_id(request)
            return JSONResponse(
                status_code=403,
                headers={"X-Trace-Id": trace_id},
                content={
                    "code": "PLAN_UPGRADE_REQUIRED",
                    "message": f"FIN_AI_AGENT is not included in plan {plan_code}",
                    "traceId": trace_id,
                    "featureKey": "FIN_AI_AGENT",
                },
            )
    return await call_next(request)


@app.exception_handler(PyMongoError)
async def handle_mongo_unavailable(_request: Request, error: PyMongoError) -> JSONResponse:
    """Expose persistence outages as retryable service failures, not application bugs."""
    logging.getLogger(__name__).exception("MongoDB operation failed", exc_info=error)
    trace_id = _trace_id(_request)
    return JSONResponse(
        status_code=503,
        headers={"X-Trace-Id": trace_id},
        content={
            "code": "AI_PERSISTENCE_UNAVAILABLE",
            "message": "AI persistence is temporarily unavailable. Please retry shortly.",
            "traceId": trace_id,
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
    trace_id = _trace_id(_request)
    return JSONResponse(
        status_code=503,
        headers={"Retry-After": "5", "X-Trace-Id": trace_id},
        content={
            "code": "AI_PROVIDER_UNAVAILABLE",
            "message": "The AI provider is temporarily unavailable. Please retry shortly.",
            "traceId": trace_id,
        },
    )


@app.exception_handler(RequestValidationError)
async def handle_validation_error(request: Request, error: RequestValidationError) -> JSONResponse:
    trace_id = _trace_id(request)
    logging.getLogger(__name__).info(
        "Request validation failed traceId=%s method=%s path=%s errors=%s",
        trace_id,
        request.method,
        request.url.path,
        error.errors(),
    )
    return JSONResponse(
        status_code=422,
        headers={"X-Trace-Id": trace_id},
        content={
            "code": "VALIDATION_ERROR",
            "message": "Some request fields are invalid.",
            "traceId": trace_id,
        },
    )


@app.exception_handler(StarletteHTTPException)
async def handle_http_error(request: Request, error: StarletteHTTPException) -> JSONResponse:
    trace_id = _trace_id(request)
    code = _http_error_code(error.detail, error.status_code)
    message = _http_error_message(error.detail, error.status_code)
    if error.status_code >= 500:
        logging.getLogger(__name__).error(
            "HTTP service error traceId=%s method=%s path=%s detail=%r",
            trace_id,
            request.method,
            request.url.path,
            error.detail,
        )
    return JSONResponse(
        status_code=error.status_code,
        headers={"X-Trace-Id": trace_id},
        content={"code": code, "message": message, "traceId": trace_id},
    )


@app.exception_handler(Exception)
async def handle_unexpected_error(request: Request, error: Exception) -> JSONResponse:
    """Log diagnostics internally and expose only a correlation id to callers."""
    trace_id = _trace_id(request)
    logging.getLogger(__name__).exception(
        "Unhandled AI service error traceId=%s method=%s path=%s",
        trace_id,
        request.method,
        request.url.path,
        exc_info=error,
    )
    return JSONResponse(
        status_code=500,
        headers={"X-Trace-Id": trace_id},
        content={
            "code": "INTERNAL_ERROR",
            "message": "An unexpected error occurred. Please try again.",
            "traceId": trace_id,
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
app.include_router(tenant_ai_usage.router)
app.include_router(deployment.router)
app.include_router(deployment.internal_router)
app.include_router(quality.router)
app.include_router(release.router)
app.include_router(handoff.router)
app.include_router(integrations.router)


if __name__ == "__main__":
    import uvicorn

    from app.config.settings import settings

    uvicorn.run("app.main:app", host="0.0.0.0", port=settings.port, reload=True)
