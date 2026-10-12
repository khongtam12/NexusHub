

from __future__ import annotations

from collections.abc import Iterable, Sequence
from math import log2


def _top_k(items: Sequence[str], k: int) -> list[str]:
    if k < 1:
        raise ValueError("k must be greater than zero")
    # Retrieval returns chunks, while these are document-level metrics. A
    # document may therefore appear several times and must not receive more
    # than one relevance credit in the ranked list.
    unique_items: list[str] = []
    seen: set[str] = set()
    for item in items:
        if item in seen:
            continue
        seen.add(item)
        unique_items.append(item)
        if len(unique_items) == k:
            break
    return unique_items


def recall_at_k(retrieved_document_ids: Sequence[str], expected_document_ids: Iterable[str], k: int) -> float:
    """Return the fraction of relevant documents present in the top *k*."""

    expected = set(expected_document_ids)
    if not expected:
        return 0.0
    return len(set(_top_k(retrieved_document_ids, k)) & expected) / len(expected)


def reciprocal_rank(retrieved_document_ids: Sequence[str], expected_document_ids: Iterable[str], k: int) -> float:
    """Return reciprocal rank of the first relevant document in top *k*."""

    expected = set(expected_document_ids)
    for rank, document_id in enumerate(_top_k(retrieved_document_ids, k), start=1):
        if document_id in expected:
            return 1.0 / rank
    return 0.0


def ndcg_at_k(retrieved_document_ids: Sequence[str], expected_document_ids: Iterable[str], k: int) -> float:
    """Return binary-relevance nDCG@k for a retrieval result."""

    expected = set(expected_document_ids)
    if not expected:
        return 0.0
    dcg = sum(
        1.0 / log2(rank + 1)
        for rank, document_id in enumerate(_top_k(retrieved_document_ids, k), start=1)
        if document_id in expected
    )
    ideal_hits = min(len(expected), k)
    ideal_dcg = sum(1.0 / log2(rank + 1) for rank in range(1, ideal_hits + 1))
    return dcg / ideal_dcg if ideal_dcg else 0.0


def mean(values: Iterable[float]) -> float:
    """Return a safe arithmetic mean for a possibly empty metric sequence."""

    value_list = list(values)
    return sum(value_list) / len(value_list) if value_list else 0.0
