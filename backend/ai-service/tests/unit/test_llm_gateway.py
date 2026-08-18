"""Unit tests for app/clients/llm_gateway.py — pure logic only (schema
conversion, ROLE_CONFIG invariants, dispatch-table completeness). No API
calls: HTTP-calling functions (_call_gemini/_call_openai/generate_draft/
route_call/verify_claim/embed_text/score_pairs) are exercised by the
integration suite instead, which costs real API calls and should only run
once things are believed correct — not on every edit.
"""

from app.clients.llm_gateway import (
    _CALLERS,
    _EMBEDDERS,
    _RERANKERS,
    ROLE_CONFIG,
    Provider,
    Role,
    _to_gemini_schema,
)


def test_decorrelation_invariant_generator_and_verifier_differ():
    # design-criteria.md §6.0 — the one hard constraint ROLE_CONFIG must
    # never violate, whichever providers end up assigned.
    generator_provider, _ = ROLE_CONFIG[Role.GENERATOR]
    verifier_provider, _ = ROLE_CONFIG[Role.VERIFIER]
    assert generator_provider != verifier_provider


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

    assert converted["type"] == "OBJECT"
    assert converted["properties"]["tasks"]["type"] == "ARRAY"
    item_schema = converted["properties"]["tasks"]["items"]
    assert item_schema["type"] == "OBJECT"
    assert item_schema["properties"]["id"]["type"] == "STRING"
    assert "additionalProperties" not in item_schema
    # non-type/properties/items keys (enum, required, ...) pass through unchanged
    assert item_schema["required"] == ["id"]


def test_to_gemini_schema_preserves_enum_values_unchanged():
    schema = {"type": "string", "enum": ["a", "b", "unknown"]}
    converted = _to_gemini_schema(schema)

    assert converted["enum"] == ["a", "b", "unknown"]


def test_role_config_covers_every_role():
    assert set(ROLE_CONFIG.keys()) == set(Role)
    for provider, model in ROLE_CONFIG.values():
        assert isinstance(provider, Provider)
        assert isinstance(model, str) and model


def test_every_configured_provider_has_a_dispatch_function():
    # Catches a real misconfiguration class at test time: pointing
    # ROLE_CONFIG at a provider with no matching _call_*/_embed_*/_rerank_*
    # implementation would otherwise only surface as a KeyError on the
    # first real (costly) API call.
    for role in (Role.GENERATOR, Role.ROUTER, Role.VERIFIER):
        provider, _ = ROLE_CONFIG[role]
        assert provider in _CALLERS, f"{role} points at {provider}, no _CALLERS entry"

    embedding_provider, _ = ROLE_CONFIG[Role.EMBEDDING]
    assert embedding_provider in _EMBEDDERS

    reranker_provider, _ = ROLE_CONFIG[Role.RERANKER]
    assert reranker_provider in _RERANKERS
