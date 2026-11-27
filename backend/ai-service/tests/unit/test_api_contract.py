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
        ("/api/v1/knowledge/ai/analytics/uncited-contents", "GET"),
        ("/api/v1/knowledge/ai/analytics/overview", "GET"),
        ("/api/v1/knowledge/ai/copilot/suggest", "POST"),
        ("/api/v1/knowledge/ai/debug/retrieval", "POST"),
        ("/api/v1/knowledge/ai/gap-detection/run", "POST"),
        ("/api/v1/knowledge/ai/gap-detection/last-run", "GET"),
        ("/api/v1/fin-ai/knowledge-generations", "GET"),
        ("/api/v1/fin-ai/knowledge-generations/active", "GET"),
        ("/api/v1/fin-ai/knowledge-generations/{generation_id}/activate", "POST"),
        ("/api/v1/fin-ai/traces/{trace_id}/context", "GET"),
        ("/api/v1/fin-ai/policy-versions", "GET"),
        ("/api/v1/fin-ai/policy-versions", "POST"),
        ("/api/v1/fin-ai/prompt-versions", "GET"),
        ("/api/v1/fin-ai/prompt-versions", "POST"),
        ("/api/v1/fin-ai/test-lab/runs", "POST"),
        ("/api/v1/fin-ai/test-lab/runs", "GET"),
        ("/api/v1/fin-ai/test-lab/runs/{run_id}", "GET"),
        ("/api/v1/fin-ai/test-lab/runs/{run_id}/feedback", "POST"),
        ("/api/v1/fin-ai/test-lab/runs/{run_id}/golden-cases", "POST"),
        ("/api/v1/fin-ai/test-lab/golden-cases/{golden_id}/approve", "POST"),
        ("/api/v1/fin-ai/deployment", "GET"),
        ("/api/v1/fin-ai/deployment", "PUT"),
    }.issubset(routes)
