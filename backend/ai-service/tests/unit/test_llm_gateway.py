from types import SimpleNamespace

import httpx
import pytest

from app.infrastructure.llm import gateway
from app.infrastructure.llm.errors import LLMProviderUnavailable
from app.infrastructure.llm.providers import anthropic, gemini, openai
from app.infrastructure.llm.gateway import (
    _CALLERS,
    _EMBEDDERS,
    _RERANKERS,
    ROLE_CONFIG,
    Provider,
    Role,
    _to_gemini_schema,
)
from app.infrastructure.llm.registry import Capability, adapter_for
from app.infrastructure.llm.fingerprints import base_url_fingerprint
from app.infrastructure.llm.routing import ModelRoute, build_embedding_profile, build_role_routes
from app.infrastructure.llm.types import EmbeddingTaskType
from app.infrastructure.llm.types import StructuredCallResult


def _config(**overrides):
    values = {
        "generator_provider": "gemini",
        "generator_model": "gemini-generator",
        "generator_fallback_provider": "",
        "generator_fallback_model": "",
        "router_provider": "gemini",
        "router_model": "gemini-router",
        "router_fallback_provider": "",
        "router_fallback_model": "",
        "verifier_provider": "gemini",
        "verifier_model": "gemini-verifier",
        "verifier_fallback_provider": "",
        "verifier_fallback_model": "",
        "judge_provider": "gemini",
        "judge_model": "gemini-judge",
        "judge_fallback_provider": "",
        "judge_fallback_model": "",
        "embedding_provider": "gemini",
        "embedding_model": "gemini-embedding",
        "embedding_dimension": 768,
        "embedding_profile_id": "gemini-768-v1",
        "reranker_provider": "cohere",
        "reranker_model": "rerank-v4",
        "knowledge_vector_collection": "kb_chunks_gemini_v1",
        "knowledge_search_index": "kb_chunks",
    }
    values.update(overrides)
    return SimpleNamespace(**values)


def test_to_gemini_schema_uppercases_type_names():
    schema = {"type": "object", "properties": {"x": {"type": "string"}}}
    converted = _to_gemini_schema(schema)

    assert converted["type"] == "OBJECT"
    assert converted["properties"]["x"]["type"] == "STRING"


def test_to_gemini_schema_drops_additional_properties():
    schema = {"type": "object", "properties": {}, "additionalProperties": False}
    converted = _to_gemini_schema(schema)

    assert "additionalProperties" not in converted


def test_to_gemini_schema_recurses_into_arrays_and_nested_objects():
    schema = {
        "type": "object",
        "properties": {
            "tasks": {
                "type": "array",
                "items": {
                    "type": "object",
                    "properties": {"id": {"type": "string"}},
                    "additionalProperties": False,
                    "required": ["id"],
                },
            }
        },
        "required": ["tasks"],
        "additionalProperties": False,
    }

    converted = _to_gemini_schema(schema)

    item_schema = converted["properties"]["tasks"]["items"]
    assert converted["type"] == "OBJECT"
    assert converted["properties"]["tasks"]["type"] == "ARRAY"
    assert item_schema["type"] == "OBJECT"
    assert item_schema["properties"]["id"]["type"] == "STRING"
    assert "additionalProperties" not in item_schema
    assert item_schema["required"] == ["id"]


def test_to_gemini_schema_preserves_enum_values_unchanged():
    converted = _to_gemini_schema({"type": "string", "enum": ["a", "b", "unknown"]})
    assert converted["enum"] == ["a", "b", "unknown"]


async def test_gemini_sends_api_key_in_header_instead_of_url(monkeypatch):
    captured: dict = {}

    class Response:
        def raise_for_status(self):
            return None

        def json(self):
            return {
                "candidates": [{"content": {"parts": [{"text": "{}"}]}}],
                "usageMetadata": {},
            }

    async def post(url, **kwargs):
        captured["url"] = url
        captured.update(kwargs)
        return Response()

    monkeypatch.setattr(gemini.client, "post", post)

    await gemini.structured_call(
        ModelRoute(
            Provider.GEMINI,
            "gemini-test",
            "https://gemini-proxy.example/v1beta",
            "secret-test-key",
            "GEMINI_API_KEY",
        ),
        "prompt",
        {"type": "object"},
    )

    assert captured["headers"] == {"x-goog-api-key": "secret-test-key"}
    assert "params" not in captured
    assert "secret-test-key" not in captured["url"]
    assert captured["url"] == (
        "https://gemini-proxy.example/v1beta/models/gemini-test:generateContent"
    )


