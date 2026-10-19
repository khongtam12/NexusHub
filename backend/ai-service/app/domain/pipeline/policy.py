



from __future__ import annotations

import json
import unicodedata
from typing import Any

from app.schemas.pipeline import (
    PolicyAction,
    PolicyCheckOutput,
    PolicyCheckPostInput,
    PolicyCheckPreInput,
    RoutedTask,
)


def _normalise(value: str) -> str:
    return " ".join(unicodedata.normalize("NFKC", value).casefold().split())


def _rule_stage(rule: dict[str, Any]) -> str:
    return str(rule.get("stage", "")).strip().upper()


def _rule_action(rule: dict[str, Any]) -> PolicyAction | None:
    try:
        return PolicyAction(str(rule.get("action", "")).strip().upper())
    except ValueError:
        return None


def _rule_phrases(rule: dict[str, Any]) -> list[str]:
    

    raw = rule.get("phrases", rule.get("phrase", []))
    if isinstance(raw, str):
        raw = [raw]
    if not isinstance(raw, list):
        return []
    return [normalised for item in raw if isinstance(item, str) and (normalised := _normalise(item))]


def _matching_rule(stage: str, text: str, rules: list[dict[str, Any]]) -> tuple[PolicyAction, str] | None:

    candidates: list[tuple[int, int, PolicyAction, str, list[str]]] = []
    for position, rule in enumerate(rules):
        if not isinstance(rule, dict) or rule.get("enabled", True) is False or _rule_stage(rule) != stage:
            continue
        action = _rule_action(rule)
        phrases = _rule_phrases(rule)
        code = str(rule.get("code", "")).strip()
        if action is None or not code or not phrases:
            continue
        priority = rule.get("priority", 0)
        priority = priority if isinstance(priority, int) and not isinstance(priority, bool) else 0
        candidates.append((-priority, position, action, code, phrases))

    normalised_text = _normalise(text)
    for _, _, action, code, phrases in sorted(candidates):
        if any(phrase in normalised_text for phrase in phrases):
            return action, code
    return None


def _pre_policy_text(task: RoutedTask) -> str:

    params = json.dumps(task.params or {}, ensure_ascii=False, sort_keys=True, default=str)
    return "\n".join(part for part in (task.task, task.query, params) if part)


async def check_pre(data: PolicyCheckPreInput) -> PolicyCheckOutput:
    matched = _matching_rule("PRE", _pre_policy_text(data.task), data.policy_rules)
    if matched is not None:
        action, code = matched
        return PolicyCheckOutput(action=action, matched_rule_code=code)
    return PolicyCheckOutput(action=PolicyAction.ALLOW)


async def check_post(data: PolicyCheckPostInput) -> PolicyCheckOutput:
    matched = _matching_rule("POST", data.draft_segment, data.policy_rules)
    if matched is not None:
        action, code = matched
        return PolicyCheckOutput(action=action, matched_rule_code=code)
    return PolicyCheckOutput(action=PolicyAction.ALLOW)
