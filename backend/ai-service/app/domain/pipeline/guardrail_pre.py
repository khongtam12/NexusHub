

from __future__ import annotations

import re

from app.domain.pipeline._shared import detect_injection_patterns
from app.domain.pipeline.contracts import GuardrailPreInput, GuardrailPreOutput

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
