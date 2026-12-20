from __future__ import annotations

import logging
import inspect
from uuid import UUID, uuid4
import httpx
from app.application.conversations.escalation_service import handoff
from app.application.conversations.pipeline_runner import run_pipeline
from app.application.conversations.read_task_processor import verified_message
from app.application.conversations.ticket_confirmation import redact_codes
from app.application.pipeline.router_validation import InvalidModelOutput
from app.application.conversations.runtime_routing import ensure_mode_ownership
from app.application import deployment_control
from app.bot_version import get_active_bot_version
from app.domain.conversation.models import CoverageStatus, Turn, TurnStatus
from app.domain.context import ConversationMessage
from app.config.settings import settings
from app.infrastructure.http import platform_gateway as external_services
from app.infrastructure.http.process_event_gateway import ProcessEventType, emit_event
from app.infrastructure.observability import trace_store as trace
from app.infrastructure.persistence import conversation_state_store
from app.infrastructure.persistence.patches import TurnPatch
from app.application.conversations.tracing import now

logger = logging.getLogger(__name__)


def _recent_conversation_messages(
    messages: list[dict], current_inbound_message_id: str
) -> list[ConversationMessage]:
    normalized: list[ConversationMessage] = []
    for message in reversed(messages):
        if bool(message.get("isInternal") or message.get("is_internal")):
            continue
        message_id = str(message.get("id") or message.get("_id") or "")
        if message_id == current_inbound_message_id:
            continue
        content = str(message.get("content") or "").strip()
        if not content:
            continue
        sender_type = str(message.get("senderType") or message.get("sender_type") or "").upper()
        direction = str(message.get("direction") or "").upper()
        role = "ASSISTANT" if sender_type == "BOT" or direction == "OUTBOUND" else "USER"
        normalized.append(ConversationMessage(role=role, content=redact_codes(content)))
    return normalized[-settings.generator_recent_message_limit:]


async def _resolve_active_bot_version(tenant_id: UUID):
    result = get_active_bot_version(tenant_id)
    return await result if inspect.isawaitable(result) else result

async def handle_turn(conversation_id: str, inbound_message_id: str, turn_raw_text: str, tenant_id_str: str = "",
                      *, event_sender_id: str | None = None) -> None:
    turn_id = uuid4()
    from app.domain.observability.usage_models import UsageSurface
    from app.infrastructure.observability.usage_context import usage_scope

    with usage_scope(tenant_id=tenant_id_str or None, surface=UsageSurface.FIN, turn_id=turn_id):
        await _handle_turn_inner(
            turn_id,
            conversation_id,
            inbound_message_id,
            turn_raw_text,
            tenant_id_str,
            event_sender_id=event_sender_id,
        )


