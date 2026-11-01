"""Deterministic document quality checks before knowledge indexing."""

from __future__ import annotations

from dataclasses import dataclass
from hashlib import sha256
import re


PARSER_VERSION = "html-normalizer-v1"
MIN_INDEXABLE_CHARS = 20
_INJECTION_PATTERNS = (
    re.compile(r"\bignore\s+(all\s+)?(previous|prior)\s+instructions?\b", re.IGNORECASE),
    re.compile(r"\b(system|developer)\s+prompt\b", re.IGNORECASE),
    re.compile(r"\bbỏ\s+qua\s+(mọi\s+)?(hướng\s+dẫn|chỉ\s+dẫn)\s+(trước|trên)\b", re.IGNORECASE),
)


@dataclass(frozen=True)
class DocumentQuality:
    indexable: bool
    flags: tuple[str, ...]
    raw_content_hash: str
    normalized_content_hash: str
    parser_version: str = PARSER_VERSION


def _hash(value: str) -> str:
    return sha256(value.encode("utf-8")).hexdigest()


def assess_document(raw_content: str, normalized_content: str) -> DocumentQuality:
    """Validate basic indexability and flag suspicious text without deleting it."""
    flags: list[str] = []
    stripped = normalized_content.strip()
    if not stripped:
        flags.append("EMPTY_CONTENT")
    elif len(stripped) < MIN_INDEXABLE_CHARS:
        flags.append("CONTENT_TOO_SHORT")
    if any(pattern.search(normalized_content) for pattern in _INJECTION_PATTERNS):
        flags.append("POSSIBLE_PROMPT_INJECTION")
    return DocumentQuality(
        indexable=not any(flag in {"EMPTY_CONTENT", "CONTENT_TOO_SHORT"} for flag in flags),
        flags=tuple(flags),
        raw_content_hash=_hash(raw_content),
        normalized_content_hash=_hash(normalized_content),
    )
