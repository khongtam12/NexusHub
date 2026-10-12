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
_MAX_TERMS_FOR_REWRITE = 5


def is_exact_lookup_query(query: str) -> bool:
    """Avoid altering emails, UUIDs, error codes, SKUs, and other IDs."""
    return bool(_EMAIL_RE.search(query) or _UUID_RE.search(query) or _IDENTIFIER_RE.search(query))


def build_retrieval_queries(query: str, max_reformulate: int) -> list[str]:
    """Return original query plus at most one safe deterministic variant."""
    original = query.strip()
    if not original or max_reformulate < 1 or is_exact_lookup_query(original):
        return [original]

    normalized = unicodedata.normalize("NFKC", original)
    normalized = re.sub(r"\s+", " ", normalized).strip()
    if len(normalized.split()) > _MAX_TERMS_FOR_REWRITE:
        return [original]

    rewritten = normalized
    for pattern, replacement in _REWRITE_RULES:
        rewritten = pattern.sub(replacement, rewritten)

    return [original, rewritten] if rewritten and rewritten != original else [original]
