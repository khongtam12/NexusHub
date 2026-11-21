from __future__ import annotations

import asyncio
import logging
from typing import Any
from uuid import UUID, uuid4

from app.bot_version import BotVersionConfig
from app.config.settings import settings
from app.domain.conversation.models import (
    Task,
    TaskStatus,
    Track,
    TurnStatus,
)
from app.domain.evaluation.models import VerifierVerdict
from app.domain.observability.models import SpanType
from app.domain.context import ConversationMessage
from app.application.pipeline import router
from app.domain.pipeline import assembler, guardrail_pre
from app.domain.pipeline import policy
from app.domain.pipeline.assembler import AssemblerConsistencyError
from app.infrastructure.http import platform_gateway as external_services
from app.infrastructure.http.process_event_gateway import ProcessEventType, emit_event
from app.infrastructure.llm import gateway as llm_gateway
from app.infrastructure.llm.gateway import Role
from app.infrastructure.persistence import analytics_store, conversation_state_store
from app.infrastructure.persistence.patches import TaskPatch, TurnPatch
from app.domain.pipeline.contracts import (
    AssemblerInput, CitationForAssembly, DraftGenerationInput, DraftSentenceWithCitations,
    GateResult, GuardrailMidChunk, GuardrailMidInput, GuardrailPreInput, LadderAction,
    OpenTask, PolicyAction, PolicyCheckPostInput, PolicyCheckPreInput, RetrievalInput, RetrievedChunk,
    RouterExample, RouterInput, RoutedTask, SafeChunk, TaskResultForAssembly,
    VerifyAInput, VerifyBInput, VerifyCInput,
)
from seed_data.confidence_thresholds import CONFIDENCE_THRESHOLDS_DEFAULT_CONSERVATIVE
from app.application.conversations.escalation_service import ask_clarification, handoff
from app.application.conversations.runtime_routing import ensure_mode_ownership
from app.application import deployment_control
from app.domain.deployment import DeploymentMode, RuntimeDeploymentContext
from app.application.conversations.models import TaskOutcome
from app.application.conversations.tracing import now, traced

logger = logging.getLogger(__name__)
_now = now
_traced = traced
_TaskOutcome = TaskOutcome

from app.application.conversations.info_task_processor import process_info_task
from app.application.conversations import read_task_processor as ticket_read

_process_info_task = process_info_task
_ask_clarification = ask_clarification
_handoff = handoff

