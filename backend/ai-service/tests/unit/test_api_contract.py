from app.main import app


def test_existing_http_contracts_are_preserved():
    routes = {
        (path, method.upper())
        for path, definition in app.openapi()["paths"].items()
        for method in definition
    }
    assert {
        ("/health", "GET"),
        ("/internal/jobs/gap-detection", "POST"),
        ("/internal/jobs/knowledge-resync", "POST"),
        ("/api/v1/knowledge/ai/analytics/content-citations", "GET"),
        ("/api/v1/knowledge/ai/copilot/suggest", "POST"),
        ("/api/v1/knowledge/ai/debug/retrieval", "POST"),
    }.issubset(routes)
