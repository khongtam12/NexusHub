from __future__ import annotations

from app.application.ports.pipeline import EmbeddingTask
from app.infrastructure.adapters.pipeline import LlmGatewayAdapter
from app.infrastructure.llm import gateway as llm_gateway
from app.infrastructure.llm.types import EmbeddingTaskType


async def test_llm_adapter_maps_query_embedding_task(monkeypatch):
    received: list[EmbeddingTaskType] = []

    async def fake_embed_text(text: str, task: EmbeddingTaskType) -> list[float]:
        received.append(task)
        return [0.1, 0.2]

    monkeypatch.setattr(llm_gateway, "embed_text", fake_embed_text)

    result = await LlmGatewayAdapter().embed_text("question", EmbeddingTask.QUERY)

    assert result == [0.1, 0.2]
    assert received == [EmbeddingTaskType.QUERY]


async def test_llm_adapter_maps_document_embedding_task(monkeypatch):
    received: list[EmbeddingTaskType] = []

    async def fake_embed_text(text: str, task: EmbeddingTaskType) -> list[float]:
        received.append(task)
        return [0.3, 0.4]

    monkeypatch.setattr(llm_gateway, "embed_text", fake_embed_text)

    result = await LlmGatewayAdapter().embed_text("document", EmbeddingTask.DOCUMENT)

    assert result == [0.3, 0.4]
    assert received == [EmbeddingTaskType.DOCUMENT]
