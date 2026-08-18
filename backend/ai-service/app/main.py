"""FastAPI app entrypoint. `lifespan` added in build-plan-v0.1.md task 4.1
(Giai đoạn B.1, phase4-orchestrator-plan-v0.1.md) — first real reason this
app needs a startup/shutdown hook: the Redis subscriber (task 4.1) must
start when the app starts and stop cleanly when it stops, and every client
that opens a real connection (Qdrant, OpenSearch, Mongo, the shared httpx
client) needs to close on shutdown instead of leaking.

Client *construction* stays where it already was (module level in each
app/clients/*.py — see qdrant.py/opensearch.py/trace.py's `close()`
docstrings) rather than moving into this function: those clients don't open
a connection until first use, so eager construction was never the actual
problem — only closing was missing.

Logging config (added 2026-08-18, found reviewing the Phase 4 E2E run):
without `basicConfig`, `logging.getLogger(__name__)` loggers across
`app/orchestrator.py`/`redis_subscriber.py` have no handler — every
`logger.info(...)` (escalation reasons, a real business signal) is silently
dropped, and even `logger.error`/`.exception` only surface by accident via
Python's handler-of-last-resort. Configured once here, at the actual process
entrypoint — not in individual modules.
"""

import logging

# Must run before any other import in this file. `basicConfig()` is a no-op
# once `logging.root.handlers` is non-empty — found 2026-08-18: one of
# qdrant-client/opensearch-py/pymongo (imported transitively below) adds its
# own root handler as an import-time side effect, at the default WARNING
# level, before this module's own basicConfig() call used to run (it was
# below the `app.clients` imports) — every `logger.info(...)` across the
# codebase was silently dropped as a result, not because logging was never
# configured, but because it was configured *second*, which is a no-op.
logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s %(levelname)s %(name)s: %(message)s",
)

# httpx logs the full request URL at INFO — including query-string params.
# Gemini's API takes its key as `?key=...` (not a header), so turning on
# INFO globally leaked the key in plaintext into every log line until this
# was added (found immediately after enabling the basicConfig above,
# 2026-08-18 — verified live: raw key visible in `docker logs`). Only
# httpx's own request-log line needs silencing; every `app.*` logger stays
# at INFO from the root config above.
logging.getLogger("httpx").setLevel(logging.WARNING)

import asyncio
from contextlib import asynccontextmanager

from fastapi import FastAPI
from fastapi.responses import JSONResponse

from app.clients import http as http_client
from app.clients import opensearch as osc
from app.clients import qdrant as qc
from app.clients import redis_subscriber
from app.clients import trace
from app.orchestrator import handle_turn

logger = logging.getLogger(__name__)


async def _on_flush(turn: redis_subscriber.CoalescedTurn) -> None:
    await handle_turn(turn.conversation_id, turn.inbound_message_id, turn.turn_raw_text)


@asynccontextmanager
async def lifespan(app: FastAPI):
    subscriber_task = asyncio.create_task(redis_subscriber.run(_on_flush))
    app.state.subscriber_task = subscriber_task
    try:
        yield
    finally:
        subscriber_task.cancel()
        try:
            await subscriber_task
        except asyncio.CancelledError:
            pass
        except Exception:
            # The task may already have failed on its own before shutdown
            # (e.g. Redis unreachable) rather than because of the cancel()
            # above — either way shutdown must still close the other
            # clients, not crash on the subscriber's original error.
            logger.exception("redis subscriber task ended with an error")
        await http_client.close()
        await qc.close()
        await osc.close()
        await trace.close()


app = FastAPI(title="ai-service", version="0.1.0", lifespan=lifespan)


@app.get("/health")
async def health() -> JSONResponse:
    """Reports `degraded` (HTTP 503) if the Redis subscriber task has died —
    added 2026-08-18: before this, `/health` always said `ok` even when the
    subscriber had crashed and the service was silently not processing any
    customer message at all. No auto-restart of the subscriber yet (that's
    Giai đoạn C, resilience — not done) — this only makes the failure
    visible instead of hidden."""
    subscriber_task: asyncio.Task | None = getattr(app.state, "subscriber_task", None)
    subscriber_alive = subscriber_task is not None and not subscriber_task.done()
    if subscriber_alive:
        return JSONResponse({"status": "ok", "redis_subscriber_alive": True})
    return JSONResponse({"status": "degraded", "redis_subscriber_alive": False}, status_code=503)
