



from __future__ import annotations

import json
import unicodedata

from app.domain.policy import PolicyRule, PolicyStage

from app.domain.pipeline.contracts import (
    PolicyAction,
    PolicyCheckOutput,
    PolicyCheckPostInput,
    PolicyCheckPreInput,
    RoutedTask,
)


def _normalise(value: str) -> str:
    return " ".join(unicodedata.normalize("NFKC", value).casefold().split())


def _matching_rule(
    stage: PolicyStage, text: str, rules: list[PolicyRule]
) -> tuple[PolicyAction, str, str] | None:

    candidates: list[tuple[int, int, PolicyAction, str, list[tuple[str, str]]]] = []
    for position, rule in enumerate(rules):
        if not rule.enabled or rule.stage != stage:
            continue
        action = PolicyAction(rule.action.value)
        phrase_pairs = [
            (phrase, normalised_phrase)
            for phrase in rule.phrases
            if (normalised_phrase := _normalise(phrase))
        ]
        candidates.append((-rule.priority, position, action, rule.code, phrase_pairs))

    normalised_text = _normalise(text)
    for _, _, action, code, phrase_pairs in sorted(candidates):
        for original_phrase, normalised_phrase in phrase_pairs:
            if normalised_phrase in normalised_text:
                return action, code, original_phrase
    return None


def simulate(stage: PolicyStage, text: str, rules: list[PolicyRule]) -> dict[str, object]:
    """Explain the deterministic decision without invoking an LLM."""
    normalised_text = _normalise(text)
    candidates = sorted(
        (rule for rule in rules if rule.enabled and rule.stage is stage),
        key=lambda rule: -rule.priority,
    )
    for rule in candidates:
        for phrase in rule.phrases:
            if _normalise(phrase) in normalised_text:
                return {
                    "matched": True,
                    "action": rule.action.value,
                    "matched_rule_code": rule.code,
                    "matched_phrase": phrase,
                    "evaluated_rule_count": len(candidates),
                    "explanation": (
                        f"Rule '{rule.code}' matched phrase '{phrase}' at {stage.value} stage."
                    ),
                }
    return {
        "matched": False,
        "action": PolicyAction.ALLOW.value,
        "matched_rule_code": None,
        "matched_phrase": None,
        "evaluated_rule_count": len(candidates),
        "explanation": f"No enabled {stage.value} rule matched the supplied text.",
    }


def _pre_policy_text(task: RoutedTask) -> str:

    params = json.dumps(task.params or {}, ensure_ascii=False, sort_keys=True, default=str)
    return "\n".join(part for part in (task.task, task.query, params) if part)


async def check_pre(data: PolicyCheckPreInput) -> PolicyCheckOutput:
    matched = _matching_rule(PolicyStage.PRE, _pre_policy_text(data.task), data.policy_rules)
    if matched is not None:
        action, code, phrase = matched
        return PolicyCheckOutput(action=action, matched_rule_code=code, matched_phrase=phrase)
    return PolicyCheckOutput(action=PolicyAction.ALLOW)


async def check_post(data: PolicyCheckPostInput) -> PolicyCheckOutput:
    matched = _matching_rule(PolicyStage.POST, data.draft_segment, data.policy_rules)
    if matched is not None:
        action, code, phrase = matched
        return PolicyCheckOutput(action=action, matched_rule_code=code, matched_phrase=phrase)
    return PolicyCheckOutput(action=PolicyAction.ALLOW)
