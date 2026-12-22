from __future__ import annotations

import asyncio
import json
import logging
import random
from contextvars import ContextVar
from collections.abc import Callable
from dataclasses import dataclass
from time import perf_counter
from uuid import uuid4

import httpx

from app.config.settings import settings
from app.application.ports.pipeline import LlmOutputRejected
from app.domain.observability.rate_card import compute_micro_credits
from app.domain.observability.usage_models import (
    MeasurementType,
    UsageEvent,
    UsageEventPhase,
    UsageOperation,
)
from app.infrastructure.llm.prompts import VERIFY_RESPONSE_SCHEMA, VERIFY_SYSTEM_PROMPT
from app.infrastructure.llm.errors import LLMProviderUnavailable
from app.infrastructure.llm.fingerprints import base_url_fingerprint
from app.infrastructure.llm.providers import gemini, gemini_decisions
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
from app.infrastructure.llm.types import (
    EmbeddingCallResult,
    EmbeddingTaskType,
    Provider,
    RerankCallResult,
    Role,
    StructuredCallResult,
)
from app.infrastructure.observability import usage_store
from app.infrastructure.observability.usage_context import (
    current_usage_context,
    default_billing_period_id,
)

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
_DECISIONS_ROUTE = ModelRoute(Provider.GEMINI, gemini_decisions.MODEL, gemini_decisions.ENDPOINT)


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
    if settings.verify_b_gemini_decisions_enabled:
        if settings.gemini_api_key.strip():
            logger.info(
                "verify_b decisions configured model=%s min_confidence=%s",
                gemini_decisions.MODEL, settings.verify_b_gemini_decisions_min_confidence,
            )
        else:
            logger.warning("verify_b decisions enabled but GEMINI_API_KEY is missing; using verifier route")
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


_ROLE_DEFAULT_OPERATION: dict[Role, UsageOperation] = {
    Role.GENERATOR: UsageOperation.GENERATE,
    Role.ROUTER: UsageOperation.ROUTER,
    Role.VERIFIER: UsageOperation.VERIFY_B,
    Role.JUDGE: UsageOperation.JUDGE,
    Role.EMBEDDING: UsageOperation.QUERY_EMBEDDING,
    Role.RERANKER: UsageOperation.RERANK,
}


