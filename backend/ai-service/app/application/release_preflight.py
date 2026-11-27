"""Fail-closed release readiness checks for customer-visible AI traffic."""

from __future__ import annotations

import asyncio
import logging
from typing import Awaitable, Callable
from uuid import UUID

from app.application import evaluation_release_gate
from app.application.knowledge import generation_registry, reconciliation
from app.application.ports.channel_directory import get_channel_directory
from app.config.settings import settings
from app.domain.channels import ChannelIdentity
from app.domain.deployment import DeploymentMode, DeploymentSettings
from app.infrastructure.http import knowledge_gateway
from app.infrastructure.persistence import (
    handoff_store, knowledge_generation_store, policy_store, prompt_store,
)

logger = logging.getLogger(__name__)


async def _safe(
    check: Callable[[], Awaitable[dict[str, object]]],
    code: str,
    title: str,
    action_tab: str,
    *,
    blocking: bool = True,
) -> dict[str, object]:
    try:
        result = await check()
        result.setdefault("blocking", blocking)
        return result
    except Exception:
        logger.exception("release readiness gate failed code=%s", code)
        return {
            "code": code,
            "title": title,
            "passed": False,
            "blocking": blocking,
            "detail": "Readiness could not be verified. Try again after the dependent service recovers.",
            "action_tab": action_tab,
            "evidence": {},
        }


def _effective_mode(deployment: DeploymentSettings, channel: ChannelIdentity) -> DeploymentMode:
    if deployment.mode is DeploymentMode.OFF:
        return DeploymentMode.OFF
    if channel.id in deployment.channel_modes:
        return deployment.channel_modes[channel.id]
    return deployment.channel_type_modes.get(channel.channel_type, deployment.mode)


def _release_target_channels(
    channels: list[ChannelIdentity],
    proposed_deployment: DeploymentSettings | None,
) -> list[ChannelIdentity]:
    active_channels = [channel for channel in channels if channel.active]
    if proposed_deployment is None:
        return active_channels
    return [
        channel
        for channel in active_channels
        if _effective_mode(proposed_deployment, channel) is DeploymentMode.LIVE
    ]


