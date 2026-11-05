from __future__ import annotations

import json
from time import perf_counter

import httpx
from pydantic import BaseModel, Field, ValidationError

from app.config.settings import settings
from app.domain.evaluation.test_lab import (
    GoldenCase,
    GoldenJudgeEvaluation,
    JudgeEvaluationErrorCode,
    JudgeEvaluationStatus,
    JudgeGateMode,
    JudgeProfileSnapshot,
    TestLabResult,
)
from app.domain.evaluation.prompts.independent_judge_v1 import (
    PROMPT_HASH,
    PROMPT_VERSION,
    build_prompt,
)
from app.infrastructure.llm import gateway as llm_gateway
from app.infrastructure.llm.errors import LLMProviderUnavailable
from app.infrastructure.llm.fingerprints import base_url_fingerprint, stable_fingerprint
from app.infrastructure.llm.gateway import LLMCallMetadata
from app.infrastructure.llm.routing import ROLE_ROUTES
from app.infrastructure.llm.types import Role


_JUDGE_SCHEMA = {
    "type": "object",
    "properties": {
        "correctness": {"type": "number", "minimum": 0, "maximum": 1},
        "groundedness": {"type": "number", "minimum": 0, "maximum": 1},
        "relevance": {"type": "number", "minimum": 0, "maximum": 1},
        "policyCompliance": {"type": "number", "minimum": 0, "maximum": 1},
        "reason": {"type": "string"},
    },
    "required": [
        "correctness", "groundedness", "relevance", "policyCompliance", "reason",
    ],
    "additionalProperties": False,
}


class _JudgePayload(BaseModel):
    correctness: float = Field(ge=0.0, le=1.0)
    groundedness: float = Field(ge=0.0, le=1.0)
    relevance: float = Field(ge=0.0, le=1.0)
    policyCompliance: float = Field(ge=0.0, le=1.0)
    reason: str = Field(max_length=2000)


def _metadata_or_configured_route() -> LLMCallMetadata:
    metadata = llm_gateway.get_last_call_metadata()
    if metadata is not None:
        return metadata
    route = ROLE_ROUTES[Role.JUDGE][0]
    return LLMCallMetadata(
        role=Role.JUDGE,
        provider=route.provider,
        model=route.model,
        base_url_fingerprint=base_url_fingerprint(route),
    )


def _profile(metadata: LLMCallMetadata) -> JudgeProfileSnapshot:
    url_fingerprint = metadata.base_url_fingerprint or stable_fingerprint("unknown")
    threshold = settings.judge_pass_threshold
    return JudgeProfileSnapshot(
        provider=metadata.provider.value,
        model=metadata.model,
        base_url_fingerprint=url_fingerprint,
        prompt_version=PROMPT_VERSION,
        prompt_hash=PROMPT_HASH,
        pass_threshold=threshold,
        route_fingerprint=stable_fingerprint(
            metadata.provider.value,
            metadata.model,
            url_fingerprint,
            PROMPT_VERSION,
            PROMPT_HASH,
            f"{threshold:.6f}",
        ),
    )


def configured_profile() -> JudgeProfileSnapshot:
    """Return the current primary Judge profile without making an LLM request."""
    route = ROLE_ROUTES[Role.JUDGE][0]
    return _profile(LLMCallMetadata(
        role=Role.JUDGE,
        provider=route.provider,
        model=route.model,
        base_url_fingerprint=base_url_fingerprint(route),
    ))


def _is_independent_from_generator(metadata: LLMCallMetadata) -> bool:
    generator = ROLE_ROUTES[Role.GENERATOR][0]
    return not (
        metadata.provider == generator.provider
        and metadata.model == generator.model
        and metadata.base_url_fingerprint == base_url_fingerprint(generator)
    )


def _contains_exception(exc: BaseException, expected: type[BaseException]) -> bool:
    current: BaseException | None = exc
    seen: set[int] = set()
    while current is not None and id(current) not in seen:
        if isinstance(current, expected):
            return True
        seen.add(id(current))
        current = current.__cause__ or current.__context__
    return False


def _error_code(exc: Exception) -> JudgeEvaluationErrorCode:
    if _contains_exception(exc, httpx.TimeoutException):
        return JudgeEvaluationErrorCode.TIMEOUT
    if isinstance(exc, LLMProviderUnavailable):
        return JudgeEvaluationErrorCode.PROVIDER_UNAVAILABLE
    if isinstance(exc, (ValidationError, json.JSONDecodeError)):
        return JudgeEvaluationErrorCode.INVALID_RESPONSE
    if isinstance(exc, (ValueError, KeyError)) or (
        isinstance(exc, RuntimeError) and "Missing " in str(exc)
    ):
        return JudgeEvaluationErrorCode.CONFIGURATION_ERROR
    return JudgeEvaluationErrorCode.UNKNOWN


async def evaluate(case: GoldenCase, result: TestLabResult) -> GoldenJudgeEvaluation:
    """Run advisory LLM-as-judge without changing deterministic release evidence."""
    if not settings.judge_enabled:
        return GoldenJudgeEvaluation(
            status=JudgeEvaluationStatus.NOT_RUN,
            reason="Independent Judge is disabled",
            prompt_version=PROMPT_VERSION,
            gate_mode=JudgeGateMode.ADVISORY,
        )

    started_at = perf_counter()
    llm_gateway.clear_last_call_metadata()
    try:
        raw = await llm_gateway.judge_call(build_prompt(case, result), _JUDGE_SCHEMA)
        payload = _JudgePayload.model_validate_json(raw)
        metadata = _metadata_or_configured_route()
        profile = _profile(metadata)
        scores = (
            payload.correctness,
            payload.groundedness,
            payload.relevance,
            payload.policyCompliance,
        )
        passed = all(score >= settings.judge_pass_threshold for score in scores)
        return GoldenJudgeEvaluation(
            status=(JudgeEvaluationStatus.PASSED if passed else JudgeEvaluationStatus.FAILED),
            correctness=payload.correctness,
            groundedness=payload.groundedness,
            relevance=payload.relevance,
            policy_compliance=payload.policyCompliance,
            reason=payload.reason.strip(),
            provider=metadata.provider.value,
            model=metadata.model,
            prompt_version=PROMPT_VERSION,
            profile=profile,
            latency_ms=round((perf_counter() - started_at) * 1000),
            input_tokens=metadata.input_tokens,
            output_tokens=metadata.output_tokens,
            independent_from_generator=_is_independent_from_generator(metadata),
            gate_mode=JudgeGateMode.ADVISORY,
        )
    except Exception as exc:
        metadata = _metadata_or_configured_route()
        return GoldenJudgeEvaluation(
            status=JudgeEvaluationStatus.ERROR,
            reason="Independent Judge could not evaluate this case",
            provider=metadata.provider.value,
            model=metadata.model,
            prompt_version=PROMPT_VERSION,
            profile=_profile(metadata),
            latency_ms=round((perf_counter() - started_at) * 1000),
            independent_from_generator=_is_independent_from_generator(metadata),
            gate_mode=JudgeGateMode.ADVISORY,
            error_code=_error_code(exc),
            error=f"{type(exc).__name__}: {exc}",
        )
