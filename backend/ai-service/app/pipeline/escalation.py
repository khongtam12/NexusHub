"""api-contract-v0.1.md §4.8 — Thang leo (Orchestrator concern, not its own
service). Fixed order, each rung a fallback of the one above:
RETRY_REFORMULATE(<=2, track=info only) -> HEDGE -> CLARIFY(<=2 turns, only
when a slot is missing) -> PARTIAL -> HANDOFF.

On HANDOFF: package per §8.3 and send via §3.5 (direction=INTERNAL); also
call §3.3 to move the conversation to PENDING_AGENT, but only when LIVE.

Signature note (extends the original stub, kept in sync with api-contract
§4.8 by this comment — see docs edit alongside build-plan task 1.3): picking
the next rung needs `track` (RETRY_REFORMULATE only applies to info) and
`clarification_count` (the <=N-turns cap, which spans multiple Turns and so
must be tracked by the caller — this function is stateless). The
`RETRY_REFORMULATE` <=2 cap does NOT need a counter here: that retry loop
runs *inside* Retrieval itself (§4.4 `max_reformulate`/`reformulate_count`),
so from the ladder's perspective it is a single rung, attempted once per
escalation walk. Whether a slot is missing comes from
`gate_result.reason == "missing_slot"` — a reason-code convention owned by
this module; Router/Retrieval set it when failing a gate for that cause.

`max_clarification_turns` (Giai đoạn A.1, code-organization-refactor-v0.1.md,
2026-08-18): design-criteria.md §4.3 lists this cap as "cấu hình được" —
per-tenant via `BotVersion.runtime_limits.max_clarification_turns`
(schema-v0.1.md §3.1.2), not a fixed constant. Caller (Orchestrator) must
read it from the active bot_version's runtime_limits and pass it in; this
function stays pure, same reasoning as `threshold` on VerifyCInput (task 3.7).
Default of 2 kept only so existing callers/tests that don't pass it yet
still match the value design-criteria.md §4.3's own default table uses.
"""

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
