"""Unit tests for the escalation ladder (app/pipeline/escalation.py).

Covers build-plan-v0.1.md task 1.3: đúng thứ tự
RETRY_REFORMULATE->HEDGE->CLARIFY->PARTIAL->HANDOFF, dừng đúng nấc theo
track (RETRY_REFORMULATE chỉ cho info).
"""

from app.pipeline.escalation import MISSING_SLOT_REASON, next_rung
from app.schemas.entities import Track
from app.schemas.pipeline_io import GateResult, LadderAction

_FAILED = GateResult(passed=False, reason="low_confidence")
_MISSING_SLOT = GateResult(passed=False, reason=MISSING_SLOT_REASON)


async def test_info_track_starts_at_retry_reformulate():
    rung = await next_rung(_FAILED, None, Track.INFO)
    assert rung is LadderAction.RETRY_REFORMULATE


async def test_read_track_skips_retry_reformulate():
    rung = await next_rung(_FAILED, None, Track.READ)
    assert rung is LadderAction.HEDGE


async def test_action_track_skips_retry_reformulate():
    rung = await next_rung(_FAILED, None, Track.ACTION)
    assert rung is LadderAction.HEDGE


async def test_after_retry_reformulate_moves_to_hedge():
    rung = await next_rung(_FAILED, LadderAction.RETRY_REFORMULATE, Track.INFO)
    assert rung is LadderAction.HEDGE


async def test_after_hedge_without_missing_slot_skips_clarify_to_partial():
    rung = await next_rung(_FAILED, LadderAction.HEDGE, Track.INFO)
    assert rung is LadderAction.PARTIAL


async def test_after_hedge_with_missing_slot_goes_to_clarify():
    rung = await next_rung(_MISSING_SLOT, LadderAction.HEDGE, Track.READ)
    assert rung is LadderAction.CLARIFY


async def test_clarify_retried_while_under_turn_budget():
    rung = await next_rung(
        _MISSING_SLOT, LadderAction.CLARIFY, Track.READ, clarification_count=1
    )
    assert rung is LadderAction.CLARIFY


async def test_clarify_exhausted_after_two_turns_moves_to_partial():
    rung = await next_rung(
        _MISSING_SLOT, LadderAction.CLARIFY, Track.READ, clarification_count=2
    )
    assert rung is LadderAction.PARTIAL


async def test_after_partial_moves_to_handoff():
    rung = await next_rung(_FAILED, LadderAction.PARTIAL, Track.INFO)
    assert rung is LadderAction.HANDOFF


async def test_max_clarification_turns_is_configurable_per_call():
    # design-criteria.md §4.3: per-tenant via BotVersion.runtime_limits,
    # not a fixed constant (code-organization-refactor-v0.1.md A.1).
    still_under_custom_budget = await next_rung(
        _MISSING_SLOT,
        LadderAction.CLARIFY,
        Track.READ,
        clarification_count=3,
        max_clarification_turns=5,
    )
    assert still_under_custom_budget is LadderAction.CLARIFY

    exhausted_at_tighter_budget = await next_rung(
        _MISSING_SLOT,
        LadderAction.CLARIFY,
        Track.READ,
        clarification_count=1,
        max_clarification_turns=1,
    )
    assert exhausted_at_tighter_budget is LadderAction.PARTIAL
