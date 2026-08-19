"""api-contract-v0.1.md §4.1 — Guardrail Pre.

Gate: not passed -> skip Router, go straight to escalation (§4.8) with
blocked_reason.

Scope for v0.1 (build-plan-v0.1.md task 1.5): regex/keyword PII + injection
detection, no model call. PII does not block the turn — it is redacted
in-place and flagged (design-criteria.md §G: "redaction trước khi gửi sang
LLM provider"); an injection attempt in the end-user's own message does
block, since a validated message is the only thing allowed to spawn a task
(§0.7). `rate_limit_counters` is part of the contract shape but not enforced
here — no threshold values are passed into this input (those live in
BotVersion.runtime_limits); rate limiting is wired in once the Orchestrator
(Phase 4) threads runtime_limits through.
"""

from __future__ import annotations

import re

from app.pipeline._shared import detect_injection_patterns
from app.schemas.pipeline_io import GuardrailPreInput, GuardrailPreOutput

_PHONE_RE = re.compile(r"(?<!\d)(?:\+84|0)\d{9,10}(?!\d)")
_EMAIL_RE = re.compile(r"[\w.+-]+@[\w-]+\.[\w.-]+")


def _redact_pii(text: str) -> tuple[str, list[str]]:
    flags: list[str] = []
    redacted = text
    if _PHONE_RE.search(redacted):
        flags.append("PHONE")
        redacted = _PHONE_RE.sub("[PHONE]", redacted)
    if _EMAIL_RE.search(redacted):
        flags.append("EMAIL")
        redacted = _EMAIL_RE.sub("[EMAIL]", redacted)
    return redacted, flags


async def run(data: GuardrailPreInput) -> GuardrailPreOutput:
    redacted_text, pii_flags = _redact_pii(data.turn_raw_text)
    injection_flags = detect_injection_patterns(data.turn_raw_text)

    passed = not injection_flags
    blocked_reason = "injection_detected" if injection_flags else None

    return GuardrailPreOutput(
        passed=passed,
        blocked_reason=blocked_reason,
        redacted_text=redacted_text,
        pii_flags=pii_flags,
        injection_flags=injection_flags,
    )
