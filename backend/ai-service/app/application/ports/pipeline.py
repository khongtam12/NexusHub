from __future__ import annotations

from dataclasses import dataclass
from collections.abc import Callable
from enum import Enum
from typing import Protocol

from app.domain.channels import KnowledgeAudience
from app.domain.knowledge.generations import KnowledgeIndexGeneration
from app.application.ports.token_counter import TokenCounterPort


class EmbeddingTask(str, Enum):
    QUERY = "QUERY"
    DOCUMENT = "DOCUMENT"


class LlmPortError(RuntimeError):
    """Infrastructure-neutral failure raised by an LLM adapter."""


class LlmOutputRejected(LlmPortError):
    """No configured route returned an acceptable structured response."""


@dataclass(frozen=True)
class DraftLlmResponse:
    text: str
    provider: str
    model: str
    input_tokens: int | None = None
    output_tokens: int | None = None


class LlmPort(Protocol):
    async def generate_draft(self, prompt: str, response_schema: dict) -> DraftLlmResponse: ...
    async def route_call(
        self, prompt: str, response_schema: dict, *,
        output_check: Callable[[str], str | None] | None = None,
        output_stage: str = "router",
    ) -> str: ...
    async def verify_claim(self, claim: str, source_text: str) -> str: ...
    async def embed_text(self, text: str, task: EmbeddingTask) -> list[float]: ...
    async def score_pairs(self, query: str, documents: list[str]) -> list[float]: ...


class VectorSearchPort(Protocol):
    async def get_by_ids(self, collection_name: str, point_ids: list[str]) -> list[dict]: ...

    async def search(
        self,
        collection_name: str,
        query_vector: list[float],
        *,
        tenant_id: str,
        visibility_allowed: list[str],
        now_ts: str,
        owner_id: str | None,
        limit: int,
        audience: KnowledgeAudience | None,
        embedding_profile_id: str | None,
        document_versions: dict[str, str] | None,
    ) -> list[dict]: ...


class LexicalSearchPort(Protocol):
    async def search(
        self,
        index_name: str,
        query: str,
        *,
        tenant_id: str,
        visibility_allowed: list[str],
        now_ts: str,
        owner_id: str | None,
        limit: int,
        audience: KnowledgeAudience | None,
        document_versions: dict[str, str] | None,
    ) -> list[dict]: ...


class KnowledgeGenerationPort(Protocol):
    async def get_active(
        self, tenant_id: str, embedding_profile_id: str
    ) -> KnowledgeIndexGeneration | None: ...

    async def get_generation(
        self, tenant_id: str, embedding_profile_id: str, generation_id: str
    ) -> KnowledgeIndexGeneration | None: ...


@dataclass(frozen=True)
class PipelineDependencies:
    llm: LlmPort
    vector_search: VectorSearchPort
    lexical_search: LexicalSearchPort
    embedding_profile_id: str
    token_counter: TokenCounterPort
    knowledge_generations: KnowledgeGenerationPort | None = None


_dependencies: PipelineDependencies | None = None


def configure_pipeline_dependencies(dependencies: PipelineDependencies) -> None:
    global _dependencies
    _dependencies = dependencies


def get_pipeline_dependencies() -> PipelineDependencies:
    if _dependencies is None:
        raise RuntimeError("Pipeline dependencies have not been configured")
    return _dependencies
