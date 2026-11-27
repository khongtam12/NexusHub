"""Gom câu hỏi gap theo nghĩa (docs/knowledge-completion-plan.md D4).

Thuần tính toán, không I/O: nhận vector đã embed sẵn. Gom kiểu tham lam theo
centroid — đủ cho vài trăm câu mỗi lần chạy, không cần thư viện clustering.
"""

from __future__ import annotations

import math
from dataclasses import dataclass, field


@dataclass
class GapItem:
    query: str
    conversation_id: str
    vector: list[float]
    handoff_id: str | None = None


@dataclass
class GapCluster:
    items: list[GapItem] = field(default_factory=list)
    centroid: list[float] = field(default_factory=list)

    @property
    def queries(self) -> list[str]:
        return [item.query for item in self.items]

    @property
    def conversation_ids(self) -> list[str]:
        return list(dict.fromkeys(item.conversation_id for item in self.items))

    def add(self, item: GapItem) -> None:
        self.items.append(item)
        self.centroid = mean_vector([member.vector for member in self.items])


def cosine(a: list[float], b: list[float]) -> float:
    dot = sum(x * y for x, y in zip(a, b))
    norm = math.sqrt(sum(x * x for x in a)) * math.sqrt(sum(y * y for y in b))
    return dot / norm if norm else 0.0


def mean_vector(vectors: list[list[float]]) -> list[float]:
    if not vectors:
        return []
    size = len(vectors[0])
    return [sum(vector[i] for vector in vectors) / len(vectors) for i in range(size)]


def weighted_mean(a: list[float], weight_a: int, b: list[float], weight_b: int) -> list[float]:
    total = weight_a + weight_b
    return [(x * weight_a + y * weight_b) / total for x, y in zip(a, b)]


def cluster(items: list[GapItem], threshold: float) -> list[GapCluster]:
    clusters: list[GapCluster] = []
    for item in items:
        best: GapCluster | None = None
        best_score = threshold
        for candidate in clusters:
            score = cosine(item.vector, candidate.centroid)
            if score >= best_score:
                best, best_score = candidate, score
        if best is None:
            best = GapCluster()
            clusters.append(best)
        best.add(item)
    return clusters


def best_match(
    vector: list[float], candidates: dict[str, list[float]], threshold: float
) -> tuple[str, float] | None:
    best: tuple[str, float] | None = None
    for candidate_id, candidate_vector in candidates.items():
        score = cosine(vector, candidate_vector)
        if score >= threshold and (best is None or score > best[1]):
            best = (candidate_id, score)
    return best