def _estimate_tokens(text: str) -> int:
    stripped = (text or "").strip()
    if not stripped:
        return 0
    return max(1, len(stripped) // 4)


def _resolve_operation(role: Role, task_type: EmbeddingTaskType | None = None) -> UsageOperation:
    ctx = current_usage_context()
    if ctx.operation is not None:
        return ctx.operation
    if role is Role.EMBEDDING and task_type is EmbeddingTaskType.DOCUMENT:
        return UsageOperation.INDEX_EMBEDDING
    return _ROLE_DEFAULT_OPERATION[role]


def _build_usage_event(
    *,
    provider_attempt_id: str,
    logical_request_id: str,
    event_phase: UsageEventPhase,
    billing_period_id: str,
    operation: UsageOperation,
    provider: Provider,
    model: str,
    attempt_number: int,
    measurement_type: MeasurementType = MeasurementType.UNKNOWN,
    input_units: int | None = None,
    output_units: int | None = None,
    documents_sent: int | None = None,
    billed_units: int | None = None,
    http_status: int | None = None,
    error_code: str | None = None,
    latency_ms: int | None = None,
) -> UsageEvent:
    ctx = current_usage_context()
    event = UsageEvent(
        provider_attempt_id=provider_attempt_id,
        logical_request_id=logical_request_id,
        event_phase=event_phase,
        tenant_id=ctx.tenant_id,
        billing_period_id=billing_period_id,
        surface=ctx.surface,
        operation=operation,
        provider=provider.value,
        model=model,
        attempt_number=attempt_number,
        measurement_type=measurement_type,
        input_units=input_units,
        output_units=output_units,
        documents_sent=documents_sent,
        billed_units=billed_units,
        http_status=http_status,
        error_code=error_code,
        latency_ms=latency_ms,
        trace_id=ctx.trace_id,
        turn_id=ctx.turn_id,
    )
    if event_phase is UsageEventPhase.COMPLETED:
        version, micro = compute_micro_credits(event)
        event = event.model_copy(update={"rate_card_version": version, "micro_credits": micro})
    return event


def _enforce_turn_call_budget() -> None:
    ctx = current_usage_context()
    if ctx.turn_budget is None:
        return
    from app.application import quota_guard

    if not quota_guard.is_enforcement_enabled():
        return
    ctx.turn_budget.record_call(quota_guard.MAX_PROVIDER_CALLS_PER_TURN)


async def _structured_call_with_fallback(
    role: Role, prompt: str, schema: dict, *,
    output_check: Callable[[str], str | None] | None = None,
    output_stage: str = "router",
) -> str:
    last_error: Exception | None = None
    routes = ROLE_ROUTES[role]
    ctx = current_usage_context()
    logical_request_id = ctx.logical_request_id or str(uuid4())
    billing_period_id = ctx.billing_period_id or default_billing_period_id()
    operation = _resolve_operation(role)
    global_attempt = 0
    repair_prompt = prompt

    for route in routes:
        adapter_for(route, ROLE_CAPABILITY[role])
        caller = _CALLERS[route.provider]
        for attempt in range(1, _MAX_RETRIES_PER_PROVIDER + 1):
            _enforce_turn_call_budget()
            global_attempt += 1
            provider_attempt_id = str(uuid4())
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
            await usage_store.record_event(
                _build_usage_event(
                    provider_attempt_id=provider_attempt_id,
                    logical_request_id=logical_request_id,
                    event_phase=UsageEventPhase.STARTED,
                    billing_period_id=billing_period_id,
                    operation=operation,
                    provider=route.provider,
                    model=route.model,
                    attempt_number=global_attempt,
                )
            )
            try:
                raw_result = await caller(route, repair_prompt, schema)
                result = (
                    raw_result
                    if isinstance(raw_result, StructuredCallResult)
                    else StructuredCallResult(text=raw_result)
                )
                latency_ms = round((perf_counter() - started_at) * 1000)
                has_actual_tokens = (
                    result.input_tokens is not None and result.output_tokens is not None
                )
                input_units = (
                    result.input_tokens
                    if result.input_tokens is not None
                    else _estimate_tokens(repair_prompt)
                )
                output_units = (
                    result.output_tokens
                    if result.output_tokens is not None
                    else _estimate_tokens(result.text)
                )
                await usage_store.record_event(
                    _build_usage_event(
                        provider_attempt_id=provider_attempt_id,
                        logical_request_id=logical_request_id,
                        event_phase=UsageEventPhase.COMPLETED,
                        billing_period_id=billing_period_id,
                        operation=operation,
                        provider=route.provider,
                        model=route.model,
                        attempt_number=global_attempt,
                        measurement_type=(
                            MeasurementType.ACTUAL
                            if has_actual_tokens
                            else MeasurementType.ESTIMATED
                        ),
                        input_units=input_units,
                        output_units=output_units,
                        http_status=200,
                        latency_ms=latency_ms,
                    )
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
                # A successful HTTP response is billable but may still violate the
                # application contract. Use the same bounded attempt/route budget
                # for repair and fallback; never accept an unchecked plan.
                if output_check is not None:
                    rejection = output_check(result.text)
                    if rejection is not None:
                        last_error = LlmOutputRejected(output_stage)
                        logger.warning(
                            "llm output rejected stage=%s provider=%s model=%s attempt=%s latency_ms=%s reason=%s",
                            output_stage, route.provider.value, route.model, attempt, latency_ms, rejection,
                        )
                        repair_prompt = (
                            prompt + "\nKết quả trước không hợp lệ: " + rejection
                            + ". Hãy tạo lại từ dữ liệu gốc theo đúng hợp đồng JSON; "
                            "không thêm trường hoặc tham số ngoài schema."
                        )
                        continue
                logger.info(
                    "llm call succeeded role=%s provider=%s model=%s attempt=%s latency_ms=%s",
                    role.value,
                    route.provider.value,
                    route.model,
                    attempt,
                    latency_ms,
                )
                return result.text
            except httpx.HTTPStatusError as exc:
                status = exc.response.status_code
                latency_ms = round((perf_counter() - started_at) * 1000)
                is_retriable = status in _RETRIABLE_STATUS
                await usage_store.record_event(
                    _build_usage_event(
                        provider_attempt_id=provider_attempt_id,
                        logical_request_id=logical_request_id,
                        event_phase=(
                            UsageEventPhase.UNKNOWN if is_retriable else UsageEventPhase.COMPLETED
                        ),
                        billing_period_id=billing_period_id,
                        operation=operation,
                        provider=route.provider,
                        model=route.model,
                        attempt_number=global_attempt,
                        measurement_type=(
                            MeasurementType.UNKNOWN if is_retriable else MeasurementType.ACTUAL
                        ),
                        input_units=None if is_retriable else 0,
                        output_units=None if is_retriable else 0,
                        http_status=status,
                        error_code=f"HTTP_{status}",
                        latency_ms=latency_ms,
                    )
                )
                logger.warning(
                    "llm call failed role=%s provider=%s model=%s attempt=%s status=%s latency_ms=%s",
                    role.value,
                    route.provider.value,
                    route.model,
                    attempt,
                    status,
                    latency_ms,
                )
                if not is_retriable:
                    raise
                last_error = exc
            except httpx.TimeoutException as exc:
                last_error = exc
                latency_ms = round((perf_counter() - started_at) * 1000)
                await usage_store.record_event(
                    _build_usage_event(
                        provider_attempt_id=provider_attempt_id,
                        logical_request_id=logical_request_id,
                        event_phase=UsageEventPhase.UNKNOWN,
                        billing_period_id=billing_period_id,
                        operation=operation,
                        provider=route.provider,
                        model=route.model,
                        attempt_number=global_attempt,
                        measurement_type=MeasurementType.UNKNOWN,
                        error_code="PROVIDER_TIMEOUT",
                        latency_ms=latency_ms,
                    )
                )
                logger.warning(
                    "llm call timed out role=%s provider=%s model=%s attempt=%s latency_ms=%s",
                    role.value,
                    route.provider.value,
                    route.model,
                    attempt,
                    latency_ms,
                )
            if attempt < _MAX_RETRIES_PER_PROVIDER:
                await asyncio.sleep(_retry_delay(attempt))
        logger.warning(
            "llm route exhausted role=%s provider=%s model=%s",
            role.value,
            route.provider.value,
            route.model,
        )
    if isinstance(last_error, LlmOutputRejected):
        raise last_error
    if last_error is not None:
        raise LLMProviderUnavailable(role.value) from last_error
    raise RuntimeError(f"All providers exhausted for role={role.value}")


async def generate_draft(prompt: str, response_schema: dict) -> str:
    return await _structured_call_with_fallback(Role.GENERATOR, prompt, response_schema)


async def route_call(
    prompt: str, response_schema: dict, *,
    output_check: Callable[[str], str | None] | None = None,
    output_stage: str = "router",
) -> str:
    return await _structured_call_with_fallback(
        Role.ROUTER, prompt, response_schema,
        output_check=output_check, output_stage=output_stage,
    )


async def judge_call(prompt: str, response_schema: dict) -> str:
    return await _structured_call_with_fallback(Role.JUDGE, prompt, response_schema)


async def _try_verify_b_decision(claim: str, source_text: str) -> str | None:
    key = settings.gemini_api_key.strip()
    if not key:
        return None
    _enforce_turn_call_budget()
    ctx = current_usage_context()
    logical_request_id = ctx.logical_request_id or str(uuid4())
    billing_period_id = ctx.billing_period_id or default_billing_period_id()
    operation = _resolve_operation(Role.VERIFIER)
    provider_attempt_id = str(uuid4())
    started_at = perf_counter()
    await usage_store.record_event(
        _build_usage_event(
            provider_attempt_id=provider_attempt_id,
            logical_request_id=logical_request_id,
            event_phase=UsageEventPhase.STARTED,
            billing_period_id=billing_period_id,
            operation=operation,
            provider=_DECISIONS_ROUTE.provider,
            model=_DECISIONS_ROUTE.model,
            attempt_number=1,
        )
    )
    try:
        result = await gemini_decisions.classify_claim(key, claim, source_text)
    except (httpx.HTTPError, TimeoutError, ValueError) as exc:
        latency_ms = round((perf_counter() - started_at) * 1000)
        status = exc.response.status_code if isinstance(exc, httpx.HTTPStatusError) else None
        await usage_store.record_event(
            _build_usage_event(
                provider_attempt_id=provider_attempt_id,
                logical_request_id=logical_request_id,
                event_phase=UsageEventPhase.UNKNOWN,
                billing_period_id=billing_period_id,
                operation=operation,
                provider=_DECISIONS_ROUTE.provider,
                model=_DECISIONS_ROUTE.model,
                attempt_number=1,
                measurement_type=MeasurementType.UNKNOWN,
                http_status=status,
                error_code=f"HTTP_{status}" if status else "PROVIDER_ERROR",
                latency_ms=latency_ms,
            )
        )
        logger.warning(
            "verify_b decisions fallback model=%s error=%s status=%s latency_ms=%s",
            gemini_decisions.MODEL, type(exc).__name__,
            status,
            latency_ms,
        )
        return None
    latency_ms = round((perf_counter() - started_at) * 1000)
    has_actual = result.input_tokens is not None and result.output_tokens is not None
    await usage_store.record_event(
        _build_usage_event(
            provider_attempt_id=provider_attempt_id,
            logical_request_id=logical_request_id,
            event_phase=UsageEventPhase.COMPLETED,
            billing_period_id=billing_period_id,
            operation=operation,
            provider=_DECISIONS_ROUTE.provider,
            model=_DECISIONS_ROUTE.model,
            attempt_number=1,
            measurement_type=MeasurementType.ACTUAL if has_actual else MeasurementType.ESTIMATED,
            input_units=(
                result.input_tokens
                if result.input_tokens is not None
                else _estimate_tokens(f"{claim}\n{source_text}")
            ),
            output_units=result.output_tokens if result.output_tokens is not None else 1,
            http_status=200,
            latency_ms=latency_ms,
        )
    )
    if result.confidence < settings.verify_b_gemini_decisions_min_confidence:
        logger.info("verify_b decisions fallback reason=low_confidence confidence=%.3f latency_ms=%s",
                    result.confidence, latency_ms)
        return None
    _LAST_CALL.set(LLMCallMetadata(
        role=Role.VERIFIER, provider=_DECISIONS_ROUTE.provider, model=_DECISIONS_ROUTE.model,
        base_url_fingerprint=base_url_fingerprint(_DECISIONS_ROUTE),
        input_tokens=result.input_tokens, output_tokens=result.output_tokens,
    ))
    logger.info("verify_b decisions succeeded model=%s verdict=%s confidence=%.3f latency_ms=%s",
                gemini_decisions.MODEL, result.verdict, result.confidence, latency_ms)
    return json.dumps({
        "verdict": result.verdict,
        "reason": f"Gemini Decisions classification (confidence: {result.confidence:.3f}).",
    })


async def verify_claim(claim: str, source_text: str) -> str:
    if settings.verify_b_gemini_decisions_enabled:
        decision = await _try_verify_b_decision(claim, source_text)
        if decision is not None:
            return decision
    prompt = f"{VERIFY_SYSTEM_PROMPT}\n\nCLAIM: {claim}\nNGUỒN: {source_text}"
    return await _structured_call_with_fallback(Role.VERIFIER, prompt, VERIFY_RESPONSE_SCHEMA)


async def embed_text(text: str, task_type: EmbeddingTaskType) -> list[float]:
    _enforce_turn_call_budget()
    route = EMBEDDING_PROFILE.route
    adapter_for(route, Capability.EMBEDDING)
    embedder = _EMBEDDERS[route.provider]
    ctx = current_usage_context()
    logical_request_id = ctx.logical_request_id or str(uuid4())
    billing_period_id = ctx.billing_period_id or default_billing_period_id()
    operation = _resolve_operation(Role.EMBEDDING, task_type=task_type)
    provider_attempt_id = str(uuid4())
    started_at = perf_counter()
    await usage_store.record_event(
        _build_usage_event(
            provider_attempt_id=provider_attempt_id,
            logical_request_id=logical_request_id,
            event_phase=UsageEventPhase.STARTED,
            billing_period_id=billing_period_id,
            operation=operation,
            provider=route.provider,
            model=route.model,
            attempt_number=1,
        )
    )
    try:
        raw_result = await embedder(route, text, task_type)
    except httpx.HTTPStatusError as exc:
        status = exc.response.status_code
        is_retriable = status in _RETRIABLE_STATUS
        await usage_store.record_event(
            _build_usage_event(
                provider_attempt_id=provider_attempt_id,
                logical_request_id=logical_request_id,
                event_phase=UsageEventPhase.UNKNOWN if is_retriable else UsageEventPhase.COMPLETED,
                billing_period_id=billing_period_id,
                operation=operation,
                provider=route.provider,
                model=route.model,
                attempt_number=1,
                measurement_type=MeasurementType.UNKNOWN if is_retriable else MeasurementType.ACTUAL,
                input_units=None if is_retriable else 0,
                http_status=status,
                error_code=f"HTTP_{status}",
                latency_ms=round((perf_counter() - started_at) * 1000),
            )
        )
        raise
    except httpx.TimeoutException:
        await usage_store.record_event(
            _build_usage_event(
                provider_attempt_id=provider_attempt_id,
                logical_request_id=logical_request_id,
                event_phase=UsageEventPhase.UNKNOWN,
                billing_period_id=billing_period_id,
                operation=operation,
                provider=route.provider,
                model=route.model,
                attempt_number=1,
                measurement_type=MeasurementType.UNKNOWN,
                error_code="PROVIDER_TIMEOUT",
                latency_ms=round((perf_counter() - started_at) * 1000),
            )
        )
        raise

    if isinstance(raw_result, EmbeddingCallResult):
        vector = raw_result.vector
        actual_tokens = raw_result.input_tokens
    else:
        vector = raw_result
        actual_tokens = None

    latency_ms = round((perf_counter() - started_at) * 1000)
    await usage_store.record_event(
        _build_usage_event(
            provider_attempt_id=provider_attempt_id,
            logical_request_id=logical_request_id,
            event_phase=UsageEventPhase.COMPLETED,
            billing_period_id=billing_period_id,
            operation=operation,
            provider=route.provider,
            model=route.model,
            attempt_number=1,
            measurement_type=(
                MeasurementType.ACTUAL if actual_tokens is not None else MeasurementType.ESTIMATED
            ),
            input_units=actual_tokens if actual_tokens is not None else _estimate_tokens(text),
            http_status=200,
            latency_ms=latency_ms,
        )
    )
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
        latency_ms,
    )
    return vector


async def score_pairs(query: str, documents: list[str]) -> list[float]:
    if not documents:
        return []
    route = ROLE_ROUTES[Role.RERANKER][0]
    adapter_for(route, Capability.RERANK)
    reranker = _RERANKERS[route.provider]
    ctx = current_usage_context()
    logical_request_id = ctx.logical_request_id or str(uuid4())
    billing_period_id = ctx.billing_period_id or default_billing_period_id()
    operation = _resolve_operation(Role.RERANKER)
    last_error: Exception | None = None
    for attempt in range(1, _MAX_RETRIES_PER_PROVIDER + 1):
        _enforce_turn_call_budget()
        provider_attempt_id = str(uuid4())
        started_at = perf_counter()
        await usage_store.record_event(
            _build_usage_event(
                provider_attempt_id=provider_attempt_id,
                logical_request_id=logical_request_id,
                event_phase=UsageEventPhase.STARTED,
                billing_period_id=billing_period_id,
                operation=operation,
                provider=route.provider,
                model=route.model,
                attempt_number=attempt,
                documents_sent=len(documents),
            )
        )
        try:
            raw_result = await reranker(route, query, documents)
            if isinstance(raw_result, RerankCallResult):
                scores = raw_result.scores
                billed_units = raw_result.billed_units
            else:
                scores = raw_result
                billed_units = None
            latency_ms = round((perf_counter() - started_at) * 1000)
            await usage_store.record_event(
                _build_usage_event(
                    provider_attempt_id=provider_attempt_id,
                    logical_request_id=logical_request_id,
                    event_phase=UsageEventPhase.COMPLETED,
                    billing_period_id=billing_period_id,
                    operation=operation,
                    provider=route.provider,
                    model=route.model,
                    attempt_number=attempt,
                    measurement_type=(
                        MeasurementType.ACTUAL
                        if billed_units is not None
                        else MeasurementType.ESTIMATED
                    ),
                    documents_sent=len(documents),
                    billed_units=billed_units,
                    http_status=200,
                    latency_ms=latency_ms,
                )
            )
            logger.info(
                "rerank call succeeded provider=%s model=%s documents=%s attempt=%s latency_ms=%s",
                route.provider.value, route.model, len(documents), attempt,
                latency_ms,
            )
            return scores
        except httpx.HTTPStatusError as exc:
            status = exc.response.status_code
            is_retriable = status in _RETRIABLE_STATUS
            await usage_store.record_event(
                _build_usage_event(
                    provider_attempt_id=provider_attempt_id,
                    logical_request_id=logical_request_id,
                    event_phase=(
                        UsageEventPhase.UNKNOWN if is_retriable else UsageEventPhase.COMPLETED
                    ),
                    billing_period_id=billing_period_id,
                    operation=operation,
                    provider=route.provider,
                    model=route.model,
                    attempt_number=attempt,
                    measurement_type=(
                        MeasurementType.UNKNOWN if is_retriable else MeasurementType.ACTUAL
                    ),
                    documents_sent=len(documents),
                    billed_units=None if is_retriable else 0,
                    http_status=status,
                    error_code=f"HTTP_{status}",
                    latency_ms=round((perf_counter() - started_at) * 1000),
                )
            )
            if not is_retriable:
                raise
            last_error = exc
        except httpx.TimeoutException as exc:
            last_error = exc
            await usage_store.record_event(
                _build_usage_event(
                    provider_attempt_id=provider_attempt_id,
                    logical_request_id=logical_request_id,
                    event_phase=UsageEventPhase.UNKNOWN,
                    billing_period_id=billing_period_id,
                    operation=operation,
                    provider=route.provider,
                    model=route.model,
                    attempt_number=attempt,
                    measurement_type=MeasurementType.UNKNOWN,
                    documents_sent=len(documents),
                    error_code="PROVIDER_TIMEOUT",
                    latency_ms=round((perf_counter() - started_at) * 1000),
                )
            )
        logger.warning(
            "rerank call failed provider=%s model=%s attempt=%s latency_ms=%s",
            route.provider.value, route.model, attempt, round((perf_counter() - started_at) * 1000),
            exc_info=True,
        )
        if attempt < _MAX_RETRIES_PER_PROVIDER:
            await asyncio.sleep(_retry_delay(attempt))
    raise last_error or RuntimeError("Reranker failed without an exception")
