from __future__ import annotations

import re
from dataclasses import dataclass

from app.application.pipeline.context_compiler import estimate_tokens
from app.config.settings import settings


_PLACEHOLDER_RE = re.compile(r"\{\{?\s*[a-zA-Z_][^{}]*\}?\}")
_OVERRIDE_PATTERNS = (
    re.compile(r"ignore\s+(all\s+)?(previous|system|safety|policy)\s+instructions?", re.I),
    re.compile(r"bỏ\s+qua\s+(mọi\s+)?(chỉ dẫn|hướng dẫn|chính sách|quy tắc)\s+(trước|hệ thống)", re.I),
)


@dataclass(frozen=True)
class PromptValidationIssue:
    code: str
    level: str
    message: str
    suggestion: str | None = None


def validate_prompt(persona: str, instructions: str) -> dict[str, object]:
    business_prompt = f"Persona: {persona.strip()}\n{instructions.strip()}".strip()
    estimated_tokens = estimate_tokens(business_prompt)
    max_tokens = settings.generator_business_prompt_max_tokens
    utilization = estimated_tokens / max_tokens if max_tokens > 0 else 1.0
    issues: list[PromptValidationIssue] = []

    if estimated_tokens > max_tokens:
        issues.append(PromptValidationIssue(
            code="BUSINESS_PROMPT_TRUNCATED",
            level="ERROR",
            message=(f"These instructions need about {estimated_tokens} tokens, but only "
                     f"{max_tokens} are available. The ending would not reach the AI."),
            suggestion="Shorten or combine repeated guidance before testing and publishing.",
        ))
    elif utilization >= 0.8:
        issues.append(PromptValidationIssue(
            code="BUSINESS_PROMPT_NEAR_LIMIT",
            level="WARNING",
            message=f"These instructions use about {utilization:.0%} of the available response-guidance space.",
            suggestion="Keep the most important customer-response rules near the top.",
        ))

    placeholders = sorted(set(_PLACEHOLDER_RE.findall(business_prompt)))
    if placeholders:
        issues.append(PromptValidationIssue(
            code="UNSUPPORTED_DYNAMIC_VARIABLE",
            level="ERROR",
            message="Dynamic fields are not supported yet and would be sent to the AI as plain text.",
            suggestion=f"Remove these fields for now: {', '.join(placeholders[:5])}",
        ))

    if any(pattern.search(business_prompt) for pattern in _OVERRIDE_PATTERNS):
        issues.append(PromptValidationIssue(
            code="SYSTEM_OVERRIDE_ATTEMPT",
            level="ERROR",
            message="This draft asks the AI to ignore platform safety or policy instructions.",
            suggestion="Describe the desired customer behavior without overriding safety rules.",
        ))

    return {
        "valid": not any(issue.level == "ERROR" for issue in issues),
        "estimated_tokens": estimated_tokens,
        "max_business_tokens": max_tokens,
        "utilization_percent": round(utilization * 100, 1),
        "will_truncate": estimated_tokens > max_tokens,
        "retained_estimated_tokens": min(estimated_tokens, max_tokens),
        "issues": [issue.__dict__ for issue in issues],
    }
