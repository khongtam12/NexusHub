from __future__ import annotations

import asyncio
import logging
import random
from contextvars import ContextVar
from dataclasses import dataclass
from time import perf_counter

import httpx

from app.config.settings import settings
from app.infrastructure.llm.prompts import VERIFY_RESPONSE_SCHEMA, VERIFY_SYSTEM_PROMPT
from app.infrastructure.llm.errors import LLMProviderUnavailable
from app.infrastructure.llm.fingerprints import base_url_fingerprint
from app.infrastructure.llm.providers import gemini
from app.infrastructure.llm.registry import (
    ROLE_CAPABILITY,
    Capability,
    adapter_for,
    embedders,
    rerankers,
    structured_callers,
    validate_routes,
)
from app.infrastructure.llm.routing import EMBEDDING_PROFILE, ROLE_ROUTES, ModelRoute
from app.infrastructure.llm.types import EmbeddingTaskType, Provider, Role, StructuredCallResult

logger = logging.getLogger(__name__)


@dataclass(frozen=True)
class LLMCallMetadata:
    role: Role
    provider: Provider
    model: str
    base_url_fingerprint: str | None = None
    input_tokens: int | None = None
    output_tokens: int | None = None


_LAST_CALL: ContextVar[LLMCallMetadata | None] = ContextVar("last_llm_call", default=None)

EMBEDDING_DIM = EMBEDDING_PROFILE.dimension
ROLE_CONFIG = {
    role: (routes[0].provider, routes[0].model) for role, routes in ROLE_ROUTES.items()
}
ROLE_FALLBACK_CONFIG = {
    role: [(route.provider, route.model) for route in routes]
    for role, routes in ROLE_ROUTES.items()
}

_CALLERS = structured_callers()
_EMBEDDERS = embedders()
_RERANKERS = rerankers()
_RETRIABLE_STATUS = {429, 500, 502, 503, 504}
_MAX_RETRIES_PER_PROVIDER = 2
_RETRY_DELAY_SECONDS = 1.0


def _retry_delay(attempt: int) -> float:
    return random.uniform(0, min(4.0, _RETRY_DELAY_SECONDS * 2 ** (attempt - 1)))

_to_gemini_schema = gemini.to_schema


def clear_last_call_metadata() -> None:
    _LAST_CALL.set(None)


def get_last_call_metadata() -> LLMCallMetadata | None:
    return _LAST_CALL.get()


def validate_configuration(require_keys: bool = True) -> None:
    routes = {
        role: candidates for role, candidates in ROLE_ROUTES.items()
        if role is not Role.JUDGE or settings.judge_enabled
    }
    validate_routes(routes, require_keys=require_keys)
    generator = ROLE_ROUTES[Role.GENERATOR][0]
    verifier = ROLE_ROUTES[Role.VERIFIER][0]
    if generator.provider == verifier.provider:
        logger.warning(
            "generator and verifier share provider=%s; independent verification is reduced",
            generator.provider.value,
        )
    judge = ROLE_ROUTES[Role.JUDGE][0]
    if settings.judge_enabled and judge == generator:
        logger.warning(
            "judge and generator share provider/model=%s/%s; judge remains advisory",
            judge.provider.value,
            judge.model,
        )
    for role, routes in ROLE_ROUTES.items():
        logger.info(
            "llm route configured role=%s routes=%s",
            role.value,
            [f"{route.provider.value}/{route.model}@{route.base_url}" for route in routes],
        )
    logger.info(
        "embedding profile configured id=%s provider=%s model=%s dimension=%s collection=%s",
        EMBEDDING_PROFILE.profile_id,
        EMBEDDING_PROFILE.route.provider.value,
        EMBEDDING_PROFILE.route.model,
        EMBEDDING_PROFILE.dimension,
        EMBEDDING_PROFILE.vector_collection,
    )


