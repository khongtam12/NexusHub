"""Reconcile conversation ownership with the effective Fin AI deployment mode."""

from __future__ import annotations

import logging

import httpx

from app.domain.deployment import DeploymentMode
from app.infrastructure.http import platform_gateway

logger = logging.getLogger(__name__)

_HUMAN_RUNTIME_STATUSES = {"PENDING_AGENT", "AGENT_HANDLED"}


async def ensure_mode_ownership(
    conversation_id: str,
    conversation: dict,
    mode: DeploymentMode,
) -> bool:
    status = str(conversation.get("status") or "").upper()
    assigned_agent_id = str(conversation.get("assignedAgentId") or "").strip()

    if mode is DeploymentMode.OFF:
        if status == "BOT_HANDLED":
            await _transition(
                conversation_id,
                to_status="PENDING_AGENT",
                trigger="AGENT_RETURN_TO_QUEUE",
                reason="Fin AI is disabled for this channel",
            )
        return False

    if mode is DeploymentMode.LIVE:
        if assigned_agent_id or conversation.get("awaitingHumanHandoff") is True:
            return False
        if status == "BOT_HANDLED":
            return True
        if status == "PENDING_AGENT":
            return await _transition(
                conversation_id,
                to_status="BOT_HANDLED",
                trigger="CUSTOMER_NEW_MESSAGE",
                reason="Fin AI LIVE mode accepted the inbound customer turn",
            )
        return False

    if status == "BOT_HANDLED":
        transitioned = await _transition(
            conversation_id,
            to_status="PENDING_AGENT",
            trigger="AGENT_RETURN_TO_QUEUE",
            reason="Fin AI SHADOW mode keeps the conversation on the human path",
        )
        return transitioned
    return status in _HUMAN_RUNTIME_STATUSES


async def _transition(
    conversation_id: str,
    *,
    to_status: str,
    trigger: str,
    reason: str,
) -> bool:
    try:
        await platform_gateway.update_conversation_status(
            conversation_id,
            {"toStatus": to_status, "trigger": trigger, "reason": reason},
        )
        return True
    except httpx.HTTPError:
        logger.warning(
            "conversation ownership transition failed conversation_id=%s to_status=%s",
            conversation_id,
            to_status,
            exc_info=True,
        )
        return False
