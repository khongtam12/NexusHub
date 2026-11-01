from __future__ import annotations

from dataclasses import dataclass
from enum import Enum
from typing import Awaitable, Callable

from app.config.settings import settings
from app.infrastructure.llm.providers import cohere, gemini, openai
from app.infrastructure.llm.routing import ModelRoute
from app.infrastructure.llm.types import EmbeddingTaskType, Provider, Role, StructuredCallResult

StructuredCaller = Callable[[str, str, dict], Awaitable[str | StructuredCallResult]]
Embedder = Callable[[str, str, EmbeddingTaskType], Awaitable[list[float]]]
Reranker = Callable[[str, str, list[str]], Awaitable[list[float]]]


class Capability(str, Enum):
    STRUCTURED = "structured"
    EMBEDDING = "embedding"
    RERANK = "rerank"


@dataclass(frozen=True)
class ProviderAdapter:
    structured: StructuredCaller | None = None
    embed: Embedder | None = None
    rerank: Reranker | None = None

    def supports(self, capability: Capability) -> bool:
        return {
            Capability.STRUCTURED: self.structured,
            Capability.EMBEDDING: self.embed,
            Capability.RERANK: self.rerank,
        }[capability] is not None


PROVIDER_REGISTRY = {
    Provider.GEMINI: ProviderAdapter(structured=gemini.structured_call, embed=gemini.embed),
    Provider.OPENAI: ProviderAdapter(structured=openai.structured_call, embed=openai.embed),
    Provider.COHERE: ProviderAdapter(rerank=cohere.rerank),
}

ROLE_CAPABILITY = {
    Role.GENERATOR: Capability.STRUCTURED,
    Role.ROUTER: Capability.STRUCTURED,
    Role.VERIFIER: Capability.STRUCTURED,
    Role.EMBEDDING: Capability.EMBEDDING,
    Role.RERANKER: Capability.RERANK,
}


def api_key_for(provider: Provider) -> str:
    return {
        Provider.GEMINI: settings.gemini_api_key,
        Provider.OPENAI: settings.openai_api_key,
        Provider.ANTHROPIC: settings.anthropic_api_key,
        Provider.COHERE: settings.cohere_api_key,
    }[provider].strip()


def adapter_for(route: ModelRoute, capability: Capability) -> ProviderAdapter:
    adapter = PROVIDER_REGISTRY.get(route.provider)
    if adapter is None or not adapter.supports(capability):
        raise ValueError(
            f"Provider {route.provider.value} does not support capability={capability.value}"
        )
    return adapter


def validate_routes(routes: dict[Role, tuple[ModelRoute, ...]], require_keys: bool = True) -> None:
    for role, candidates in routes.items():
        if not candidates:
            raise ValueError(f"No model route configured for role={role.value}")
        capability = ROLE_CAPABILITY[role]
        for route in candidates:
            adapter_for(route, capability)
            if require_keys and not api_key_for(route.provider):
                env_name = f"{route.provider.value.upper()}_API_KEY"
                raise ValueError(
                    f"Missing {env_name} for role={role.value}, model={route.model}"
                )


def structured_callers() -> dict[Provider, StructuredCaller]:
    return {
        provider: adapter.structured
        for provider, adapter in PROVIDER_REGISTRY.items()
        if adapter.structured is not None
    }


def embedders() -> dict[Provider, Embedder]:
    return {
        provider: adapter.embed
        for provider, adapter in PROVIDER_REGISTRY.items()
        if adapter.embed is not None
    }


def rerankers() -> dict[Provider, Reranker]:
    return {
        provider: adapter.rerank
        for provider, adapter in PROVIDER_REGISTRY.items()
        if adapter.rerank is not None
    }