async def status(
    tenant_id: UUID,
    bot_version_id: UUID | None = None,
    proposed_deployment: DeploymentSettings | None = None,
) -> dict[str, object]:
    async def knowledge() -> dict[str, object]:
        generation, contents = await asyncio.gather(
            knowledge_generation_store.get_active(tenant_id, settings.embedding_profile_id),
            knowledge_gateway.list_contents(str(tenant_id)),
        )
        if generation is not None:
            generation = await generation_registry.enrich_active_source_snapshots(generation)
        inspection = reconciliation.inspect_sources(contents, generation)
        source_count = inspection.active_source_count
        passed = generation is not None and source_count > 0 and inspection.ready
        if passed:
            detail = f"The active knowledge version is current for {source_count} source(s)."
        elif generation is None or source_count == 0:
            detail = "Publish and index at least one source for Fin AI."
        else:
            detail = "Knowledge changed after the active AI index was built. Resync knowledge before going live."
        return {
            "code": "KNOWLEDGE_SYNCED",
            "title": "Knowledge is ready",
            "passed": passed,
            "detail": detail,
            "action_tab": "knowledge",
            "evidence": {
                **inspection.evidence(),
            },
        }

    async def prompt() -> dict[str, object]:
        published = await prompt_store.published(tenant_id, bot_version_id)
        passed = bool(published and published.instructions.strip())
        return {
            "code": "PROMPT_PUBLISHED",
            "title": "Instructions are published",
            "passed": passed,
            "detail": (
                f"Prompt version {published.version} is locked for runtime use."
                if passed else "Publish a system instruction version before going live."
            ),
            "action_tab": "instructions",
            "evidence": {
                "promptVersionId": str(published.id) if published else None,
                "version": published.version if published else None,
                "publishedAt": published.published_at if published else None,
            },
        }

    async def evaluation() -> dict[str, object]:
        result = await evaluation_release_gate.status(tenant_id, bot_version_id)
        passed = bool(result["release_ready"])
        total = int(result.get("last_run_total") or 0)
        passed_count = int(result.get("last_run_passed") or 0)
        if total:
            snapshot_changes = result.get("snapshot_changes") or []
            if passed:
                detail = f"{passed_count}/{total} saved questions passed the latest check."
            elif passed_count == total and snapshot_changes:
                detail = f"{passed_count}/{total} saved questions passed. Optional: re-run to match your latest setup."
            elif passed_count == total:
                detail = f"{passed_count}/{total} saved questions passed (optional check)."
            else:
                detail = f"{passed_count}/{total} saved questions passed the latest check (optional)."
        else:
            detail = "Optional: save sample customer questions and test replies anytime."
        return {
            "code": "EVALUATION_PASSED",
            "title": "Sample reply check",
            "passed": passed,
            "blocking": False,
            "detail": detail,
            "action_tab": "test",
            "evidence": result,
        }

    async def policy() -> dict[str, object]:
        published = await policy_store.published(tenant_id, bot_version_id)
        enabled_rules = [rule for rule in published.rules if rule.enabled] if published else []
        passed = published is not None
        return {
            "code": "POLICY_PUBLISHED",
            "title": "Policies are published",
            "passed": passed,
            "detail": (
                f"Policy version {published.version} is active with {len(enabled_rules)} enabled rule(s)."
                if passed else "Publish a policy version before going live."
            ),
            "action_tab": "policies",
            "evidence": {
                "policyVersionId": str(published.id) if published else None,
                "version": published.version if published else None,
                "enabledRuleCount": len(enabled_rules),
            },
        }

    async def handoff() -> dict[str, object]:
        directory = get_channel_directory()
        configured, channels = await asyncio.gather(
            handoff_store.get(tenant_id, bot_version_id),
            directory.list_channels(tenant_id),
        )
        active_channels = [channel for channel in channels if channel.active]
        target_channels = _release_target_channels(channels, proposed_deployment)
        routed_channels = [channel for channel in target_channels if channel.target_inbox_id]
        unrouted_channels = [channel for channel in target_channels if not channel.target_inbox_id]
        customer_notice_ready = (
            configured.customer_message_enabled and bool(configured.customer_message.strip())
        )
        passed = (
            configured.configured
            and bool(target_channels)
            and not unrouted_channels
            and customer_notice_ready
        )
        return {
            "code": "HANDOFF_AVAILABLE",
            "title": "Human handoff is available",
            "passed": passed,
            "detail": (
                f"Inbox routing and customer notice are ready for all {len(target_channels)} target channel(s)."
                if passed
                else "Save Handoff Rules and connect every channel being released to a team inbox."
            ),
            "action_tab": "handoff",
            "evidence": {
                "configured": configured.configured,
                "activeChannelCount": len(active_channels),
                "targetChannelCount": len(target_channels),
                "targetChannelIds": [channel.id for channel in target_channels],
                "routedChannelCount": len(routed_channels),
                "unroutedChannelIds": [channel.id for channel in unrouted_channels],
                "customerNoticeReady": customer_notice_ready,
                "preDeliveryOwnershipCheck": True,
            },
        }

    gates = await asyncio.gather(
        _safe(knowledge, "KNOWLEDGE_SYNCED", "Knowledge is ready", "knowledge", blocking=True),
        _safe(prompt, "PROMPT_PUBLISHED", "Instructions are published", "instructions", blocking=True),
        _safe(policy, "POLICY_PUBLISHED", "Policies are published", "policies", blocking=True),
        _safe(evaluation, "EVALUATION_PASSED", "Sample reply check", "test", blocking=False),
        _safe(handoff, "HANDOFF_AVAILABLE", "Human handoff is available", "handoff", blocking=True),
    )
    return {
        "ready": all(bool(gate["passed"]) for gate in gates if gate.get("blocking", True)),
        "gates": gates,
    }
