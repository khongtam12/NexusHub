from pymongo.errors import ServerSelectionTimeoutError

from app.infrastructure.llm.errors import LLMProviderUnavailable
from app.main import handle_llm_provider_unavailable, handle_mongo_unavailable


async def test_mongo_failures_are_reported_as_service_unavailable():
    response = await handle_mongo_unavailable(
        None, ServerSelectionTimeoutError("database unavailable")  # type: ignore[arg-type]
    )

    assert response.status_code == 503
    assert b"AI_PERSISTENCE_UNAVAILABLE" in response.body


async def test_llm_provider_failures_are_reported_as_retryable_service_unavailable():
    response = await handle_llm_provider_unavailable(
        None, LLMProviderUnavailable("GENERATOR")  # type: ignore[arg-type]
    )

    assert response.status_code == 503
    assert response.headers["retry-after"] == "5"
    assert b"AI_PROVIDER_UNAVAILABLE" in response.body
