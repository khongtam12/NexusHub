from __future__ import annotations

import asyncio
import logging
from contextlib import AsyncExitStack
from typing import Any
from uuid import UUID, uuid4

from app.bot_version import BotVersionConfig
from app.config.settings import settings
from app.domain.conversation.models import (
    CoverageStatus,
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
from app.domain.integrations import ToolIdentityPolicy
from app.application.conversations.models import TaskOutcome
from app.application.conversations.tracing import now, traced

logger = logging.getLogger(__name__)
_now = now
_traced = traced
_TaskOutcome = TaskOutcome

from app.application.conversations.info_task_processor import process_info_task
from app.application.conversations import read_task_processor as ticket_read
from app.application.conversations import tenant_tools
from app.application.conversations import ticket_action, ticket_confirmation
from app.application.conversations import response_synthesis

_process_info_task = process_info_task
_ask_clarification = ask_clarification
_handoff = handoff


async def _dispose_coverage(task: asyncio.Task) -> None:
    if not task.done():
        task.cancel()
    # Drain the task even if it already failed. Early exits have their own
    # outcome; the normal answer path still awaits and checks coverage.
    await asyncio.gather(task, return_exceptions=True)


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
    order_grant: tuple[str, str] | None = None,
    inbound_message_id: str | None = None,
) -> None:
    async with AsyncExitStack() as cleanup:
        await _run_pipeline(
            turn_id, tenant_id, bot_version, conversation_id, contact_id, turn_raw_text,
            deployment=deployment, recent_messages=recent_messages, read_verified=read_verified,
            order_grant=order_grant, inbound_message_id=inbound_message_id, cleanup=cleanup,
        )


