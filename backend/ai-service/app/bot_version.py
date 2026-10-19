

from __future__ import annotations

from enum import Enum
import asyncio
import logging
from uuid import UUID

from pydantic import BaseModel

from app.domain.models.entities import VisibilityMode
from app.infrastructure.persistence import policy_store, prompt_store
from seed_data.demo_bot_version import (
    DEMO_BOT_VERSION_ID,
    DEMO_POLICY_RULES,
    DEMO_ROLLOUT_STAGE,
    DEMO_RUNTIME_LIMITS,
)
from seed_data.demo_tenant import DEMO_TENANT_ID

logger = logging.getLogger(__name__)


class RolloutStage(str, Enum):
    SHADOW = "SHADOW"
    LIMITED = "LIMITED"
    EXPANDED = "EXPANDED"
    FULL = "FULL"



_ROLLOUT_STAGE_TO_VISIBILITY_MODE: dict[RolloutStage, VisibilityMode] = {
    RolloutStage.SHADOW: VisibilityMode.SHADOW,
    RolloutStage.LIMITED: VisibilityMode.LIVE,
    RolloutStage.EXPANDED: VisibilityMode.LIVE,
    RolloutStage.FULL: VisibilityMode.LIVE,
}


def visibility_mode_for(stage: RolloutStage) -> VisibilityMode:
    return _ROLLOUT_STAGE_TO_VISIBILITY_MODE[stage]


class RuntimeLimits(BaseModel):
    max_retrieval_reformulate: int
    max_clarification_turns: int
    confirm_ttl_seconds: int
    max_tool_retry: int
    turn_timeout_seconds: int
    rate_limit_per_enduser_hour: int
    rate_limit_per_tenant_hour: int


class BotVersionConfig(BaseModel):
    id: UUID
    tenant_id: UUID
    rollout_stage: RolloutStage
    runtime_limits: RuntimeLimits
    policy_rules: list[dict]
    policy_version_id: UUID | None = None
    prompt_persona: str | None = None
    prompt_instructions: str | None = None
    prompt_version_id: UUID | None = None

    @property
    def visibility_mode(self) -> VisibilityMode:
        return visibility_mode_for(self.rollout_stage)


async def get_active_bot_version(tenant_id: UUID) -> BotVersionConfig:
  

    policy_rules = DEMO_POLICY_RULES
    policy_version_id = None
    try:
        policy_version, prompt_version = await asyncio.gather(
            policy_store.published(tenant_id, DEMO_BOT_VERSION_ID),
            prompt_store.published(tenant_id, DEMO_BOT_VERSION_ID),
        )
    except Exception:
        # Config storage must not turn a transient Mongo outage into a chat outage.
        logger.exception("cannot load published policy; using demo fallback tenant_id=%s", tenant_id)
        policy_version = None
        prompt_version = None
    if policy_version is not None:
        policy_rules = policy_version.rules
        policy_version_id = policy_version.id

    return BotVersionConfig(
        id=DEMO_BOT_VERSION_ID,
        tenant_id=tenant_id,
        rollout_stage=RolloutStage(DEMO_ROLLOUT_STAGE),
        runtime_limits=RuntimeLimits(**DEMO_RUNTIME_LIMITS),
        policy_rules=policy_rules,
        policy_version_id=policy_version_id,
        prompt_persona=prompt_version.persona if prompt_version else None,
        prompt_instructions=prompt_version.instructions if prompt_version else None,
        prompt_version_id=prompt_version.id if prompt_version else None,
    )