async def test_anthropic_uses_configured_native_messages_endpoint(monkeypatch):
    captured: dict = {}

    class Response:
        def raise_for_status(self):
            return None

        def json(self):
            return {
                "content": [{"type": "tool_use", "input": {"ok": True}}],
                "usage": {"input_tokens": 20, "output_tokens": 4},
            }

    async def post(url, **kwargs):
        captured["url"] = url
        captured.update(kwargs)
        return Response()

    monkeypatch.setattr(anthropic.client, "post", post)
    result = await anthropic.structured_call(
        ModelRoute(
            Provider.ANTHROPIC,
            "claude-test",
            "https://anthropic-proxy.example/v1",
            "anthropic-secret",
            "ANTHROPIC_API_KEY",
        ),
        "prompt",
        {"type": "object", "properties": {"ok": {"type": "boolean"}}},
    )

    assert captured["url"] == "https://anthropic-proxy.example/v1/messages"
    assert captured["headers"]["x-api-key"] == "anthropic-secret"
    assert result.text == '{"ok": true}'
    assert result.input_tokens == 20


async def test_openai_uses_configured_compatible_chat_endpoint(monkeypatch):
    captured: dict = {}

    class Response:
        def raise_for_status(self):
            return None

        def json(self):
            return {
                "choices": [{"message": {"content": '{"ok":true}'}}],
                "usage": {"prompt_tokens": 12, "completion_tokens": 3},
            }

    async def post(url, **kwargs):
        captured["url"] = url
        captured.update(kwargs)
        return Response()

    monkeypatch.setattr(openai.client, "post", post)
    result = await openai.structured_call(
        ModelRoute(
            Provider.OPENAI,
            "proxy-model",
            "https://openai-proxy.example/v1",
            "proxy-secret",
            "JUDGE_API_KEY",
        ),
        "prompt",
        {"type": "object", "properties": {"ok": {"type": "boolean"}}},
    )

    assert captured["url"] == "https://openai-proxy.example/v1/chat/completions"
    assert captured["headers"] == {"Authorization": "Bearer proxy-secret"}
    assert captured["json"]["model"] == "proxy-model"
    assert result.output_tokens == 3


def test_role_config_covers_every_role_and_dispatch_table():
    assert set(ROLE_CONFIG) == set(Role)
    for role in (Role.GENERATOR, Role.ROUTER, Role.VERIFIER, Role.JUDGE):
        provider, model = ROLE_CONFIG[role]
        assert provider in _CALLERS
        assert model
    assert ROLE_CONFIG[Role.EMBEDDING][0] in _EMBEDDERS
    assert ROLE_CONFIG[Role.RERANKER][0] in _RERANKERS


def test_configuration_validation_skips_disabled_judge(monkeypatch):
    monkeypatch.setattr(gateway.settings, "judge_enabled", False)
    gateway.validate_configuration(require_keys=False)


def test_provider_and_model_can_be_switched_without_changing_gateway():
    routes = build_role_routes(
        _config(
            generator_provider="openai",
            generator_model="gpt-test",
            generator_fallback_provider="gemini",
            generator_fallback_model="gemini-test",
        )
    )

    assert [(route.provider, route.model) for route in routes[Role.GENERATOR]] == [
        (Provider.OPENAI, "gpt-test"),
        (Provider.GEMINI, "gemini-test"),
    ]
    assert routes[Role.GENERATOR][0].base_url == "https://api.openai.com/v1"
    assert routes[Role.GENERATOR][1].base_url == (
        "https://generativelanguage.googleapis.com/v1beta"
    )


def test_role_endpoint_and_key_override_provider_defaults():
    routes = build_role_routes(_config(
        judge_provider="openai",
        judge_model="proxy-judge",
        judge_base_url="https://proxy.example/v1/",
        judge_api_key="role-secret",
    ))

    route = routes[Role.JUDGE][0]
    assert route.base_url == "https://proxy.example/v1"
    assert route.api_key == "role-secret"
    assert "role-secret" not in repr(route)


def test_route_rejects_base_url_with_embedded_credentials():
    with pytest.raises(ValueError, match="must not contain credentials"):
        build_role_routes(_config(
            judge_base_url="https://user:password@proxy.example/v1",
        ))


def test_partial_fallback_configuration_is_rejected():
    with pytest.raises(ValueError, match="Both fallback provider and model"):
        build_role_routes(_config(router_fallback_provider="openai"))


def test_registry_rejects_provider_without_required_capability():
    with pytest.raises(ValueError, match="does not support capability=rerank"):
        adapter_for(ModelRoute(Provider.GEMINI, "gemini-test"), Capability.RERANK)


def test_embedding_profile_rejects_invalid_dimension():
    with pytest.raises(ValueError, match="EMBEDDING_DIMENSION"):
        build_embedding_profile(_config(embedding_dimension=0))


