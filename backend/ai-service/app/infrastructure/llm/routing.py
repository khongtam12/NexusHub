from __future__ import annotations

from dataclasses import dataclass
from urllib.parse import urlsplit, urlunsplit

from app.config.settings import Settings, settings
from app.infrastructure.llm.types import ModelRoute, Provider, Role


@dataclass(frozen=True)
class EmbeddingProfile:
    profile_id: str
    route: ModelRoute
    dimension: int
    vector_collection: str
    search_index: str


def _provider_defaults(config: Settings, provider: Provider) -> tuple[str, str, str]:
    return {
        Provider.GEMINI: (
            getattr(config, "gemini_base_url", "https://generativelanguage.googleapis.com/v1beta"),
            getattr(config, "gemini_api_key", ""), "GEMINI_API_KEY",
        ),
        Provider.OPENAI: (
            getattr(config, "openai_base_url", "https://api.openai.com/v1"),
            getattr(config, "openai_api_key", ""), "OPENAI_API_KEY",
        ),
        Provider.ANTHROPIC: (
            getattr(config, "anthropic_base_url", "https://api.anthropic.com/v1"),
            getattr(config, "anthropic_api_key", ""), "ANTHROPIC_API_KEY",
        ),
        Provider.COHERE: (
            getattr(config, "cohere_base_url", "https://api.cohere.com/v2"),
            getattr(config, "cohere_api_key", ""), "COHERE_API_KEY",
        ),
    }[provider]


def _normalize_base_url(value: str, role: Role) -> str:
    raw = value.strip().rstrip("/")
    parsed = urlsplit(raw)
    if parsed.scheme not in {"http", "https"} or not parsed.netloc:
        raise ValueError(f"Invalid base URL for role={role.value}: {value!r}")
    if parsed.username or parsed.password or parsed.query or parsed.fragment:
        raise ValueError(
            f"Base URL for role={role.value} must not contain credentials, query, or fragment"
        )
    return urlunsplit((parsed.scheme, parsed.netloc, parsed.path.rstrip("/"), "", ""))


def _route(
    provider: str,
    model: str,
    role: Role,
    config: Settings,
    *,
    base_url: str = "",
    api_key: str = "",
    api_key_env: str = "",
) -> ModelRoute:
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
    default_url, default_key, default_key_env = _provider_defaults(config, parsed_provider)
    return ModelRoute(
        provider=parsed_provider,
        model=normalized_model,
        base_url=_normalize_base_url(base_url or default_url, role),
        api_key=(api_key or default_key).strip(),
        api_key_env=api_key_env if api_key.strip() else default_key_env,
    )


def _optional_route(
    provider: str,
    model: str,
    role: Role,
    config: Settings,
    *,
    base_url: str = "",
    api_key: str = "",
    api_key_env: str = "",
) -> ModelRoute | None:
    if not provider.strip() and not model.strip():
        return None
    if not provider.strip() or not model.strip():
        raise ValueError(
            f"Both fallback provider and model are required for role={role.value}"
        )
    return _route(
        provider, model, role, config,
        base_url=base_url, api_key=api_key, api_key_env=api_key_env,
    )


def build_role_routes(config: Settings = settings) -> dict[Role, tuple[ModelRoute, ...]]:
    primary = {
        Role.GENERATOR: _route(
            config.generator_provider, config.generator_model, Role.GENERATOR, config,
            base_url=getattr(config, "generator_base_url", ""),
            api_key=getattr(config, "generator_api_key", ""),
            api_key_env="GENERATOR_API_KEY",
        ),
        Role.ROUTER: _route(
            config.router_provider, config.router_model, Role.ROUTER, config,
            base_url=getattr(config, "router_base_url", ""),
            api_key=getattr(config, "router_api_key", ""), api_key_env="ROUTER_API_KEY",
        ),
        Role.VERIFIER: _route(
            config.verifier_provider, config.verifier_model, Role.VERIFIER, config,
            base_url=getattr(config, "verifier_base_url", ""),
            api_key=getattr(config, "verifier_api_key", ""), api_key_env="VERIFIER_API_KEY",
        ),
        Role.JUDGE: _route(
            config.judge_provider, config.judge_model, Role.JUDGE, config,
            base_url=getattr(config, "judge_base_url", ""),
            api_key=getattr(config, "judge_api_key", ""), api_key_env="JUDGE_API_KEY",
        ),
        Role.EMBEDDING: _route(
            config.embedding_provider, config.embedding_model, Role.EMBEDDING, config,
            base_url=getattr(config, "embedding_base_url", ""),
            api_key=getattr(config, "embedding_api_key", ""), api_key_env="EMBEDDING_API_KEY",
        ),
        Role.RERANKER: _route(
            config.reranker_provider, config.reranker_model, Role.RERANKER, config,
            base_url=getattr(config, "reranker_base_url", ""),
            api_key=getattr(config, "reranker_api_key", ""), api_key_env="RERANKER_API_KEY",
        ),
    }
    fallbacks = {
        Role.GENERATOR: _optional_route(
            config.generator_fallback_provider,
            config.generator_fallback_model,
            Role.GENERATOR,
            config,
            base_url=getattr(config, "generator_fallback_base_url", ""),
            api_key=getattr(config, "generator_fallback_api_key", ""),
            api_key_env="GENERATOR_FALLBACK_API_KEY",
        ),
        Role.ROUTER: _optional_route(
            config.router_fallback_provider,
            config.router_fallback_model,
            Role.ROUTER,
            config,
            base_url=getattr(config, "router_fallback_base_url", ""),
            api_key=getattr(config, "router_fallback_api_key", ""),
            api_key_env="ROUTER_FALLBACK_API_KEY",
        ),
        Role.VERIFIER: _optional_route(
            config.verifier_fallback_provider,
            config.verifier_fallback_model,
            Role.VERIFIER,
            config,
            base_url=getattr(config, "verifier_fallback_base_url", ""),
            api_key=getattr(config, "verifier_fallback_api_key", ""),
            api_key_env="VERIFIER_FALLBACK_API_KEY",
        ),
        Role.JUDGE: _optional_route(
            config.judge_fallback_provider,
            config.judge_fallback_model,
            Role.JUDGE,
            config,
            base_url=getattr(config, "judge_fallback_base_url", ""),
            api_key=getattr(config, "judge_fallback_api_key", ""),
            api_key_env="JUDGE_FALLBACK_API_KEY",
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
        route=_route(
            config.embedding_provider, config.embedding_model, Role.EMBEDDING, config,
            base_url=getattr(config, "embedding_base_url", ""),
            api_key=getattr(config, "embedding_api_key", ""),
            api_key_env="EMBEDDING_API_KEY",
        ),
        dimension=config.embedding_dimension,
        vector_collection=vector_collection,
        search_index=search_index,
    )


ROLE_ROUTES = build_role_routes()
EMBEDDING_PROFILE = build_embedding_profile()
