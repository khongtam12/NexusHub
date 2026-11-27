"""Deterministic, auditable query normalization for retrieval."""

from __future__ import annotations

import re
import unicodedata


_EMAIL_RE = re.compile(r"\b[^\s@]+@[^\s@]+\.[^\s@]+\b")
_UUID_RE = re.compile(r"\b[0-9a-fA-F]{8}-(?:[0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}\b")
_IDENTIFIER_RE = re.compile(r"\b(?=[A-Za-z0-9_-]{6,}\b)(?=[A-Za-z0-9_-]*\d)[A-Za-z0-9_-]+\b")
_REWRITE_RULES: tuple[tuple[re.Pattern[str], str], ...] = (
    (re.compile(r"\bhoan\s+tien\b", re.IGNORECASE), "hoàn tiền"),
    (re.compile(r"\bhoan\s+tra\b", re.IGNORECASE), "hoàn trả"),
    (re.compile(r"\bweb\s*hook\b", re.IGNORECASE), "webhook"),
    (re.compile(r"\bprô\b", re.IGNORECASE), "pro"),
)
_PROTECTED_RE = re.compile(f"({_EMAIL_RE.pattern}|{_UUID_RE.pattern}|{_IDENTIFIER_RE.pattern})")


def is_exact_lookup_query(query: str) -> bool:
    """Avoid altering emails, UUIDs, error codes, SKUs, and other IDs."""
    return bool(_EMAIL_RE.search(query) or _UUID_RE.search(query) or _IDENTIFIER_RE.search(query))


def build_retrieval_queries(query: str, max_reformulate: int) -> list[str]:
    """Return original query plus at most one safe deterministic variant."""
    original = query.strip()
    if not original or max_reformulate < 1:
        return [original]

    # Transform only text outside identifiers; preserve their exact bytes.
    parts: list[str] = []
    last_end = 0
    for match in _PROTECTED_RE.finditer(original):
        segment = unicodedata.normalize("NFKC", original[last_end:match.start()])
        for pattern, replacement in _REWRITE_RULES:
            segment = pattern.sub(replacement, segment)
        parts.extend((segment, match.group()))
        last_end = match.end()
    segment = unicodedata.normalize("NFKC", original[last_end:])
    for pattern, replacement in _REWRITE_RULES:
        segment = pattern.sub(replacement, segment)
    parts.append(segment)
    rewritten = re.sub(r"\s+", " ", "".join(parts)).strip()

    return [original, rewritten] if rewritten and rewritten != original else [original]
