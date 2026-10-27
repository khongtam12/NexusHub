from pymongo.errors import ServerSelectionTimeoutError

from app.main import handle_mongo_unavailable


async def test_mongo_failures_are_reported_as_service_unavailable():
    response = await handle_mongo_unavailable(
        None, ServerSelectionTimeoutError("database unavailable")  # type: ignore[arg-type]
    )

    assert response.status_code == 503
    assert b"AI_PERSISTENCE_UNAVAILABLE" in response.body
