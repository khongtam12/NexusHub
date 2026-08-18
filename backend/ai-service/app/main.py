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
"""

import asyncio
import logging
from contextlib import asynccontextmanager

from fastapi import FastAPI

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
async def health() -> dict:
    return {"status": "ok"}