async def _handle_turn_inner(
    turn_id,
    conversation_id: str,
    inbound_message_id: str,
    turn_raw_text: str,
    tenant_id_str: str = "",
    *,
    event_sender_id: str | None = None,
) -> None:



    try:
        tenant_id = UUID(str(tenant_id_str))
    except ValueError:
        logger.warning("turn rejected: invalid tenant, conversation=%s", conversation_id)
        return
    tenant_id_str = str(tenant_id)
    try:
        conversation_resp = await external_services.get_conversation(conversation_id, tenant_id_str)
    except httpx.HTTPError:
        logger.exception("get_conversation failed for conversation_id=%s", conversation_id)
        return
    conversation = conversation_resp.get("data") or {}



    if str(conversation.get("tenantId")).lower() != tenant_id_str:
        logger.warning("turn rejected: conversation tenant mismatch, conversation=%s", conversation_id)
        return
    bot_version = await _resolve_active_bot_version(tenant_id)
    channel_id = conversation.get("channelId")
    channel_type = conversation.get("channelType") or "WEB_WIDGET"
    deployment = await deployment_control.resolve_context(
        tenant_id,
        bot_version.id,
        channel_type,
        channel_id,
    )
    if not await ensure_mode_ownership(conversation_id, conversation, deployment.mode):
        logger.info(
            "Fin AI turn skipped by runtime routing tenant_id=%s conversation_id=%s "
            "channel=%s mode=%s status=%s",
            tenant_id,
            conversation_id,
            channel_type,
            deployment.mode.value,
            conversation.get("status"),
        )
        return

    from app.application import quota_guard
    from app.domain.observability.usage_models import UsageSurface
    from app.infrastructure.observability.usage_context import set_current_billing_period

    quota_decision = await quota_guard.check_quota(tenant_id_str, UsageSurface.FIN)
    if not quota_decision.allowed:
        await handoff(
            turn_id=turn_id,
            tenant_id=tenant_id,
            bot_version=bot_version,
            conversation_id=conversation_id,
            turn_raw_text=turn_raw_text,
            reason=quota_decision.status.value,
            task_summaries=[],
            deployment=deployment,
            skip_llm_localization=True,
        )
        return
    # Pin Fin's usage events to the exact subscription billing_period_id checked above.
    set_current_billing_period(quota_decision.billing_period_id)

    await emit_event(conversation_id, ProcessEventType.STARTED)

    contact_id = conversation.get("contactId")
    if not contact_id:
        logger.error("conversation %s has no contactId", conversation_id)
        return

    try:
        contact = await external_services.get_contact(contact_id, tenant_id_str)
    except httpx.HTTPError:
        logger.exception("get_contact failed for contact_id=%s", contact_id)
        return





    if contact.get("tenantId") != tenant_id_str:
        logger.error(
            "tenant mismatch: contact %s tenantId=%s, expected %s",
            contact_id,
            contact.get("tenantId"),
            tenant_id_str,
        )
        return

    read_verified = False
    order_grant = None
    try:
        raw_messages = await external_services.list_recent_messages(
            conversation_id,
            limit=settings.generator_recent_message_limit + 1,
        )
        recent_messages = _recent_conversation_messages(raw_messages, inbound_message_id)
        read_verified = (event_sender_id == contact_id and bool(channel_id)
                         and contact.get("id") == contact_id
                         and verified_message(raw_messages, inbound_message_id, tenant_id_str,
                                              conversation_id, contact_id, turn_raw_text, channel_id))
        if read_verified and deployment.channel_type == "WEB_WIDGET":
            for msg in raw_messages:
                if not isinstance(msg, dict) or msg.get("id") != inbound_message_id:
                    continue
                payload = msg.get("payload")
                external = msg.get("channel_message_id", msg.get("channelMessageId"))
                if isinstance(payload, dict) and isinstance(payload.get("orderGrant"), str) and isinstance(external, str):
                    order_grant = (payload["orderGrant"], external)
    except httpx.HTTPError:
        logger.warning(
            "recent conversation history unavailable conversation_id=%s",
            conversation_id,
            exc_info=True,
        )
        recent_messages = []

    started_at = now()
    await conversation_state_store.create_turn(
        Turn(
            id=turn_id,
            conversation_id=conversation_id,
            contact_id=contact_id,
            tenant_id=tenant_id,
            bot_version_id=bot_version.id,
            deployment_mode=deployment.mode,
            channel_type=deployment.channel_type,
            inbound_message_id=inbound_message_id,
            input_text=redact_codes(turn_raw_text),
            status=TurnStatus.PROCESSING,
            coverage_status=CoverageStatus.PARTIAL,
            started_at=started_at,
            updated_at=started_at,
        )
    )

    if deployment.customer_visible and (
        getattr(bot_version, "policy_unavailable", False)
        or getattr(bot_version, "policy_version_id", None) is None
    ):
        logger.warning(
            "Live turn failed closed because no verified published tenant policy is available tenant_id=%s conversation_id=%s",
            tenant_id,
            conversation_id,
        )
        await handoff(
            turn_id=turn_id,
            tenant_id=tenant_id,
            bot_version=bot_version,
            conversation_id=conversation_id,
            turn_raw_text=redact_codes(turn_raw_text),
            reason="policy_unavailable",
            task_summaries=[],
            deployment=deployment,
        )
        return

    try:
        await run_pipeline(
            turn_id, tenant_id, bot_version, conversation_id, contact_id, turn_raw_text,
            deployment=deployment,
            recent_messages=recent_messages,
            read_verified=read_verified,
            order_grant=order_grant,
            inbound_message_id=inbound_message_id,
        )
    except Exception as exc:
        reason = exc.reason if isinstance(exc, InvalidModelOutput) else "unexpected_error"
        logger.exception(
            "unexpected error running pipeline for turn_id=%s conversation_id=%s", turn_id, conversation_id
        )
        await emit_event(conversation_id, ProcessEventType.FAILED,
                         data={"reason": reason if isinstance(exc, InvalidModelOutput) else "system_error"})
        await conversation_state_store.update_turn(
            turn_id,
            tenant_id,
            TurnPatch(status=TurnStatus.FAILED, ended_at=now()),
        )

        try:
            await handoff(
                turn_id=turn_id,
                tenant_id=tenant_id,
                bot_version=bot_version,
                conversation_id=conversation_id,
                turn_raw_text=redact_codes(turn_raw_text),
                reason=reason,
                task_summaries=[],
                deployment=deployment,
            )
        except Exception:
            logger.exception(
                "handoff itself failed after unexpected error, turn_id=%s conversation_id=%s",
                turn_id,
                conversation_id,
            )
