

from __future__ import annotations

import asyncio
import logging
from uuid import NAMESPACE_URL, UUID, uuid5

from pydantic import BaseModel

from app.domain.policy import PolicyRule
from app.infrastructure.persistence import policy_store, prompt_store
from seed_data.demo_bot_version import (
    DEMO_POLICY_RULES,
    DEMO_RUNTIME_LIMITS,
)

logger = logging.getLogger(__name__)


class RuntimeLimits(BaseModel):
    max_retrieval_reformulate: int
    max_clarification_turns: int
    confirm_ttl_seconds: int
    max_tool_retry: int
    turn_timeout_seconds: int
    rate_limit_per_enduser_hour: int
    rate_limit_per_tenant_hour: int


class RuntimeConfigSnapshot(BaseModel):
    engine_version: str
    model_profile_id: str
    embedding_profile_id: str
    core_system_prompt_version: str
    prompt_version_id: UUID | None = None
    policy_version_id: UUID | None = None


class BotVersionConfig(BaseModel):
    id: UUID
    tenant_id: UUID
    runtime_limits: RuntimeLimits
    policy_rules: list[PolicyRule]
    policy_version_id: UUID | None = None
    policy_unavailable: bool = False
    prompt_persona: str | None = None
    prompt_instructions: str | None = None
    prompt_version_id: UUID | None = None
    runtime_snapshot: RuntimeConfigSnapshot | None = None


ENGINE_VERSION = "1.0.0"
_LAST_VERIFIED_POLICY: dict[UUID, tuple[UUID, list[PolicyRule]]] = {}


def remember_verified_policy(tenant_id: UUID, policy_version_id: UUID, rules: list[PolicyRule]) -> None:
    """Update the in-memory last-known-good published policy for transient Mongo outage fallback."""
    _LAST_VERIFIED_POLICY[tenant_id] = (policy_version_id, list(rules))


def _build_runtime_snapshot(
    *,
    prompt_version_id: UUID | None,
    policy_version_id: UUID | None,
) -> RuntimeConfigSnapshot | None:
    try:
        from app.application.pipeline.context_compiler import CORE_SYSTEM_PROMPT_VERSION
        from app.infrastructure.llm.routing import EMBEDDING_PROFILE, ROLE_ROUTES
        from app.infrastructure.llm.types import Role

        generator_route = ROLE_ROUTES[Role.GENERATOR][0]
        return RuntimeConfigSnapshot(
            engine_version=ENGINE_VERSION,
            model_profile_id=f"{generator_route.provider.value}:{generator_route.model}",
            embedding_profile_id=EMBEDDING_PROFILE.profile_id,
            core_system_prompt_version=CORE_SYSTEM_PROMPT_VERSION,
            prompt_version_id=prompt_version_id,
            policy_version_id=policy_version_id,
        )
    except Exception:
        return None

def default_bot_version_id(tenant_id: UUID) -> UUID:
    """Return a deterministic bot identifier unique to the tenant."""
    return uuid5(NAMESPACE_URL, f"nexushub:fin-ai:{tenant_id}:version:1")


async def get_active_bot_version(tenant_id: UUID) -> BotVersionConfig:
    bot_version_id = default_bot_version_id(tenant_id)

    policy_rules = DEMO_POLICY_RULES
    policy_version_id = None
    policy_unavailable = False
    try:
        policy_version, prompt_version = await asyncio.gather(
            policy_store.published(tenant_id, bot_version_id),
            prompt_store.published(tenant_id, bot_version_id),
        )
    except Exception:
        logger.exception("cannot load published policy/prompt tenant_id=%s", tenant_id)
        cached_policy = _LAST_VERIFIED_POLICY.get(tenant_id)
        if cached_policy is not None:
            policy_version_id, policy_rules = cached_policy
        else:
            policy_unavailable = True
        policy_version = None
        prompt_version = None
    if policy_version is not None:
        policy_rules = policy_version.rules
        policy_version_id = policy_version.id
        _LAST_VERIFIED_POLICY[tenant_id] = (policy_version.id, list(policy_version.rules))

    prompt_version_id = prompt_version.id if prompt_version else None
    return BotVersionConfig(
        id=bot_version_id,
        tenant_id=tenant_id,
        runtime_limits=RuntimeLimits(**DEMO_RUNTIME_LIMITS),
        policy_rules=policy_rules,
        policy_version_id=policy_version_id,
        policy_unavailable=policy_unavailable,
        prompt_persona=prompt_version.persona if prompt_version else None,
        prompt_instructions=prompt_version.instructions if prompt_version else None,
        prompt_version_id=prompt_version_id,
        runtime_snapshot=_build_runtime_snapshot(
            prompt_version_id=prompt_version_id,
            policy_version_id=policy_version_id,
        ),
    )
