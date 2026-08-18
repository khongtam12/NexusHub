"""api-contract-v0.1.md §4.8 — Thang leo (Orchestrator concern, not its own
service). Fixed order, each rung a fallback of the one above:
RETRY_REFORMULATE(<=2, track=info only) -> HEDGE -> CLARIFY(<=2 turns, only
when a slot is missing) -> PARTIAL -> HANDOFF.

On HANDOFF: package per §8.3 and send via §3.5 (direction=INTERNAL); also
call §3.3 to move the conversation to PENDING_AGENT, but only when LIVE.
"""

from app.schemas.pipeline_io import GateResult, LadderAction


async def next_rung(gate_result: GateResult, current_rung: LadderAction | None) -> LadderAction:
    raise NotImplementedError
