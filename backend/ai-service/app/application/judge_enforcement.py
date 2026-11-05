"""Owner-controlled promotion of the independent Judge into release gates."""

from __future__ import annotations

from datetime import datetime, timezone
from uuid import UUID, uuid4

from app.application import independent_judge
from app.config.settings import settings
from app.domain.evaluation.test_lab import (
    JudgeEnforcementConfig,
    JudgeEnforcementReadiness,
    JudgeGateMode,
    JudgeShadowEvidence,
)
from app.infrastructure.persistence import test_lab_store


class JudgePromotionError(RuntimeError):
    pass


def _now() -> datetime:
    return datetime.now(timezone.utc)


def _profile_matches(config: JudgeEnforcementConfig | None) -> bool:
    if config is None or config.pinned_profile is None:
        return True
    return (
        config.pinned_profile.route_fingerprint
        == independent_judge.configured_profile().route_fingerprint
    )


async def _shadow_evidence(
    tenant_id: UUID,
    bot_version_id: UUID,
    config: JudgeEnforcementConfig | None,
) -> JudgeShadowEvidence:
    evidence = JudgeShadowEvidence(
        minimum_runs=settings.judge_shadow_min_runs,
        maximum_provider_error_rate=settings.judge_shadow_max_provider_error_rate,
    )
    if config is None or config.shadow_started_at is None:
        return evidence
    rows = await test_lab_store.judge_shadow_run_documents(
        tenant_id, bot_version_id, since=config.shadow_started_at,
    )
    evaluated = sum(int((row.get("gate") or {}).get("judge_evaluated", 0)) for row in rows)
    unavailable = sum(int((row.get("gate") or {}).get("judge_unavailable", 0)) for row in rows)
    mismatches = sum(
        int((row.get("gate") or {}).get("judge_profile_mismatches", 0)) for row in rows
    )
    return JudgeShadowEvidence(
        completed_runs=len(rows),
        evaluated_cases=evaluated,
        would_block_cases=sum(
            int((row.get("gate") or {}).get("judge_would_block", 0)) for row in rows
        ),
        unavailable_cases=unavailable,
        profile_mismatch_cases=mismatches,
        provider_error_rate=(unavailable / evaluated if evaluated else 0.0),
        minimum_runs=settings.judge_shadow_min_runs,
        maximum_provider_error_rate=settings.judge_shadow_max_provider_error_rate,
    )


async def readiness(tenant_id: UUID, bot_version_id: UUID) -> JudgeEnforcementReadiness:
    config = await test_lab_store.get_judge_enforcement_config(tenant_id, bot_version_id)
    current_profile = independent_judge.configured_profile()
    calibration = await test_lab_store.judge_calibration(
        tenant_id, bot_version_id, current_profile.route_fingerprint,
    )
    evidence = await _shadow_evidence(tenant_id, bot_version_id, config)
    profile_matches = _profile_matches(config)
    reasons: list[str] = []
    if not settings.judge_enabled:
        reasons.append("Independent Judge is disabled")
    if not calibration.get("eligible_for_enforcement", False):
        reasons.extend(calibration.get("ineligibility_reasons", []))
    if not profile_matches:
        reasons.append("The active Judge route does not match the pinned calibrated profile")

    can_start_shadow = not reasons
    shadow_reasons: list[str] = []
    if evidence.completed_runs < evidence.minimum_runs:
        shadow_reasons.append(
            f"Complete at least {evidence.minimum_runs} Shadow evaluation runs"
        )
    if evidence.evaluated_cases == 0:
        shadow_reasons.append("Shadow runs must contain at least one Judge evaluation")
    if evidence.provider_error_rate > evidence.maximum_provider_error_rate:
        shadow_reasons.append(
            "Judge provider error rate exceeds "
            f"{evidence.maximum_provider_error_rate:.0%}"
        )
    if evidence.profile_mismatch_cases:
        shadow_reasons.append("Shadow evidence contains a Judge profile mismatch")

    can_enforce = (
        config is not None
        and config.mode is JudgeGateMode.SHADOW_ENFORCED
        and can_start_shadow
        and not shadow_reasons
    )
    if config and config.mode is JudgeGateMode.SHADOW_ENFORCED:
        reasons.extend(shadow_reasons)
    # Never silently downgrade an enforced control when the runtime route changes.
    # The pinned-profile mismatch must remain visible to the suite gate, where
    # ENFORCED mode fails closed and SHADOW mode records would-block evidence.
    effective_mode = config.mode if config else JudgeGateMode.ADVISORY
    return JudgeEnforcementReadiness(
        config=config,
        effective_mode=effective_mode,
        current_profile=current_profile,
        profile_matches=profile_matches,
        calibration_eligible=bool(calibration.get("eligible_for_enforcement", False)),
        shadow_evidence=evidence,
        can_start_shadow=can_start_shadow,
        can_enforce=can_enforce,
        reasons=list(dict.fromkeys(reasons)),
    )