async def run_pipeline(
    turn_id: UUID,
    tenant_id: UUID,
    bot_version: BotVersionConfig,
    conversation_id: str,
    contact_id: str,
    turn_raw_text: str,
    *,
    deployment: RuntimeDeploymentContext,
    recent_messages: list[ConversationMessage] | None = None,
    read_verified: bool = False,
) -> None:


    await asyncio.sleep(0.8)

    gp_input = GuardrailPreInput(
        turn_raw_text=turn_raw_text, contact_id=contact_id, tenant_id=tenant_id, rate_limit_counters={}
    )

    gp_output = await _traced(
        lambda: guardrail_pre.run(gp_input),
        turn_id=turn_id,
        tenant_id=tenant_id,
        bot_version_id=bot_version.id,
        span_type=SpanType.GUARDRAIL_PRE,
        input_obj=gp_input,
    )
    if not gp_output.passed:
        await _handoff(
            turn_id=turn_id,
            tenant_id=tenant_id,
            bot_version=bot_version,
            conversation_id=conversation_id,
            turn_raw_text=turn_raw_text,
            reason=gp_output.blocked_reason or "guardrail_pre_blocked",
            task_summaries=[],
            deployment=deployment,
        )
        return

    tools = {}
    examples = {}
    if settings.fin_ticket_read_enabled:
        tools[ticket_read.CODE] = ticket_read.TOOL
        examples[ticket_read.CODE] = ticket_read.EXAMPLES
    router_examples = [
        RouterExample(bot_version_id=bot_version.id, tool_code=code, sample_text=text)
        for code, texts in examples.items()
        for text in texts
    ]
    tool_param_schemas = {code: data["param_schema"] for code, data in tools.items()}
    persisted_open_tasks = await conversation_state_store.list_open_tasks(
        tenant_id, conversation_id
    )
    router_input = RouterInput(
        redacted_text=gp_output.redacted_text,
        open_tasks=[OpenTask(id=task.id, status=task.status,
                             summary=guardrail_pre.redact_pii(task.query or task.task_code or "")[0][:200])
                    for task in persisted_open_tasks],
        bot_version_id=bot_version.id,
        router_examples=router_examples,
        tool_param_schemas=tool_param_schemas,
        tool_tracks={code: tool["track"] for code, tool in tools.items()},
        tool_descriptions={code: tool["description"] for code, tool in tools.items()},
    )
    router_provider, router_model = llm_gateway.ROLE_CONFIG[Role.ROUTER]
    route_result = await _traced(
        lambda: router.route(router_input),
        turn_id=turn_id,
        tenant_id=tenant_id,
        bot_version_id=bot_version.id,
        span_type=SpanType.ROUTER,
        input_obj=router_input,
        provider_used=router_provider.value,
        model_used=router_model,
    )
    coverage = await _traced(
        lambda: router.check_coverage(gp_output.redacted_text, route_result.tasks),
        turn_id=turn_id,
        tenant_id=tenant_id,
        bot_version_id=bot_version.id,
        span_type=SpanType.COVERAGE_CHECK,
        input_obj={
            "redacted_text": gp_output.redacted_text,
            "tasks": [t.model_dump(mode="json") for t in route_result.tasks],
        },
        provider_used=router_provider.value,
        model_used=router_model,
    )
    await conversation_state_store.update_turn(
        turn_id,
        tenant_id,
        TurnPatch(
            coverage_status=coverage.status,
            uncovered_spans=coverage.uncovered_spans,
            sentiment=route_result.signals.sentiment,
            urgency=route_result.signals.urgency,
        ),
    )

    task_results: list[TaskResultForAssembly] = []
    task_summaries: list[dict[str, Any]] = []
    open_tasks_by_id = {str(task.id): task for task in persisted_open_tasks}
    task_ids = {
        task.id: open_tasks_by_id[task.id].id if task.id in open_tasks_by_id else uuid4()
        for task in route_result.tasks
    }
    for task in route_result.tasks:
        task_id = task_ids[task.id]
        task_started_at = _now()
        existing_task = open_tasks_by_id.get(task.id)
        if existing_task is None:
            await conversation_state_store.create_task(Task(
                id=task_id,
                origin_turn_id=turn_id,
                last_touched_turn_id=turn_id,
                conversation_id=conversation_id,
                tenant_id=tenant_id,
                bot_version_id=bot_version.id,
                track=task.track,
                task_code=task.task,
                query=task.query,
                tool_code=task.task if task.track != Track.INFO else None,
                tier=task.tier,
                status=TaskStatus.RUNNING,
                params=task.params or {},
                depends_on=[task_ids[item] for item in task.depends_on if item in task_ids],
                confidence_raw={"router": task.confidence},
                created_at=task_started_at,
                updated_at=task_started_at,
            ))
        else:
            await conversation_state_store.update_task(
                task_id,
                tenant_id,
                TaskPatch(
                    last_touched_turn_id=turn_id,
                    status=TaskStatus.RUNNING,
                    task_code=task.task,
                    query=task.query,
                    params=task.params or {},
                    confidence_raw={"router": task.confidence},
                    confidence_calibrated=None,
                ),
            )
        logger.info(
            "routing task to _process_info_task: track=%s task=%s query=%r tenant_id=%s",
            task.track, task.task, task.query, tenant_id
        )
        if task.track == Track.INFO:
            try:
                outcome = await _process_info_task(
                    task,
                    task_id,
                    gp_output.redacted_text,
                    turn_id,
                    bot_version,
                    tenant_id,
                    recent_messages=recent_messages or [],
                )


            except Exception:



                logger.exception("task %s crashed unexpectedly", task_id)
                outcome = _TaskOutcome(
                    result=TaskResultForAssembly(
                        task_id=task_id, status=TaskStatus.ESCALATED.value, result_or_hedge="", citations=[]
                    ),
                    reason="unexpected_error",
                    sources=[],
                )
        elif task.track == Track.READ and task.task == ticket_read.CODE:
            message = ticket_read.UNAVAILABLE

            async def execute_read():
                nonlocal message
                pre = await policy.check_pre(PolicyCheckPreInput(
                    task=task.model_copy(update={"query": gp_output.redacted_text}),
                    policy_rules=bot_version.policy_rules))
                if pre.action != PolicyAction.ALLOW:
                    return {"outcome": "policy_pre_" + pre.action.value}
                if ticket_read.broad_request(turn_raw_text):
                    message = ticket_read.CLARIFY
                    return {"outcome": "clarify"}
                state, message = await ticket_read.lookup(
                    tenant_id, conversation_id, contact_id, verified=read_verified,
                    live=deployment.mode == DeploymentMode.LIVE and deployment.tenant_id == tenant_id,
                    params=task.params or task.missing_params)
                post = await policy.check_post(PolicyCheckPostInput(draft_segment=message, policy_rules=bot_version.policy_rules))
                return {"outcome": state if post.action == PolicyAction.ALLOW else "policy_post_" + post.action.value}

            summary = await _traced(execute_read, turn_id=turn_id, tenant_id=tenant_id,
                                    bot_version_id=bot_version.id, task_id=task_id,
                                    span_type=SpanType.TOOL_CALL, input_obj={"tool": ticket_read.CODE})
            failed = summary["outcome"] == "unavailable"
            blocked = summary["outcome"].startswith("policy_")
            outcome = _TaskOutcome(result=TaskResultForAssembly(task_id=task_id,
                                   status=(TaskStatus.ESCALATED if blocked else TaskStatus.FAILED if failed else TaskStatus.DONE).value,
                                   result_or_hedge="" if blocked else message, citations=[]),
                                   reason=summary["outcome"] if blocked else "ticket_read_unavailable" if failed else None, sources=[])
        else:
            reason = ("protected_tool_params" if task.missing_params and gp_output.pii_flags else
                      "missing_tool_params" if task.missing_params else
                      "unknown_tool" if task.task == "unknown" else
                      f"track_{task.track.value.lower()}_not_implemented_v0.1")
            logger.info("task %s (%s) escalated: %s", task_id, task.track.value, reason)
            outcome = _TaskOutcome(
                result=TaskResultForAssembly(
                    task_id=task_id, status=TaskStatus.ESCALATED.value, result_or_hedge="", citations=[]
                ),
                reason=reason,
                sources=[],
            )
        task_results.append(outcome.result)
        persisted_status = TaskStatus(outcome.result.status)
        await conversation_state_store.update_task(
            task_id,
            tenant_id,
            TaskPatch(
                status=persisted_status,
                result=outcome.result.model_dump(mode="json"),
                needs_info_prompt=(outcome.reason if persisted_status == TaskStatus.NEEDS_INFO else None),
                resolved_at=(
                    _now()
                    if persisted_status
                    in {TaskStatus.DONE, TaskStatus.FAILED, TaskStatus.CANCELLED, TaskStatus.ESCALATED}
                    else None
                ),
            ),
        )
        task_summaries.append(
            {
                "query": task.query or task.task or task.track.value,
                "status": outcome.result.status,
                "reason": outcome.reason,
                "sources": outcome.sources,
            }
        )

    all_escalated = not task_results or all(
        r.status == TaskStatus.ESCALATED.value for r in task_results
    )
    if all_escalated:



        dominant_reason = (
            task_summaries[0].get("reason") if len(task_summaries) == 1
            else next(
                (s.get("reason") for s in task_summaries if s.get("reason")),
                "all_tasks_escalated",
            )
        )
        clarifiable_reasons = {"no_supported_sentences", "empty_draft", "tier_a_failed", "unanswerable", "missing_tool_params"}

        # Do not let a clarifiable task hide a policy or safety failure in a
        # different task. Clarification is safe only when every task qualifies.
        non_clarifiable = next(
            (s.get("reason") or "all_tasks_escalated" for s in task_summaries
             if s.get("reason") not in clarifiable_reasons),
            None,
        )
        if task_summaries and all(s.get("reason") in clarifiable_reasons for s in task_summaries):
            clarified = await _ask_clarification(
                conversation_id=conversation_id,
                bot_version=bot_version,
                turn_raw_text=turn_raw_text,
                task_summaries=task_summaries,
                turn_id=turn_id,
                tenant_id=tenant_id,
                deployment=deployment,
            )
            if not clarified:

                await _handoff(
                    turn_id=turn_id,
                    tenant_id=tenant_id,
                    bot_version=bot_version,
                    conversation_id=conversation_id,
                    turn_raw_text=turn_raw_text,
                    reason="max_clarification_exceeded",
                    task_summaries=task_summaries,
                    deployment=deployment,
                )
            else:
                for result in task_results:
                    if result.status == TaskStatus.ESCALATED.value:
                        await conversation_state_store.update_task(
                            result.task_id,
                            tenant_id,
                            TaskPatch(
                                status=TaskStatus.NEEDS_INFO,
                                needs_info_prompt=dominant_reason,
                                resolved_at=None,
                            ),
                        )

        else:
            await _handoff(
                turn_id=turn_id,
                tenant_id=tenant_id,
                bot_version=bot_version,
                conversation_id=conversation_id,
                turn_raw_text=turn_raw_text,
                reason=non_clarifiable or dominant_reason or "all_tasks_escalated",
                task_summaries=task_summaries,
                deployment=deployment,
            )
        return

    # A successful task must not conceal a safety or policy escalation from
    # another task in the same turn. Ordinary missing evidence can still be
    # assembled as a partial answer.
    safety_reason = next(
        (reason for summary in task_summaries
         if summary["status"] == TaskStatus.ESCALATED.value
         and (reason := summary.get("reason"))
         and (reason.startswith(("policy_pre_", "policy_post_"))
              or reason in {"all_chunks_flagged_injection", "conflicting_claim"})),
        None,
    )
    if safety_reason:
        await _handoff(
            turn_id=turn_id,
            tenant_id=tenant_id,
            bot_version=bot_version,
            conversation_id=conversation_id,
            turn_raw_text=turn_raw_text,
            reason=safety_reason,
            task_summaries=task_summaries,
            deployment=deployment,
        )
        return

    assembler_input = AssemblerInput(
        tasks=task_results,
        uncovered_spans=[
            *[span.text for span in coverage.uncovered_spans],
            *[s["query"] for s in task_summaries if s["status"] == TaskStatus.ESCALATED.value],
        ],
    )
    try:
        assembler_output = await _traced(
            lambda: assembler.run(assembler_input),
            turn_id=turn_id,
            tenant_id=tenant_id,
            bot_version_id=bot_version.id,
            span_type=SpanType.ASSEMBLER,
            input_obj=assembler_input,
        )
    except AssemblerConsistencyError:


        logger.exception("assembler consistency error for turn_id=%s", turn_id)
        await _handoff(
            turn_id=turn_id,
            tenant_id=tenant_id,
            bot_version=bot_version,
            conversation_id=conversation_id,
            turn_raw_text=turn_raw_text,
            reason="assembler_consistency_error",
            task_summaries=task_summaries,
            deployment=deployment,
        )
        return

    current_mode = await deployment_control.resolve_mode(
        tenant_id, bot_version.id, deployment.channel_type, deployment.channel_id
    )
    latest_conversation = await external_services.get_conversation(conversation_id, str(tenant_id))
    latest_data = latest_conversation.get("data") or {}
    if any(t.track == Track.READ and t.task == ticket_read.CODE for t in route_result.tasks) and (
            latest_data.get("tenantId") != str(tenant_id) or latest_data.get("contactId") != contact_id):
        await conversation_state_store.update_turn(turn_id, tenant_id,
                                                  TurnPatch(status=TurnStatus.CANCELLED, ended_at=_now()))
        return
    if current_mode is not deployment.mode:
        if current_mode is not DeploymentMode.LIVE:
            await ensure_mode_ownership(conversation_id, latest_data, current_mode)
        logger.info(
            "delivery suppressed after deployment mode changed turn_id=%s from=%s to=%s",
            turn_id,
            deployment.mode.value,
            current_mode.value,
        )
        await conversation_state_store.update_turn(
            turn_id, tenant_id, TurnPatch(status=TurnStatus.CANCELLED, ended_at=_now())
        )
        return
    if not await ensure_mode_ownership(conversation_id, latest_data, current_mode):
        logger.info(
            "delivery suppressed by runtime routing turn_id=%s mode=%s status=%s",
            turn_id,
            current_mode.value,
            latest_data.get("status"),
        )
        await conversation_state_store.update_turn(
            turn_id, tenant_id, TurnPatch(status=TurnStatus.CANCELLED, ended_at=_now())
        )
        return
    direction = (
        "OUTBOUND"
        if deployment.customer_visible and current_mode == DeploymentMode.LIVE
        else "INTERNAL"
    )
    knowledge_media = [
        {
            "assetId": attachment.asset_id,
            "url": attachment.url,
            "contentType": attachment.content_type,
            "label": attachment.label,
            "pageNumber": attachment.page_number,
            "sourceLocator": attachment.source_locator,
            "sourceChunkId": str(attachment.source_chunk_id),
            "confidence": attachment.confidence,
        }
        for attachment in assembler_output.attachments
    ]
    message_response = await external_services.send_message(
        {
            "tenant_id": str(tenant_id),
            "conversation_id": conversation_id,
            "direction": direction,
            "sender_type": "BOT",
            "sender_id": str(bot_version.id),
            "message_type": "TEXT",
            "content": assembler_output.final_text,
          "payload": {"knowledgeMedia": knowledge_media},
        }

    )
    await conversation_state_store.update_turn(
        turn_id,
        tenant_id,
        TurnPatch(
            status=TurnStatus.DONE,
            outbound_message_id=(message_response.get("data") or {}).get("id"),
            ended_at=_now(),
        ),
    )
    await emit_event(
        conversation_id,
        ProcessEventType.COMPLETED,
        data={
            "message": assembler_output.final_text,
            "citations": [
                {"chunk_id": str(c.chunk_id)}
                for task in task_results
                for c in task.citations
            ],
            "attachments": [
                {
                    "type": "DOCUMENT_IMAGE",
                    "assetId": attachment.asset_id,
                    "url": attachment.url,
                    "contentType": attachment.content_type,
                    "label": attachment.label,
                    "pageNumber": attachment.page_number,
                    "sourceLocator": attachment.source_locator,
                    "sourceChunkId": str(attachment.source_chunk_id),
                    "confidence": attachment.confidence,
                }
                for attachment in assembler_output.attachments
            ],
        })
