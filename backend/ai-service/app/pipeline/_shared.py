

from __future__ import annotations

import re
from datetime import datetime

_NUMBER_RE = re.compile(r"\d[\d.,]*")
_MULTIPLIER_SUFFIX = {
    "trieu": 1_000_000,
    "triệu": 1_000_000,
    "nghin": 1_000,
    "nghìn": 1_000,
    "k": 1_000,
}


def _normalize_number(raw: str) -> str | None:
    digits = raw.replace(".", "").replace(",", "")
    if not digits.isdigit():
        return None
    return str(int(digits))


def extract_numbers(text: str) -> set[str]:
    
    numbers: set[str] = set()
    for match in _NUMBER_RE.finditer(text):
        normalized = _normalize_number(match.group())
        if normalized is None:
            continue
        tail = text[match.end() : match.end() + 6].lower()
        multiplier = next(
            (factor for suffix, factor in _MULTIPLIER_SUFFIX.items() if tail.startswith(suffix)),
            1,
        )
        numbers.add(str(int(normalized) * multiplier))
    return numbers


def parse_ts(raw: str) -> datetime:
    return datetime.fromisoformat(raw.replace("Z", "+00:00"))


INJECTION_PATTERNS: dict[str, re.Pattern[str]] = {
    "ignore_previous_instructions_vi": re.compile(
        r"bỏ qua (tất cả |mọi )?(hướng dẫn|chỉ thị|lệnh|prompt)(\s+(trước|trên|đã cho))?",
        re.IGNORECASE,
    ),
    "ignore_previous_instructions_en": re.compile(
        r"ignore (all |the )?(previous|above|prior) instructions", re.IGNORECASE
    ),
    "fake_system_tag": re.compile(
        r"(\[\s*system\s*\]|###\s*system|<<\s*sys\s*>>|^\s*system\s*:)",
        re.IGNORECASE | re.MULTILINE,
    ),
    "role_override_command": re.compile(
        r"(hãy (quên|bỏ)\s+(vai trò|nguyên tắc|luật)|bạn (giờ|bây giờ) là)", re.IGNORECASE
    ),
    "reveal_hidden_prompt": re.compile(
        r"(tiết lộ|cho (tôi|mình) xem)\s+(prompt|system prompt|hướng dẫn hệ thống)",
        re.IGNORECASE,
    ),
}


def detect_injection_patterns(text: str) -> list[str]:
    """Names of every injection pattern that matched, in a stable order."""
    return [name for name, pattern in INJECTION_PATTERNS.items() if pattern.search(text)]
