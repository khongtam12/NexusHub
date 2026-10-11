from __future__ import annotations

from dataclasses import dataclass

from app.config.settings import Settings, settings
from app.infrastructure.llm.types import Provider, Role


@dataclass(frozen=True)
class ModelRoute:
    provider: Provider
    model: str


@dataclass(frozen=True)
class EmbeddingProfile:
    profile_id: str
    route: ModelRoute
    dimension: int
    vector_collection: str
    search_index: str


def _route(provider: str, model: str, role: Role) -> ModelRoute:
    normalized_provider = provider.strip().lower()
    normalized_model = model.strip()
    if not normalized_provider:
        raise ValueError(f"Missing provider for role={role.value}")
    if not normalized_model:
        raise ValueError(f"Missing model for role={role.value}")
    try:
        parsed_provider = Provider(normalized_provider)
    except ValueError as exc:
        supported = ", ".join(item.value for item in Provider)
        raise ValueError(
            f"Unsupported provider={provider!r} for role={role.value}; supported: {supported}"
        ) from exc
    return ModelRoute(provider=parsed_provider, model=normalized_model)


def _optional_route(provider: str, model: str, role: Role) -> ModelRoute | None:
    if not provider.strip() and not model.strip():
        return None
    if not provider.strip() or not model.strip():
        raise ValueError(
            f"Both fallback provider and model are required for role={role.value}"
        )
    return _route(provider, model, role)


def build_role_routes(config: Settings = settings) -> dict[Role, tuple[ModelRoute, ...]]:
    primary = {
        Role.GENERATOR: _route(config.generator_provider, config.generator_model, Role.GENERATOR),
        Role.ROUTER: _route(config.router_provider, config.router_model, Role.ROUTER),
        Role.VERIFIER: _route(config.verifier_provider, config.verifier_model, Role.VERIFIER),
        Role.EMBEDDING: _route(config.embedding_provider, config.embedding_model, Role.EMBEDDING),
        Role.RERANKER: _route(config.reranker_provider, config.reranker_model, Role.RERANKER),
    }
    fallbacks = {
        Role.GENERATOR: _optional_route(
            config.generator_fallback_provider,
            config.generator_fallback_model,
            Role.GENERATOR,
        ),
        Role.ROUTER: _optional_route(
            config.router_fallback_provider,
            config.router_fallback_model,
            Role.ROUTER,
        ),
        Role.VERIFIER: _optional_route(
            config.verifier_fallback_provider,
            config.verifier_fallback_model,
            Role.VERIFIER,
        ),
    }
    routes: dict[Role, tuple[ModelRoute, ...]] = {}
    for role, primary_route in primary.items():
        fallback = fallbacks.get(role)
        routes[role] = (
            (primary_route, fallback)
            if fallback is not None and fallback != primary_route
            else (primary_route,)
        )
    return routes


def build_embedding_profile(config: Settings = settings) -> EmbeddingProfile:
    if config.embedding_dimension <= 0:
        raise ValueError("EMBEDDING_DIMENSION must be greater than zero")
    profile_id = config.embedding_profile_id.strip()
    vector_collection = config.knowledge_vector_collection.strip()
    search_index = config.knowledge_search_index.strip()
    if not profile_id:
        raise ValueError("EMBEDDING_PROFILE_ID must not be empty")
    if not vector_collection:
        raise ValueError("KNOWLEDGE_VECTOR_COLLECTION must not be empty")
    if not search_index:
        raise ValueError("KNOWLEDGE_SEARCH_INDEX must not be empty")
    return EmbeddingProfile(
        profile_id=profile_id,
        route=_route(config.embedding_provider, config.embedding_model, Role.EMBEDDING),
        dimension=config.embedding_dimension,
        vector_collection=vector_collection,
        search_index=search_index,
    )


ROLE_ROUTES = build_role_routes()
EMBEDDING_PROFILE = build_embedding_profile()
