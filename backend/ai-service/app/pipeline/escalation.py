

from __future__ import annotations

from app.schemas.entities import Track
from app.schemas.pipeline_io import GateResult, LadderAction

_ORDER = [
    LadderAction.RETRY_REFORMULATE,
    LadderAction.HEDGE,
    LadderAction.CLARIFY,
    LadderAction.PARTIAL,
    LadderAction.HANDOFF,
]
DEFAULT_MAX_CLARIFICATION_TURNS = 2
MISSING_SLOT_REASON = "missing_slot"


def _applicable(
    rung: LadderAction,
    track: Track,
    clarification_count: int,
    missing_slot: bool,
    max_clarification_turns: int,
) -> bool:
    if rung is LadderAction.RETRY_REFORMULATE:
        return track is Track.INFO
    if rung is LadderAction.CLARIFY:
        return missing_slot and clarification_count < max_clarification_turns
    return True  # HEDGE, PARTIAL, HANDOFF are unconditional fallbacks


async def next_rung(
    gate_result: GateResult,
    current_rung: LadderAction | None,
    track: Track,
    *,
    clarification_count: int = 0,
    max_clarification_turns: int = DEFAULT_MAX_CLARIFICATION_TURNS,
) -> LadderAction:
    missing_slot = gate_result.reason == MISSING_SLOT_REASON

    # CLARIFY is the one rung retried in place across turns (up to the
    # <=N-turns cap) rather than advanced past after a single attempt — it
    # spans multiple separate Turns, so the ladder itself must re-offer it
    # while budget remains, not just fall through once like HEDGE/PARTIAL.
    if current_rung is LadderAction.CLARIFY and _applicable(
        LadderAction.CLARIFY, track, clarification_count, missing_slot, max_clarification_turns
    ):
        return LadderAction.CLARIFY

    start = 0 if current_rung is None else _ORDER.index(current_rung) + 1
    for rung in _ORDER[start:]:
        if _applicable(rung, track, clarification_count, missing_slot, max_clarification_turns):
            return rung
    return LadderAction.HANDOFF  # unreachable: HANDOFF is always applicable and last