async def snapshot(tenant_id: UUID, bot_version_id: UUID):
    state = await readiness(tenant_id, bot_version_id)
    if state.config is None:
        from app.domain.evaluation.test_lab import JudgeEnforcementSnapshot
        return JudgeEnforcementSnapshot()
    return state.config.snapshot()


async def promote(
    tenant_id: UUID,
    bot_version_id: UUID,
    *,
    target_mode: JudgeGateMode,
    actor: str,
    reason: str,
) -> JudgeEnforcementReadiness:
    if target_mode not in {JudgeGateMode.SHADOW_ENFORCED, JudgeGateMode.ENFORCED}:
        raise JudgePromotionError("Promotion target must be SHADOW_ENFORCED or ENFORCED")
    state = await readiness(tenant_id, bot_version_id)
    current_mode = state.config.mode if state.config else JudgeGateMode.ADVISORY
    if target_mode is JudgeGateMode.SHADOW_ENFORCED:
        if current_mode is not JudgeGateMode.ADVISORY:
            raise JudgePromotionError("Judge can enter Shadow only from Advisory mode")
        if not state.can_start_shadow:
            raise JudgePromotionError("Judge calibration is not ready: " + "; ".join(state.reasons))
        shadow_started_at = _now()
    else:
        if current_mode is not JudgeGateMode.SHADOW_ENFORCED:
            raise JudgePromotionError("Judge can be enforced only after Shadow mode")
        if not state.can_enforce:
            raise JudgePromotionError("Shadow evidence is not ready: " + "; ".join(state.reasons))
        shadow_started_at = state.config.shadow_started_at if state.config else None

    now = _now()
    config = JudgeEnforcementConfig(
        id=state.config.id if state.config else uuid4(),
        tenant_id=tenant_id,
        bot_version_id=bot_version_id,
        mode=target_mode,
        pinned_profile=state.current_profile,
        shadow_started_at=shadow_started_at,
        updated_by=actor,
        updated_at=now,
        reason=reason,
    )
    saved = await test_lab_store.transition_judge_enforcement(
        config, expected_mode=current_mode,
    )
    if saved is None:
        raise JudgePromotionError("Judge mode changed concurrently; refresh and try again")
    return await readiness(tenant_id, bot_version_id)


async def rollback(
    tenant_id: UUID,
    bot_version_id: UUID,
    *,
    actor: str,
    reason: str,
) -> JudgeEnforcementReadiness:
    state = await readiness(tenant_id, bot_version_id)
    current_mode = state.config.mode if state.config else JudgeGateMode.ADVISORY
    if current_mode is JudgeGateMode.ADVISORY:
        raise JudgePromotionError("Judge is already in Advisory mode")
    now = _now()
    config = JudgeEnforcementConfig(
        id=state.config.id,
        tenant_id=tenant_id,
        bot_version_id=bot_version_id,
        mode=JudgeGateMode.ADVISORY,
        pinned_profile=None,
        shadow_started_at=None,
        updated_by=actor,
        updated_at=now,
        reason=reason,
    )
    saved = await test_lab_store.transition_judge_enforcement(
        config, expected_mode=current_mode,
    )
    if saved is None:
        raise JudgePromotionError("Judge mode changed concurrently; refresh and try again")
    return await readiness(tenant_id, bot_version_id)