async def _run_pipeline(
    turn_id: UUID,
    tenant_id: UUID,
    bot_version: BotVersionConfig,
    conversation_id: str,
    contact_id: str,
    turn_raw_text: str,
    *,
    deployment: RuntimeDeploymentContext,
    recent_messages: list[ConversationMessage] | None,
    read_verified: bool,
    order_grant: tuple[str, str] | None,
    inbound_message_id: str | None,
    cleanup: AsyncExitStack,
) -> None:
    gp_input = GuardrailPreInput(
        turn_raw_text=ticket_confirmation.redact_codes(turn_raw_text), contact_id=contact_id, tenant_id=tenant_id, rate_limit_counters={}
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
            turn_raw_text=gp_input.turn_raw_text,
            reason=gp_output.blocked_reason or "guardrail_pre_blocked",
            task_summaries=[],
            deployment=deployment,
        )
        return

    tools = {}
    examples = {}
    order_scope = (str(tenant_id), deployment.channel_id, conversation_id, contact_id)
    active_tenant_tools = await tenant_tools.load_active_tools(
        tenant_id, deployment=deployment, read_verified=read_verified
    )
    if active_tenant_tools:
        dyn_tools, dyn_examples = tenant_tools.build_router_specs(active_tenant_tools)
        tools.update(dyn_tools)
        examples.update(dyn_examples)
    used_tenant_tools: list[tenant_tools.ActiveTenantTool] = []
    private_tool_data = False
    action_live = (settings.fin_ticket_write_enabled and read_verified and inbound_message_id
                   and deployment.customer_visible and deployment.tenant_id == tenant_id and deployment.channel_id)
    if action_live:
        tools[ticket_action.CODE] = ticket_action.TOOL
        examples[ticket_action.CODE] = ticket_action.EXAMPLES
    action_scope = (
        ticket_confirmation.TicketScope(str(tenant_id), deployment.channel_id, conversation_id, contact_id)
        if action_live
        else None
    )
    is_confirm_or_title_cmd = bool(
        ticket_confirmation.command(turn_raw_text)
        or (action_live and ticket_action.title_command(turn_raw_text))
    )
    reminder = (await ticket_action.pending_reminder(action_scope, turn_raw_text, verified=read_verified, live=True)
                if action_scope is not None and not is_confirm_or_title_cmd else None)
    is_title_followup = bool(
        reminder is None and
        not is_confirm_or_title_cmd
        and action_scope is not None
        and await ticket_action.consume_awaiting_title(
            action_scope, inbound_message_id, verified=read_verified, live=True
        )
    )
    if is_confirm_or_title_cmd or is_title_followup or reminder is not None:
        if not action_live or action_scope is None:
            await conversation_state_store.update_turn(turn_id, tenant_id, TurnPatch(status=TurnStatus.CANCELLED, ended_at=_now()))
            return
        scope = action_scope
        message = ""
        pending_followup_title: str | None = None

        async def execute_action():
            nonlocal message, pending_followup_title
            if reminder is not None:
                state, message = reminder
            elif is_title_followup:
                state, message, pending_followup_title = await ticket_action.prepare_from_turn(
                    scope, deployment, inbound_message_id, turn_raw_text, verified=read_verified
                )
            else:
                state, message = await ticket_action.execute(
                    scope, deployment, inbound_message_id, turn_raw_text,
                    bot_version.runtime_limits.confirm_ttl_seconds, verified=read_verified,
                )
            return {"outcome": state}

        summary = await _traced(execute_action, turn_id=turn_id, tenant_id=tenant_id, bot_version_id=bot_version.id,
                                span_type=SpanType.TOOL_CALL, input_obj={"tool": ticket_action.CODE})
        state = summary["outcome"]
        if state == "suppressed" or not await ticket_action.current(scope, deployment):
            await conversation_state_store.update_turn(turn_id, tenant_id, TurnPatch(status=TurnStatus.CANCELLED, ended_at=_now()))
            return
        post = await policy.check_post(PolicyCheckPostInput(draft_segment=ticket_confirmation.redact_codes(message),
                                                            policy_rules=bot_version.policy_rules))
        if state == "handoff" or state.startswith("policy_") or post.action != PolicyAction.ALLOW:
            await _handoff(turn_id=turn_id, tenant_id=tenant_id, bot_version=bot_version, conversation_id=conversation_id,
                           turn_raw_text=gp_input.turn_raw_text,
                           reason=(state if state.startswith("policy_") else "ticket_action_unavailable"),
                           task_summaries=[], deployment=deployment)
            return
        if is_title_followup and state == "needs_confirm" and pending_followup_title:
            state, message = await ticket_action.commit_proposal(
                scope, inbound_message_id, pending_followup_title,
                bot_version.runtime_limits.confirm_ttl_seconds, verified=read_verified, live=True,
            )
            if state == "handoff":
                await _handoff(turn_id=turn_id, tenant_id=tenant_id, bot_version=bot_version, conversation_id=conversation_id,
                               turn_raw_text=gp_input.turn_raw_text, reason="ticket_action_unavailable",
                               task_summaries=[], deployment=deployment)
                return
        elif is_title_followup and state == "needs_info":
            await ticket_action.mark_awaiting_title(
                scope, inbound_message_id, bot_version.runtime_limits.confirm_ttl_seconds,
                verified=read_verified, live=True,
            )
        sent = await external_services.send_message(dict(tenant_id=str(tenant_id), conversation_id=conversation_id,
                    direction="OUTBOUND", sender_type="BOT", sender_id=str(bot_version.id), message_type="TEXT", content=message))
        status = {"needs_info": TurnStatus.AWAITING_INFO, "needs_confirm": TurnStatus.AWAITING_CONFIRM,
                  "reminder_lookup_unavailable": TurnStatus.FAILED}.get(state, TurnStatus.DONE)
        await conversation_state_store.update_turn(turn_id, tenant_id, TurnPatch(status=status, outbound_message_id=(sent.get("data") or {}).get("id"),
                                                                                ended_at=_now()))
        await emit_event(conversation_id, ProcessEventType.COMPLETED, data={"outcome": state})
        return
    if settings.fin_ticket_read_enabled:
        tools[ticket_read.CODE] = ticket_read.TOOL
        examples[ticket_read.CODE] = ticket_read.EXAMPLES
    router_examples = [
        RouterExample(bot_version_id=bot_version.id, tool_code=code, sample_text=text)
        for code, texts in examples.items()
        for text in texts
    ]
    tool_param_schemas = {code: data["param_schema"] for code, data in tools.items()}
    if active_tenant_tools:
        persisted_open_tasks, stored_entity_refs = await asyncio.gather(
            conversation_state_store.list_open_tasks(tenant_id, conversation_id),
            tenant_tools.load_entity_refs(tenant_id, conversation_id),
        )
    else:
        persisted_open_tasks = await conversation_state_store.list_open_tasks(
            tenant_id, conversation_id
        )
        stored_entity_refs = []
    open_task_inputs: list[OpenTask] = []
    for task in persisted_open_tasks:
        tool_code = task.tool_code or task.task_code
        schema = tool_param_schemas.get(tool_code or "", {}) if tool_code else {}
        safe_params: dict[str, Any] = {}
        for k, v in (task.params or {}).items():
            if v is None:
                continue
            if isinstance(v, str):
                redacted_val = guardrail_pre.redact_pii(v)[0].strip()
                if redacted_val:
                    safe_params[k] = redacted_val[:128]
            elif isinstance(v, (int, float, bool)):
                safe_params[k] = v
        required_fields = list(schema.get("required") or [])
        missing_fields = [
            f for f in required_fields
            if f not in safe_params or str(safe_params.get(f, "")).strip() == ""
        ]
        open_task_inputs.append(
            OpenTask(
                id=task.id,
                status=task.status,
                summary=guardrail_pre.redact_pii(task.query or task.task_code or "")[0][:200],
                tool_code=tool_code,
                collected_params=safe_params,
                missing_params=missing_fields,
            )
        )
    router_input = RouterInput(
        redacted_text=gp_output.redacted_text,
        open_tasks=open_task_inputs,
        bot_version_id=bot_version.id,
        router_examples=router_examples,
        tool_param_schemas=tool_param_schemas,
        tool_tracks={code: tool["track"] for code, tool in tools.items()},
        tool_descriptions={code: tool["description"] for code, tool in tools.items()},
        recent_messages=recent_messages or [],
        entity_refs=stored_entity_refs,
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
   
    coverage_task = asyncio.create_task(
        _traced(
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
    )
    cleanup.push_async_callback(_dispose_coverage, coverage_task)
    await conversation_state_store.update_turn(
        turn_id,
        tenant_id,
        TurnPatch(
            sentiment=route_result.signals.sentiment,
            urgency=route_result.signals.urgency,
        ),
    )

    task_results: list[TaskResultForAssembly] = []
    task_summaries: list[dict[str, Any]] = []
    synthesis_items: list[response_synthesis.SynthesisItem] = []
    pending_ticket_proposal: tuple[str, str] | None = None
    pending_ticket_awaiting_title = False
    pending_tool_needs_info = False
    open_tasks_by_id = {str(task.id): task for task in persisted_open_tasks}
    open_needs_info_by_tool: dict[str, list[Task]] = {}
    for open_t in persisted_open_tasks:
        t_code = open_t.tool_code or open_t.task_code
        if open_t.track == Track.READ and open_t.status == TaskStatus.NEEDS_INFO and t_code:
            open_needs_info_by_tool.setdefault(t_code, []).append(open_t)

    matched_open_tasks: dict[str, Task] = {}
    claimed_open_ids: set[UUID] = set()
    for task in route_result.tasks:
        direct = open_tasks_by_id.get(task.id)
        if direct is not None and direct.id not in claimed_open_ids:
            matched_open_tasks[task.id] = direct
            claimed_open_ids.add(direct.id)
        elif task.track == Track.READ and task.task:
            candidates = [
                c for c in open_needs_info_by_tool.get(task.task, [])
                if c.id not in claimed_open_ids
            ]
            if len(candidates) == 1:
                matched_open_tasks[task.id] = candidates[0]
                claimed_open_ids.add(candidates[0].id)

    task_ids = {
        task.id: matched_open_tasks[task.id].id if task.id in matched_open_tasks else uuid4()
        for task in route_result.tasks
    }
    for task in route_result.tasks:
        task_id = task_ids[task.id]
        task_started_at = _now()
        existing_task = matched_open_tasks.get(task.id)
        effective_params: dict[str, Any] = {}
        if existing_task is not None and existing_task.params:
            allowed_keys = set(tool_param_schemas.get(task.task or "", {}).get("properties", {}))
            for k, v in existing_task.params.items():
                if v is not None and str(v).strip() != "" and (not allowed_keys or k in allowed_keys):
                    effective_params[k] = v
        if task.params:
            for k, v in task.params.items():
                if v is not None and str(v).strip() != "":
                    effective_params[k] = v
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
                params=effective_params,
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
                    params=effective_params,
                    confidence_raw={"router": task.confidence},
                    confidence_calibrated=None,
                ),
            )
        logger.info(
            "dispatching routed task: track=%s task=%s tenant_id=%s",
            task.track, task.task, tenant_id
        )
        extracted_task_refs: list[dict[str, str]] = []
        if task.track == Track.INFO:
            try:
                outcome = await _process_info_task(
                    task,
                    task_id,
                    gp_output.redacted_text,
                    turn_id,
                    bot_version,
                    tenant_id,
                    conversation_id=conversation_id,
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
        elif action_live and task.track == Track.ACTION and task.task == ticket_action.CODE:
            scope = action_scope
            action_msg = ""
            draft_title: str | None = None

            async def propose_action():
                nonlocal action_msg, draft_title
                pre = await policy.check_pre(PolicyCheckPreInput(task=task, policy_rules=bot_version.policy_rules))
                if pre.action != PolicyAction.ALLOW:
                    return {"outcome": "policy_pre_" + pre.action.value}
                state, action_msg, draft_title = await ticket_action.prepare_from_turn(
                    scope, deployment, inbound_message_id, turn_raw_text, verified=read_verified,
                )
                if state in ("handoff", "suppressed") or state.startswith("policy_"):
                    return {"outcome": state}
                post = await policy.check_post(PolicyCheckPostInput(
                    draft_segment=ticket_confirmation.redact_codes(action_msg),
                    policy_rules=bot_version.policy_rules,
                ))
                if post.action != PolicyAction.ALLOW:
                    return {"outcome": "policy_post_" + post.action.value}
                return {"outcome": state}

            summary = await _traced(propose_action, turn_id=turn_id, tenant_id=tenant_id,
                                    bot_version_id=bot_version.id, task_id=task_id,
                                    span_type=SpanType.TOOL_CALL, input_obj={"tool": ticket_action.CODE})
            state = summary["outcome"]
            ok = state in ("needs_confirm", "needs_info", "existing")
            if state == "needs_confirm" and draft_title:
                pending_ticket_proposal = (action_msg, draft_title)
            elif state == "needs_info":
                pending_ticket_awaiting_title = True
            task_status = (
                TaskStatus.NEEDS_INFO if state == "needs_info"
                else TaskStatus.DONE if ok
                else TaskStatus.ESCALATED
            )
            reason = (
                state if (ok or state.startswith(("policy_pre_", "policy_post_")))
                else "ticket_action_unavailable"
            )
            outcome = _TaskOutcome(result=TaskResultForAssembly(task_id=task_id,
                                   # Store only the redacted placeholder text in task result & Assembler.
                                   # Real confirmation codes are generated in Redis only right before send_message.
                                   status=task_status.value,
                                   result_or_hedge=action_msg if ok else "", citations=[]),
                                   reason=reason, sources=[])
        elif task.track == Track.READ and (task.task == ticket_read.CODE or task.task in active_tenant_tools):
            message = ticket_read.UNAVAILABLE

            async def execute_read():
                nonlocal message, private_tool_data
                pre = await policy.check_pre(PolicyCheckPreInput(
                    task=task.model_copy(update={"query": gp_output.redacted_text}),
                    policy_rules=bot_version.policy_rules))
                if pre.action != PolicyAction.ALLOW:
                    return {"outcome": "policy_pre_" + pre.action.value}
                if task.task in active_tenant_tools:
                    entry = active_tenant_tools[task.task]
                    state, message, is_private = await tenant_tools.lookup(
                        entry,
                        grant=order_grant,
                        scope=order_scope,
                        params=effective_params,
                        text=turn_raw_text,
                        task_query=(task.query or "").strip() or gp_output.redacted_text,
                        recent_messages=recent_messages,
                        entity_refs=stored_entity_refs,
                        sibling_tools=active_tenant_tools,
                        extracted_refs_out=extracted_task_refs,
                        resolved_params_out=effective_params,
                    )
                    if state == "ok":
                        used_tenant_tools.append(entry)
                        private_tool_data |= is_private
                elif ticket_read.broad_request(turn_raw_text):
                    message = ticket_read.CLARIFY
                    return {"outcome": "clarify"}
                else:
                    state, message = await ticket_read.lookup(
                    tenant_id, conversation_id, contact_id, verified=read_verified,
                    live=deployment.mode == DeploymentMode.LIVE and deployment.tenant_id == tenant_id,
                    params=effective_params or task.missing_params)
                post = await policy.check_post(PolicyCheckPostInput(draft_segment=message, policy_rules=bot_version.policy_rules))
                return {"outcome": state if post.action == PolicyAction.ALLOW else "policy_post_" + post.action.value}

            summary = await _traced(execute_read, turn_id=turn_id, tenant_id=tenant_id,
                                    bot_version_id=bot_version.id, task_id=task_id,
                                    span_type=SpanType.TOOL_CALL, input_obj={"tool": task.task})
            read_outcome = summary["outcome"]
            kb_fallback_outcome: _TaskOutcome | None = None
            if (
                read_outcome == "empty"
                and task.task in active_tenant_tools
                and active_tenant_tools[task.task].tool.identity_policy == ToolIdentityPolicy.PUBLIC_READ
            ):
                logger.info(
                    "public_read tool %s returned empty; attempting knowledge fallback for task %s",
                    task.task, task_id,
                )
                kb_task = task.model_copy(
                    update={
                        "track": Track.INFO,
                        "task": None,
                        "query": task.query or gp_output.redacted_text,
                    }
                )
                try:
                    candidate = await _process_info_task(
                        kb_task,
                        task_id,
                        gp_output.redacted_text,
                        turn_id,
                        bot_version,
                        tenant_id,
                        conversation_id=conversation_id,
                        recent_messages=recent_messages or [],
                    )
                    if candidate.result.status == TaskStatus.DONE.value:
                        kb_fallback_outcome = _TaskOutcome(
                            result=candidate.result,
                            reason="kb_fallback_from_empty_public_tool",
                            sources=candidate.sources,
                        )
                        logger.info(
                            "knowledge fallback succeeded for task %s (tool=%s, citations=%d)",
                            task_id, task.task, len(candidate.result.citations),
                        )
                except Exception:
                    logger.exception("knowledge fallback crashed for task %s", task_id)

            if kb_fallback_outcome is not None:
                outcome = kb_fallback_outcome
            else:
                failed = read_outcome == "unavailable"
                blocked = read_outcome.startswith("policy_")
                clarifying = read_outcome == "clarify"
                if clarifying:
                    pending_tool_needs_info = True
                read_task_status = (
                    TaskStatus.ESCALATED if blocked
                    else TaskStatus.FAILED if failed
                    else TaskStatus.NEEDS_INFO if clarifying
                    else TaskStatus.DONE
                )
                outcome = _TaskOutcome(
                    result=TaskResultForAssembly(
                        task_id=task_id,
                        status=read_task_status.value,
                        result_or_hedge="" if blocked else message,
                        citations=[],
                    ),
                    reason=(
                        read_outcome if blocked
                        else "ticket_read_unavailable" if failed
                        else "missing_tool_params" if clarifying
                        else "public_tool_empty" if read_outcome == "empty"
                        else None
                    ),
                    sources=[],
                    synthesis_eligible=(
                        read_outcome == "ok"
                        and task.task in active_tenant_tools
                        and active_tenant_tools[task.task].tool.identity_policy == ToolIdentityPolicy.PUBLIC_READ
                    ),
                )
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
        if (
            outcome.synthesis_eligible
            and outcome.result.status == TaskStatus.DONE.value
            and outcome.result.result_or_hedge
        ):
            synthesis_items.append(response_synthesis.SynthesisItem(
                query=task.query or gp_output.redacted_text,
                answer=outcome.result.result_or_hedge,
            ))
        persisted_status = TaskStatus(outcome.result.status)
        persisted_result = outcome.result.model_dump(mode="json")
        if extracted_task_refs:
            persisted_result["entity_refs"] = extracted_task_refs[:25]
        await conversation_state_store.update_task(
            task_id,
            tenant_id,
            TaskPatch(
                status=persisted_status,
                params=effective_params,
                result=persisted_result,
                needs_info_prompt=(
                    (outcome.result.result_or_hedge or outcome.reason)
                    if persisted_status == TaskStatus.NEEDS_INFO
                    else None
                ),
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

    # Cancel stale READ NEEDS_INFO tasks from prior turns if the customer switched topics.
    if any(r.status == TaskStatus.DONE.value for r in task_results):
        for stale in persisted_open_tasks:
            if (
                stale.track == Track.READ
                and stale.status == TaskStatus.NEEDS_INFO
                and stale.id not in claimed_open_ids
            ):
                await conversation_state_store.update_task(
                    stale.id,
                    tenant_id,
                    TaskPatch(status=TaskStatus.CANCELLED, resolved_at=_now()),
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

    coverage = await coverage_task
    await conversation_state_store.update_turn(
        turn_id,
        tenant_id,
        TurnPatch(
            coverage_status=coverage.status,
            uncovered_spans=coverage.uncovered_spans,
        ),
    )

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

    # The deterministic assembler already checked consistency and built the
    # citations/media. Only replace its text when every task is a complete
    # public answer; mixed action/private/failed/partial turns stay untouched.
    if (
        len(synthesis_items) >= 2
        and len(synthesis_items) == len(task_results)
        and not private_tool_data
        and response_synthesis.requested_mode(gp_output.redacted_text)
    ):
        synthesized = await response_synthesis.synthesize(
            gp_output.redacted_text, synthesis_items, bot_version.policy_rules,
        )
        if synthesized is not None:
            comparison_complete = synthesized.resolved_comparison and all(
                response_synthesis.is_comparison_marker(span.text) for span in coverage.uncovered_spans
            )
            remaining = [
                span for span in coverage.uncovered_spans
                if not (comparison_complete and response_synthesis.is_comparison_marker(span.text))
            ]
            candidate_text = assembler.render_reply(
                [synthesized.text], [span.text for span in remaining],
            )
            # Include the preserved coverage notice in the final policy check.
            # On rejection keep the original validated assembly and coverage.
            try:
                final_policy = await policy.check_post(PolicyCheckPostInput(
                    draft_segment=candidate_text, policy_rules=bot_version.policy_rules,
                ))
                final_allowed = final_policy.action == PolicyAction.ALLOW
            except Exception:
                final_allowed = False
            if final_allowed:
                assembler_output = assembler_output.model_copy(update={"final_text": candidate_text})
                if len(remaining) != len(coverage.uncovered_spans):
                    await conversation_state_store.update_turn(
                        turn_id, tenant_id,
                        TurnPatch(
                            coverage_status=CoverageStatus.PARTIAL if remaining else CoverageStatus.COMPLETE,
                            uncovered_spans=remaining,
                        ),
                    )
            else:
                logger.info("synthesis fallback reason=final_policy_rejected")
    elif response_synthesis.requested_mode(gp_output.redacted_text):
        logger.info("synthesis skipped reason=incomplete_or_protected_tasks")

    current_mode = await deployment_control.resolve_mode(
        tenant_id, bot_version.id, deployment.channel_type, deployment.channel_id
    )
    latest_conversation = await external_services.get_conversation(conversation_id, str(tenant_id))
    latest_data = latest_conversation.get("data") or {}
    has_ticket_read = any(t.track == Track.READ and t.task == ticket_read.CODE for t in route_result.tasks)
    if used_tenant_tools and (
            current_mode != DeploymentMode.LIVE or latest_data.get("tenantId") != str(tenant_id)
            or latest_data.get("channelId") != deployment.channel_id or latest_data.get("contactId") != contact_id
            or latest_data.get("status") != "BOT_HANDLED" or latest_data.get("assignedAgentId")
            or not await tenant_tools.still_authorized(
                tenant_id,
                used_tenant_tools,
                grant=order_grant,
                scope=order_scope,
                has_private_data=private_tool_data,
            )):
        await conversation_state_store.update_turn(turn_id, tenant_id, TurnPatch(status=TurnStatus.CANCELLED, ended_at=_now()))
        return
    has_ticket_action = any(t.track == Track.ACTION and t.task == ticket_action.CODE for t in route_result.tasks)
    if has_ticket_read and (
            latest_data.get("tenantId") != str(tenant_id) or latest_data.get("contactId") != contact_id):
        await conversation_state_store.update_turn(turn_id, tenant_id,
                                                  TurnPatch(status=TurnStatus.CANCELLED, ended_at=_now()))
        return
    if has_ticket_action and (
            not action_live
            or action_scope is None
            or current_mode is not DeploymentMode.LIVE
            or latest_data.get("tenantId") != str(tenant_id)
            or latest_data.get("contactId") != contact_id
            or latest_data.get("channelId") != deployment.channel_id
            or latest_data.get("status") != "BOT_HANDLED"
            or bool(latest_data.get("assignedAgentId"))):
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
    final_content = assembler_output.final_text
    if pending_ticket_proposal is not None and action_scope is not None:
        placeholder_prompt, draft_title = pending_ticket_proposal
        commit_state, committed_prompt = await ticket_action.commit_proposal(
            action_scope, inbound_message_id, draft_title,
            bot_version.runtime_limits.confirm_ttl_seconds, verified=read_verified, live=True,
        )
        if commit_state == "handoff":
            await _handoff(
                turn_id=turn_id,
                tenant_id=tenant_id,
                bot_version=bot_version,
                conversation_id=conversation_id,
                turn_raw_text=gp_input.turn_raw_text,
                reason="ticket_action_unavailable",
                task_summaries=task_summaries,
                deployment=deployment,
            )
            return
        final_content = final_content.replace(placeholder_prompt, committed_prompt, 1)
    elif pending_ticket_awaiting_title and action_scope is not None:
        await ticket_action.mark_awaiting_title(
            action_scope, inbound_message_id, bot_version.runtime_limits.confirm_ttl_seconds,
            verified=read_verified, live=True,
        )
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
            "content": final_content,
            "payload": {"knowledgeMedia": knowledge_media},
        }

    )
    turn_status = (
        TurnStatus.AWAITING_CONFIRM if pending_ticket_proposal is not None
        else TurnStatus.AWAITING_INFO if (pending_ticket_awaiting_title or pending_tool_needs_info)
        else TurnStatus.DONE
    )
    await conversation_state_store.update_turn(
        turn_id,
        tenant_id,
        TurnPatch(
            status=turn_status,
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
