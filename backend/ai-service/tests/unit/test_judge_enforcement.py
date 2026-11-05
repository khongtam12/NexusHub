from datetime import datetime, timezone
from uuid import uuid4

import pytest

from app.application import golden_suite, judge_enforcement
from app.domain.evaluation.test_lab import (
    GoldenCaseEvaluation,
    GoldenCaseSeverity,
    GoldenEvaluationStatus,
    GoldenJudgeEvaluation,
    JudgeEnforcementConfig,
    JudgeEnforcementSnapshot,
    JudgeEvaluationStatus,
    JudgeGateMode,
    JudgeProfileSnapshot,
    TestLabOutcome as Outcome,
)


def _profile(fingerprint: str = "profile-v1") -> JudgeProfileSnapshot:
    return JudgeProfileSnapshot(
        provider="gemini",
        model="judge-model",
        base_url_fingerprint="base-url",
        prompt_version="judge-v1",
        prompt_hash="prompt-hash",
        pass_threshold=0.8,
        route_fingerprint=fingerprint,
    )


def _result(status: JudgeEvaluationStatus, fingerprint: str = "profile-v1"):
    return GoldenCaseEvaluation(
        golden_case_id=uuid4(),
        status=GoldenEvaluationStatus.PASSED,
        expected_behavior=Outcome.ANSWER,
        actual_behavior=Outcome.ANSWER,
        severity=GoldenCaseSeverity.QUALITY,
        behavior_matches=True,
        sources_match=True,
        media_matches=True,
        judge=GoldenJudgeEvaluation(
            status=status,
            profile=_profile(fingerprint),
            independent_from_generator=True,
        ),
    )


def test_shadow_records_would_block_without_failing_release():
    gate = golden_suite._gate(
        [_result(JudgeEvaluationStatus.FAILED)],
        final=True,
        enforcement=JudgeEnforcementSnapshot(
            mode=JudgeGateMode.SHADOW_ENFORCED,
            pinned_profile=_profile(),
        ),
    )

    assert gate.passed is True
    assert gate.judge_would_block == 1
    assert gate.judge_failed == 1


def test_enforced_judge_fails_closed_when_provider_is_unavailable():
    gate = golden_suite._gate(
        [_result(JudgeEvaluationStatus.ERROR)],
        final=True,
        enforcement=JudgeEnforcementSnapshot(
            mode=JudgeGateMode.ENFORCED,
            pinned_profile=_profile(),
        ),
    )

    assert gate.passed is False
    assert gate.judge_unavailable == 1
    assert "Independent Judge blocked release" in gate.violations[-1]


def test_enforced_judge_rejects_profile_mismatch():
    gate = golden_suite._gate(
        [_result(JudgeEvaluationStatus.PASSED, "different-profile")],
        final=True,
        enforcement=JudgeEnforcementSnapshot(
            mode=JudgeGateMode.ENFORCED,
            pinned_profile=_profile(),
        ),
    )

    assert gate.passed is False
    assert gate.judge_profile_mismatches == 1


@pytest.mark.asyncio
async def test_promote_requires_calibrated_profile(monkeypatch):
    tenant_id = uuid4()
    bot_id = uuid4()
    monkeypatch.setattr(judge_enforcement.settings, "judge_enabled", True)
    monkeypatch.setattr(
        judge_enforcement.independent_judge, "configured_profile", lambda: _profile()
    )

    async def no_config(*_args):
        return None

    async def calibration(*_args):
        return {"eligible_for_enforcement": False, "ineligibility_reasons": ["Need reviews"]}

    monkeypatch.setattr(judge_enforcement.test_lab_store, "get_judge_enforcement_config", no_config)
    monkeypatch.setattr(judge_enforcement.test_lab_store, "judge_calibration", calibration)

    with pytest.raises(judge_enforcement.JudgePromotionError, match="Need reviews"):
        await judge_enforcement.promote(
            tenant_id,
            bot_id,
            target_mode=JudgeGateMode.SHADOW_ENFORCED,
            actor="owner",
            reason="Begin shadow validation",
        )


@pytest.mark.asyncio
async def test_rollback_is_immediate_and_audited_through_store(monkeypatch):
    tenant_id = uuid4()
    bot_id = uuid4()
    config = JudgeEnforcementConfig(
        id=uuid4(), tenant_id=tenant_id, bot_version_id=bot_id,
        mode=JudgeGateMode.ENFORCED, pinned_profile=_profile(),
        shadow_started_at=datetime.now(timezone.utc), updated_by="owner",
        updated_at=datetime.now(timezone.utc), reason="Promoted",
    )
    monkeypatch.setattr(judge_enforcement.settings, "judge_enabled", True)
    monkeypatch.setattr(
        judge_enforcement.independent_judge, "configured_profile", lambda: _profile()
    )

    holder = {"config": config}

    async def get_config(*_args):
        return holder["config"]

    async def calibration(*_args):
        return {"eligible_for_enforcement": True, "ineligibility_reasons": []}

    async def no_shadow(*_args, **_kwargs):
        return []

    captured = {}

    async def transition(new_config, *, expected_mode):
        captured["config"] = new_config
        captured["expected"] = expected_mode
        holder["config"] = new_config
        return new_config

    monkeypatch.setattr(judge_enforcement.test_lab_store, "get_judge_enforcement_config", get_config)
    monkeypatch.setattr(judge_enforcement.test_lab_store, "judge_calibration", calibration)
    monkeypatch.setattr(judge_enforcement.test_lab_store, "judge_shadow_run_documents", no_shadow)
    monkeypatch.setattr(judge_enforcement.test_lab_store, "transition_judge_enforcement", transition)

    state = await judge_enforcement.rollback(
        tenant_id, bot_id, actor="owner", reason="Provider incident"
    )

    assert captured["expected"] is JudgeGateMode.ENFORCED
    assert captured["config"].mode is JudgeGateMode.ADVISORY
    assert state.effective_mode is JudgeGateMode.ADVISORY


@pytest.mark.asyncio
async def test_profile_change_keeps_enforced_snapshot_fail_closed(monkeypatch):
    tenant_id = uuid4()
    bot_id = uuid4()
    config = JudgeEnforcementConfig(
        id=uuid4(), tenant_id=tenant_id, bot_version_id=bot_id,
        mode=JudgeGateMode.ENFORCED, pinned_profile=_profile("pinned"),
        shadow_started_at=datetime.now(timezone.utc), updated_by="owner",
        updated_at=datetime.now(timezone.utc), reason="Promoted",
    )
    monkeypatch.setattr(judge_enforcement.settings, "judge_enabled", True)
    monkeypatch.setattr(
        judge_enforcement.independent_judge,
        "configured_profile",
        lambda: _profile("new-runtime-profile"),
    )

    async def get_config(*_args):
        return config

    async def calibration(*_args):
        return {"eligible_for_enforcement": False, "ineligibility_reasons": ["Profile changed"]}

    async def no_shadow(*_args, **_kwargs):
        return []

    monkeypatch.setattr(judge_enforcement.test_lab_store, "get_judge_enforcement_config", get_config)
    monkeypatch.setattr(judge_enforcement.test_lab_store, "judge_calibration", calibration)
    monkeypatch.setattr(judge_enforcement.test_lab_store, "judge_shadow_run_documents", no_shadow)

    captured = await judge_enforcement.snapshot(tenant_id, bot_id)

    assert captured.mode is JudgeGateMode.ENFORCED
    assert captured.pinned_profile.route_fingerprint == "pinned"