async def _structured_call_with_fallback(role: Role, prompt: str, schema: dict) -> str:
    last_error: Exception | None = None
    routes = ROLE_ROUTES[role]
    for route in routes:
        adapter_for(route, ROLE_CAPABILITY[role])
        caller = _CALLERS[route.provider]
        for attempt in range(1, _MAX_RETRIES_PER_PROVIDER + 1):
            started_at = perf_counter()
            # Record the attempted route before I/O so callers can persist which
            # primary/fallback route actually failed, without exposing its API key.
            _LAST_CALL.set(
                LLMCallMetadata(
                    role=role,
                    provider=route.provider,
                    model=route.model,
                    base_url_fingerprint=base_url_fingerprint(route),
                )
            )
            try:
                raw_result = await caller(route, prompt, schema)
                result = (
                    raw_result
                    if isinstance(raw_result, StructuredCallResult)
                    else StructuredCallResult(text=raw_result)
                )
                _LAST_CALL.set(
                    LLMCallMetadata(
                        role=role,
                        provider=route.provider,
                        model=route.model,
                        base_url_fingerprint=base_url_fingerprint(route),
                        input_tokens=result.input_tokens,
                        output_tokens=result.output_tokens,
                    )
                )
                logger.info(
                    "llm call succeeded role=%s provider=%s model=%s attempt=%s latency_ms=%s",
                    role.value,
                    route.provider.value,
                    route.model,
                    attempt,
                    round((perf_counter() - started_at) * 1000),
                )
                return result.text
            except httpx.HTTPStatusError as exc:
                status = exc.response.status_code
                logger.warning(
                    "llm call failed role=%s provider=%s model=%s attempt=%s status=%s latency_ms=%s",
                    role.value,
                    route.provider.value,
                    route.model,
                    attempt,
                    status,
                    round((perf_counter() - started_at) * 1000),
                )
                if status not in _RETRIABLE_STATUS:
                    raise
                last_error = exc
            except httpx.TimeoutException as exc:
                last_error = exc
                logger.warning(
                    "llm call timed out role=%s provider=%s model=%s attempt=%s latency_ms=%s",
                    role.value,
                    route.provider.value,
                    route.model,
                    attempt,
                    round((perf_counter() - started_at) * 1000),
                )
            if attempt < _MAX_RETRIES_PER_PROVIDER:
                await asyncio.sleep(_retry_delay(attempt))
        logger.warning(
            "llm route exhausted role=%s provider=%s model=%s",
            role.value,
            route.provider.value,
            route.model,
        )
    if last_error is not None:
        raise LLMProviderUnavailable(role.value) from last_error
    raise RuntimeError(f"All providers exhausted for role={role.value}")


async def generate_draft(prompt: str, response_schema: dict) -> str:
    return await _structured_call_with_fallback(Role.GENERATOR, prompt, response_schema)


async def route_call(prompt: str, response_schema: dict) -> str:
    return await _structured_call_with_fallback(Role.ROUTER, prompt, response_schema)


async def judge_call(prompt: str, response_schema: dict) -> str:
    return await _structured_call_with_fallback(Role.JUDGE, prompt, response_schema)


async def verify_claim(claim: str, source_text: str) -> str:
    prompt = f"{VERIFY_SYSTEM_PROMPT}\n\nCLAIM: {claim}\nNGUỒN: {source_text}"
    return await _structured_call_with_fallback(Role.VERIFIER, prompt, VERIFY_RESPONSE_SCHEMA)


async def embed_text(text: str, task_type: EmbeddingTaskType) -> list[float]:
    route = EMBEDDING_PROFILE.route
    adapter_for(route, Capability.EMBEDDING)
    embedder = _EMBEDDERS[route.provider]
    started_at = perf_counter()
    vector = await embedder(route, text, task_type)
    if len(vector) != EMBEDDING_PROFILE.dimension:
        raise ValueError(
            f"Embedding dimension mismatch for profile={EMBEDDING_PROFILE.profile_id}: "
            f"expected={EMBEDDING_PROFILE.dimension}, actual={len(vector)}"
        )
    logger.info(
        "embedding call succeeded provider=%s model=%s profile=%s latency_ms=%s",
        route.provider.value,
        route.model,
        EMBEDDING_PROFILE.profile_id,
        round((perf_counter() - started_at) * 1000),
    )
    return vector


async def score_pairs(query: str, documents: list[str]) -> list[float]:
    if not documents:
        return []
    route = ROLE_ROUTES[Role.RERANKER][0]
    adapter_for(route, Capability.RERANK)
    reranker = _RERANKERS[route.provider]
    last_error: Exception | None = None
    for attempt in range(1, _MAX_RETRIES_PER_PROVIDER + 1):
        started_at = perf_counter()
        try:
            scores = await reranker(route, query, documents)
            logger.info(
                "rerank call succeeded provider=%s model=%s documents=%s attempt=%s latency_ms=%s",
                route.provider.value, route.model, len(documents), attempt,
                round((perf_counter() - started_at) * 1000),
            )
            return scores
        except httpx.HTTPStatusError as exc:
            if exc.response.status_code not in _RETRIABLE_STATUS:
                raise
            last_error = exc
        except httpx.TimeoutException as exc:
            last_error = exc
        logger.warning(
            "rerank call failed provider=%s model=%s attempt=%s latency_ms=%s",
            route.provider.value, route.model, attempt, round((perf_counter() - started_at) * 1000),
            exc_info=True,
        )
        if attempt < _MAX_RETRIES_PER_PROVIDER:
            await asyncio.sleep(_retry_delay(attempt))
    raise last_error or RuntimeError("Reranker failed without an exception")