async def test_transient_error_retries_then_uses_configured_fallback(monkeypatch):
    request = httpx.Request("POST", "https://example.test")

    async def unavailable(model, prompt, schema):
        response = httpx.Response(503, request=request)
        raise httpx.HTTPStatusError("unavailable", request=request, response=response)

    async def fallback(model, prompt, schema):
        return '{"ok": true}'

    fallback_route = ModelRoute(
        Provider.OPENAI, "gpt-test", "https://fallback.example/v1", "secret-a"
    )
    monkeypatch.setitem(
        gateway.ROLE_ROUTES,
        Role.ROUTER,
        (ModelRoute(Provider.GEMINI, "gemini-test"), fallback_route),
    )
    monkeypatch.setitem(gateway._CALLERS, Provider.GEMINI, unavailable)
    monkeypatch.setitem(gateway._CALLERS, Provider.OPENAI, fallback)
    monkeypatch.setattr(gateway, "_MAX_RETRIES_PER_PROVIDER", 1)

    assert await gateway.route_call("prompt", {"type": "object"}) == '{"ok": true}'
    metadata = gateway.get_last_call_metadata()
    assert metadata is not None
    assert metadata.provider == Provider.OPENAI
    assert metadata.model == "gpt-test"
    assert metadata.base_url_fingerprint == base_url_fingerprint(fallback_route)


def test_base_url_fingerprint_never_depends_on_api_key():
    first = ModelRoute(
        Provider.OPENAI, "judge", "https://Proxy.Example/v1/", "first-secret"
    )
    second = ModelRoute(
        Provider.OPENAI, "judge", "https://proxy.example/v1", "second-secret"
    )

    assert base_url_fingerprint(first) == base_url_fingerprint(second)
    assert "first-secret" not in base_url_fingerprint(first)


async def test_exhausted_transient_routes_raise_provider_unavailable(monkeypatch):
    request = httpx.Request("POST", "https://example.test")

    async def unavailable(model, prompt, schema):
        response = httpx.Response(503, request=request)
        raise httpx.HTTPStatusError("unavailable", request=request, response=response)

    monkeypatch.setitem(
        gateway.ROLE_ROUTES,
        Role.GENERATOR,
        (ModelRoute(Provider.GEMINI, "gemini-test"),),
    )
    monkeypatch.setitem(gateway._CALLERS, Provider.GEMINI, unavailable)
    monkeypatch.setattr(gateway, "_MAX_RETRIES_PER_PROVIDER", 1)

    with pytest.raises(LLMProviderUnavailable) as exc_info:
        await gateway.generate_draft("prompt", {"type": "object"})

    assert exc_info.value.role == Role.GENERATOR.value
    assert isinstance(exc_info.value.__cause__, httpx.HTTPStatusError)


async def test_authentication_error_does_not_hide_bad_configuration_with_fallback(monkeypatch):
    request = httpx.Request("POST", "https://example.test")
    fallback_called = False

    async def unauthorized(model, prompt, schema):
        response = httpx.Response(401, request=request)
        raise httpx.HTTPStatusError("unauthorized", request=request, response=response)

    async def fallback(model, prompt, schema):
        nonlocal fallback_called
        fallback_called = True
        return "{}"

    monkeypatch.setitem(
        gateway.ROLE_ROUTES,
        Role.ROUTER,
        (ModelRoute(Provider.GEMINI, "gemini-test"), ModelRoute(Provider.OPENAI, "gpt-test")),
    )
    monkeypatch.setitem(gateway._CALLERS, Provider.GEMINI, unauthorized)
    monkeypatch.setitem(gateway._CALLERS, Provider.OPENAI, fallback)

    with pytest.raises(httpx.HTTPStatusError):
        await gateway.route_call("prompt", {"type": "object"})
    assert fallback_called is False


async def test_embedding_dimension_mismatch_is_rejected(monkeypatch):
    async def wrong_dimension(model, text, task_type):
        return [0.0]

    monkeypatch.setitem(gateway._EMBEDDERS, Provider.GEMINI, wrong_dimension)

    with pytest.raises(ValueError, match="Embedding dimension mismatch"):
        await gateway.embed_text("hello", EmbeddingTaskType.QUERY)


async def test_structured_call_exposes_provider_usage_in_call_metadata(monkeypatch):
    async def caller(model, prompt, schema):
        return StructuredCallResult(
            text='{"ok": true}', input_tokens=120, output_tokens=18
        )

    monkeypatch.setitem(
        gateway.ROLE_ROUTES,
        Role.GENERATOR,
        (ModelRoute(Provider.OPENAI, "gpt-usage-test"),),
    )
    monkeypatch.setitem(gateway._CALLERS, Provider.OPENAI, caller)

    assert await gateway.generate_draft("prompt", {"type": "object"}) == '{"ok": true}'
    metadata = gateway.get_last_call_metadata()
    assert metadata is not None
    assert metadata.input_tokens == 120
    assert metadata.output_tokens == 18
