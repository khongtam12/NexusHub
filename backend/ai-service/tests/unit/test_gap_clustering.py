from __future__ import annotations

import pytest

from app.application.analytics.gap_clustering import (
    GapItem,
    best_match,
    cluster,
    cosine,
    weighted_mean,
)


def _item(query: str, vector: list[float], conversation_id: str = "c1") -> GapItem:
    return GapItem(query=query, conversation_id=conversation_id, vector=vector)


def test_cosine_of_vectors_with_different_dimensions_is_zero():
    assert cosine([1.0, 0.0, 0.0], [1.0, 0.0]) == 0.0
    assert cosine([], []) == 0.0


def test_cosine_handles_zero_vectors():
    assert cosine([0.0, 0.0], [1.0, 0.0]) == 0.0
    assert cosine([1.0, 0.0], [2.0, 0.0]) == pytest.approx(1.0)


def test_cluster_groups_items_above_threshold():
    clusters = cluster(
        [
            _item("a1", [1.0, 0.0], "c1"),
            _item("b1", [0.0, 1.0], "c2"),
            _item("a2", [0.95, 0.05], "c1"),
        ],
        threshold=0.9,
    )

    assert [c.queries for c in clusters] == [["a1", "a2"], ["b1"]]
    assert clusters[0].conversation_ids == ["c1"]


def test_cluster_keeps_items_apart_below_threshold():
    clusters = cluster([_item("a", [1.0, 0.0]), _item("b", [0.7, 0.7])], threshold=0.9)

    assert len(clusters) == 2


def test_best_match_returns_highest_candidate_above_threshold():
    candidates = {"x": [1.0, 0.0], "y": [0.9, 0.1], "z": [0.0, 1.0]}

    assert best_match([1.0, 0.0], candidates, 0.8)[0] == "x"
    assert best_match([0.5, 0.5], {"x": [1.0, 0.0]}, 0.9) is None


def test_weighted_mean_respects_counts():
    assert weighted_mean([0.0, 0.0], 3, [4.0, 4.0], 1) == [1.0, 1.0]
