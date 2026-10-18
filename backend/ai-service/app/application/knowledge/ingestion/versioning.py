"""Small primitives for no-gap document index version activation."""

from __future__ import annotations

from uuid import uuid4


def new_index_version() -> str:
    return uuid4().hex


def validate_index_counts(expected_chunks: int, vector_count: int, lexical_count: int) -> None:
    if expected_chunks < 1:
        raise ValueError("expected_chunks must be positive")
    if vector_count != expected_chunks or lexical_count != expected_chunks:
        raise ValueError(
            f"index validation failed expected={expected_chunks} vector={vector_count} lexical={lexical_count}"
        )
