"""Application startup and shutdown wiring.

Workers remain started exactly once per FastAPI process.  Keeping this wiring
outside ``main`` makes the HTTP composition root small without changing Redis
topics, RabbitMQ queues, or shutdown semantics.
"""

from __future__ import annotations

import asyncio
import logging
from contextlib import asynccontextmanager
from time import perf_counter
from uuid import UUID, uuid4

from fastapi import FastAPI

from app.application.conversations.turn_handler import handle_turn
from app.application.ports.pipeline import configure_pipeline_dependencies
from app.application.ports.channel_directory import configure_channel_directory
from app.application.knowledge.knowledge_sync import handle_content_changed
from app.application.knowledge.indexer import SEARCH_INDEX_NAME, VECTOR_COLLECTION_NAME
from app.application import golden_suite
from app.application.analytics import gap_detection_jobs
from app.config.settings import settings
from app.infrastructure.http import client as http_client
from app.infrastructure.http import process_event_gateway
from app.infrastructure.observability import trace_store, usage_store
from app.infrastructure.llm import gateway as llm_gateway
from app.infrastructure.llm.routing import EMBEDDING_PROFILE
from app.infrastructure.persistence import analytics_store, conversation_state_store, deployment_store, gap_detection_store, handoff_store, integration_store, knowledge_generation_store, policy_store, prompt_store, quality_review_store, test_lab_store
from app.infrastructure.search import opensearch
from app.infrastructure.vector_store import qdrant
from app.infrastructure.adapters.pipeline import build_pipeline_dependencies
from app.infrastructure.adapters.channel_directory import HttpChannelDirectoryAdapter
from app.workers import golden_suite_worker, knowledge_sync_worker, redis_turn_worker
from app.workers import subscription_entitlement_worker

logger = logging.getLogger(__name__)
GOLDEN_SUITE_WORKER_ID = f"ai-service-{uuid4()}"


async def _on_turn_flush(turn: redis_turn_worker.CoalescedTurn) -> None:
    await handle_turn(turn.conversation_id, turn.inbound_message_id, turn.turn_raw_text, turn.tenant_id,
                      event_sender_id=turn.sender_id)


async def _on_golden_suite_run(event: golden_suite_worker.GoldenSuiteRunEvent) -> None:
    await golden_suite.handle_queued_run(
        UUID(event.run_id),
        UUID(event.tenant_id),
        UUID(event.bot_version_id) if event.bot_version_id else None,
        GOLDEN_SUITE_WORKER_ID,
        billing_period_id=event.billing_period_id,
    )


async def _publish_recovered_golden_suite(run) -> None:
    await golden_suite_worker.publish(golden_suite_worker.GoldenSuiteRunEvent(
        run_id=str(run.id),
        tenant_id=str(run.tenant_id),
    ))


async def _recover_golden_suite_runs() -> None:
    while True:
        try:
            summary = await golden_suite.recover_stale_runs_once(
                _publish_recovered_golden_suite
            )
            if any(summary[key] for key in ("recovered", "failed", "cancelled")):
                logger.info("Golden Suite recovery scan result=%s", summary)
        except asyncio.CancelledError:
            raise
        except Exception:
            logger.exception("Golden Suite recovery scan failed")
        await asyncio.sleep(settings.golden_suite_recovery_scan_seconds)


async def _cancel_and_await(task: asyncio.Task, *, name: str) -> None:
    task.cancel()
    try:
        await task
    except asyncio.CancelledError:
        pass
    except Exception:
        logger.exception("%s task ended with an error", name)


@asynccontextmanager
async def lifespan(app: FastAPI):
    pipeline = build_pipeline_dependencies()
    configure_pipeline_dependencies(pipeline)
    configure_channel_directory(HttpChannelDirectoryAdapter())
    llm_gateway.validate_configuration()
    started = perf_counter()
    token_count = await asyncio.to_thread(pipeline.token_counter.count, "")
    logger.info("Generator tokenizer ready method=%s latency_ms=%d",
                token_count.method.value, round((perf_counter() - started) * 1000))
    await conversation_state_store.ensure_indexes()
    await deployment_store.ensure_indexes()
    await knowledge_generation_store.ensure_indexes()
    await trace_store.ensure_indexes()
    await usage_store.ensure_indexes()
    await quality_review_store.ensure_indexes()
    await handoff_store.ensure_indexes()
    await test_lab_store.ensure_indexes()
    await prompt_store.ensure_indexes()
    await policy_store.ensure_indexes()
    await gap_detection_store.ensure_indexes()
    await integration_store.ensure_indexes()
    await qdrant.ensure_collection(VECTOR_COLLECTION_NAME, EMBEDDING_PROFILE.dimension)
    await opensearch.ensure_index(SEARCH_INDEX_NAME)
    redis_task = asyncio.create_task(redis_turn_worker.run(_on_turn_flush))
    knowledge_sync_task = asyncio.create_task(knowledge_sync_worker.run(handle_content_changed))
    golden_suite_task = asyncio.create_task(golden_suite_worker.run(_on_golden_suite_run))
    golden_suite_recovery_task = asyncio.create_task(_recover_golden_suite_runs())
    subscription_entitlement_task = asyncio.create_task(subscription_entitlement_worker.run())
    app.state.subscriber_task = redis_task
    app.state.knowledge_sync_task = knowledge_sync_task
    app.state.golden_suite_task = golden_suite_task
    app.state.golden_suite_recovery_task = golden_suite_recovery_task
    app.state.subscription_entitlement_task = subscription_entitlement_task
    gap_detection_task = (
        asyncio.create_task(gap_detection_jobs.run_forever())
        if settings.gap_detection_enabled else None
    )
    app.state.gap_detection_task = gap_detection_task
    try:
        yield
    finally:
        if gap_detection_task is not None:
            await _cancel_and_await(gap_detection_task, name="gap detection")
        await _cancel_and_await(golden_suite_recovery_task, name="golden suite recovery")
        await _cancel_and_await(redis_task, name="redis subscriber")
        await _cancel_and_await(knowledge_sync_task, name="rabbitmq subscriber")
        await _cancel_and_await(golden_suite_task, name="golden suite worker")
        await _cancel_and_await(subscription_entitlement_task, name="subscription entitlement subscriber")
        await http_client.close()
        await qdrant.close()
        await opensearch.close()
        await trace_store.close()
        await usage_store.close()
        await analytics_store.close()
        await gap_detection_store.close()
        await policy_store.close()
        await prompt_store.close()
        await integration_store.close()
        await test_lab_store.close()
        await quality_review_store.close()
        await handoff_store.close()
        await deployment_store.close()
        await knowledge_generation_store.close()
        await conversation_state_store.close()
        await process_event_gateway.close()
