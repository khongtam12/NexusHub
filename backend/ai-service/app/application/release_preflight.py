"""Fail-closed release readiness checks for customer-visible AI traffic."""

from __future__ import annotations

import asyncio
import logging
from typing import Awaitable, Callable
from uuid import UUID

from app.application import evaluation_release_gate
from app.application.knowledge import generation_registry
from app.application.ports.channel_directory import get_channel_directory
from app.config.settings import settings
from app.domain.channels import ChannelIdentity
from app.domain.deployment import DeploymentMode, DeploymentSettings
from app.infrastructure.http import knowledge_gateway
from app.infrastructure.persistence import (
    handoff_store, knowledge_generation_store, policy_store, prompt_store,
)

logger = logging.getLogger(__name__)


async def _safe(check: Callable[[], Awaitable[dict[str, object]]], code: str, title: str, action_tab: str) -> dict[str, object]:
    try:
        return await check()
    except Exception:
        logger.exception("release readiness gate failed code=%s", code)
        return {
            "code": code,
            "title": title,
            "passed": False,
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
    bot_version_id: UUID,
    proposed_deployment: DeploymentSettings | None = None,
) -> dict[str, object]:
    async def knowledge() -> dict[str, object]:
        generation, contents = await asyncio.gather(
            knowledge_generation_store.get_active(tenant_id, settings.embedding_profile_id),
            knowledge_gateway.list_contents(str(tenant_id)),
        )
        if generation is not None:
            generation = await generation_registry.enrich_active_source_snapshots(generation)
        source_count = len(generation.source_snapshots) if generation else 0
        expected_sources = {
            str(content["id"]): str(content.get("updatedAt") or content.get("publishedAt") or "")
            for content in contents
            if content.get("id")
            and content.get("status") == "PUBLISHED"
            and (bool(content.get("finEnabled")) or bool(content.get("copilotEnabled")))
        }
        indexed_sources = (
            {
                snapshot.source_content_id: snapshot.source_version
                for snapshot in generation.source_snapshots.values()
                if snapshot.source_content_id
            }
            if generation
            else {}
        )
        missing_source_ids = sorted(set(expected_sources) - set(indexed_sources))
        unexpected_source_ids = sorted(set(indexed_sources) - set(expected_sources))
        stale_source_ids = sorted(
            source_id
            for source_id, source_version in expected_sources.items()
            if source_id in indexed_sources and indexed_sources[source_id] != source_version
        )
        freshness_verified = not (
            missing_source_ids or unexpected_source_ids or stale_source_ids
        )
        passed = generation is not None and source_count > 0 and freshness_verified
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
                "generationId": str(generation.id) if generation else None,
                "sourceCount": source_count,
                "expectedSourceCount": len(expected_sources),
                "freshnessVerified": freshness_verified,
                "missingSourceIds": missing_source_ids,
                "unexpectedSourceIds": unexpected_source_ids,
                "staleSourceIds": stale_source_ids,
                "activatedAt": generation.activated_at if generation else None,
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
        return {
            "code": "EVALUATION_PASSED",
            "title": "Evaluation suite passed",
            "passed": passed,
            "detail": (
                f'{result["last_run_passed"]}/{result["last_run_total"]} approved cases passed the latest run.'
                if result["last_run_total"] else "Approve Golden Cases and run the evaluation suite."
            ),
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
        _safe(knowledge, "KNOWLEDGE_SYNCED", "Knowledge is ready", "knowledge"),
        _safe(prompt, "PROMPT_PUBLISHED", "Instructions are published", "instructions"),
        _safe(policy, "POLICY_PUBLISHED", "Policies are published", "policies"),
        _safe(evaluation, "EVALUATION_PASSED", "Evaluation suite passed", "test"),
        _safe(handoff, "HANDOFF_AVAILABLE", "Human handoff is available", "handoff"),
    )
    return {"ready": all(bool(gate["passed"]) for gate in gates), "gates": gates}
