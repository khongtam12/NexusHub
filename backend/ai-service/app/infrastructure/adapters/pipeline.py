from __future__ import annotations

import httpx
from collections.abc import Callable

from app.application.ports.pipeline import (
    DraftLlmResponse,
    EmbeddingTask,
    LlmPortError,
    PipelineDependencies,
)
from app.infrastructure.llm import gateway as llm_gateway
from app.infrastructure.llm.routing import EMBEDDING_PROFILE
from app.infrastructure.llm.routing import ROLE_ROUTES
from app.infrastructure.llm.types import EmbeddingTaskType, Role
from app.infrastructure.tokenization.counter import counter_for
from app.infrastructure.search import opensearch
from app.infrastructure.vector_store import qdrant
from app.infrastructure.persistence import knowledge_generation_store
from uuid import UUID


class LlmGatewayAdapter:
    async def generate_draft(self, prompt: str, response_schema: dict) -> DraftLlmResponse:
        text = await llm_gateway.generate_draft(prompt, response_schema)
        metadata = llm_gateway.get_last_call_metadata()
        if metadata is None:
            raise LlmPortError("Generator completed without call metadata")
        return DraftLlmResponse(
            text=text,
            provider=metadata.provider.value,
            model=metadata.model,
            input_tokens=metadata.input_tokens,
            output_tokens=metadata.output_tokens,
        )

    async def route_call(
        self, prompt: str, response_schema: dict, *,
        output_check: Callable[[str], str | None] | None = None,
        output_stage: str = "router",
    ) -> str:
        return await llm_gateway.route_call(
            prompt, response_schema, output_check=output_check, output_stage=output_stage,
        )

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


class MongoKnowledgeGenerationAdapter:
    async def get_active(self, tenant_id: str, embedding_profile_id: str):
        return await knowledge_generation_store.get_active(UUID(tenant_id), embedding_profile_id)

    async def get_generation(self, tenant_id: str, embedding_profile_id: str, generation_id: str):
        return await knowledge_generation_store.get_generation(
            UUID(tenant_id), embedding_profile_id, UUID(generation_id)
        )


def build_pipeline_dependencies() -> PipelineDependencies:
    generator_route = ROLE_ROUTES[Role.GENERATOR][0]
    return PipelineDependencies(
        llm=LlmGatewayAdapter(),
        vector_search=QdrantSearchAdapter(),
        lexical_search=OpenSearchAdapter(),
        embedding_profile_id=EMBEDDING_PROFILE.profile_id,
        token_counter=counter_for(generator_route.provider, generator_route.model),
        knowledge_generations=MongoKnowledgeGenerationAdapter(),
    )
