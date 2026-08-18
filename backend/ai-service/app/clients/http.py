"""Shared httpx.AsyncClient — code-organization-refactor-v0.1.md Giai đoạn
B.3 (folded into phase4-orchestrator-plan-v0.1.md, 2026-08-18).

Before this, external_services.py and llm_gateway.py each opened a fresh
`async with httpx.AsyncClient(...)` per call — a new connection (and for the
HTTPS LLM calls, a new TLS handshake) every request instead of a reused
pool. One shared client for the process; app.main's lifespan closes it on
shutdown (task 4.1's lifespan work, phase4-orchestrator-plan-v0.1.md Giai
đoạn B.1).

Module-level singleton, not app.state — matches the existing pattern for
Qdrant/OpenSearch/Mongo clients in this package (qdrant.py, opensearch.py,
trace.py) and avoids threading app.state through code paths that don't run
inside a FastAPI request handler (Redis subscriber -> orchestrator ->
pipeline chain, task 4.1/4.2). No base_url here — callers hit 4 different
services (3 external + N LLM providers), so each call supplies its own full
URL and per-call timeout, same as before.
"""

from __future__ import annotations

import httpx

client = httpx.AsyncClient()


async def close() -> None:
    await client.aclose()
