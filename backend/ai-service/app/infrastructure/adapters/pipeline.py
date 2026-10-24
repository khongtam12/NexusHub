from __future__ import annotations

import httpx

from app.application.ports.pipeline import EmbeddingTask, LlmPortError, PipelineDependencies
from app.infrastructure.llm import gateway as llm_gateway
from app.infrastructure.llm.routing import EMBEDDING_PROFILE
from app.infrastructure.llm.types import EmbeddingTaskType
from app.infrastructure.search import opensearch
from app.infrastructure.vector_store import qdrant


class LlmGatewayAdapter:
    async def generate_draft(self, prompt: str, response_schema: dict) -> str:
        return await llm_gateway.generate_draft(prompt, response_schema)

    async def route_call(self, prompt: str, response_schema: dict) -> str:
        return await llm_gateway.route_call(prompt, response_schema)

    async def verify_claim(self, claim: str, source_text: str) -> str:
        try:
            return await llm_gateway.verify_claim(claim, source_text)
        except httpx.HTTPError as exc:
            raise LlmPortError(str(exc)) from exc

    async def embed_text(self, text: str, task: EmbeddingTask) -> list[float]:
        gateway_task = {
            EmbeddingTask.QUERY: EmbeddingTaskType.QUERY,
            EmbeddingTask.DOCUMENT: EmbeddingTaskType.DOCUMENT,
        }[task]
        return await llm_gateway.embed_text(text, gateway_task)

    async def score_pairs(self, query: str, documents: list[str]) -> list[float]:
        return await llm_gateway.score_pairs(query, documents)


class QdrantSearchAdapter:
    async def get_by_ids(self, collection_name: str, point_ids: list[str]) -> list[dict]:
        return await qdrant.get_by_ids(collection_name, point_ids)

    async def search(self, collection_name: str, query_vector: list[float], **filters) -> list[dict]:
        return await qdrant.search(collection_name, query_vector, **filters)


class OpenSearchAdapter:
    async def search(self, index_name: str, query: str, **filters) -> list[dict]:
        return await opensearch.search(index_name, query, **filters)


def build_pipeline_dependencies() -> PipelineDependencies:
    return PipelineDependencies(
        llm=LlmGatewayAdapter(),
        vector_search=QdrantSearchAdapter(),
        lexical_search=OpenSearchAdapter(),
        embedding_profile_id=EMBEDDING_PROFILE.profile_id,
    )
