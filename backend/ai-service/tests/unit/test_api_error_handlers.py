from pymongo.errors import ServerSelectionTimeoutError

from app.infrastructure.llm.errors import LLMProviderUnavailable
from app.main import handle_llm_provider_unavailable, handle_mongo_unavailable
from starlette.requests import Request
from uuid import uuid4

from app.api.contracts.test_lab import GoldenCaseEvaluationResponse
from app.domain.evaluation.test_lab import GoldenCaseEvaluation, GoldenJudgeEvaluation


def request():
    return Request({"type": "http", "method": "GET", "path": "/", "headers": []})


def test_legacy_case_and_judge_diagnostics_are_not_returned():
    case = GoldenCaseEvaluation(
        golden_case_id=uuid4(), status="ERROR", expected_behavior="ANSWER",
        reason="SQLSTATE: secret table", judge=GoldenJudgeEvaluation(error="provider secret"),
    )
    response = GoldenCaseEvaluationResponse.model_validate(case.model_dump())
    assert "SQLSTATE" not in response.model_dump_json()
    assert "provider secret" not in response.model_dump_json()
    assert response.judge is not None and response.judge.error is None


async def test_mongo_failures_are_reported_as_service_unavailable():
    response = await handle_mongo_unavailable(
        request(), ServerSelectionTimeoutError("database unavailable")
    )

    assert response.status_code == 503
    assert b"AI_PERSISTENCE_UNAVAILABLE" in response.body


async def test_llm_provider_failures_are_reported_as_retryable_service_unavailable():
    response = await handle_llm_provider_unavailable(
        request(), LLMProviderUnavailable("GENERATOR")
    )

    assert response.status_code == 503
    assert response.headers["retry-after"] == "5"
    assert b"AI_PROVIDER_UNAVAILABLE" in response.body
