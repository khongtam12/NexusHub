from hashlib import sha1, sha256
from math import ceil
from types import SimpleNamespace
from uuid import uuid4

import pytest

from app.application.pipeline import generation
from app.application.ports.pipeline import DraftLlmResponse
from app.domain.pipeline.contracts import DraftGenerationInput, SafeChunk
from app.domain.token_usage import TokenCountMethod
from app.infrastructure.llm.types import Provider
from app.infrastructure.tokenization import counter as token_counter


def test_gemini_uses_provider_profile_and_safety_margin():
    counter = token_counter.LocalTokenCounter(
        Provider.GEMINI, "gemini-test", safety_margin_percent=15
    )

    result = counter.count("a" * 35)

    assert result.tokens == 10
    assert result.budget_tokens == ceil(10 * 1.15)
    assert result.method is TokenCountMethod.PROVIDER_ESTIMATE
    assert result.exact is False
    assert result.profile == "gemini:gemini-test:PROVIDER_ESTIMATE"


def test_openai_uses_local_model_tokenizer_when_available(monkeypatch):
    class FakeEncoding:
        def encode(self, text):
            return [1, 2, 3, 4]

    monkeypatch.setattr(token_counter, "_openai_encoding", lambda model: FakeEncoding())
    counter = token_counter.LocalTokenCounter(
        Provider.OPENAI, "gpt-test", safety_margin_percent=10
    )

    result = counter.count("customer question")

    assert result.tokens == 4
    assert result.budget_tokens == 5
    assert result.method is TokenCountMethod.LOCAL_TOKENIZER
    assert result.exact is True


@pytest.mark.parametrize("cache_contents", [None, b"corrupt vocabulary", b"test vocabulary"])
def test_openai_only_loads_a_valid_cached_vocabulary(
    monkeypatch, tmp_path, cache_contents,
):
    import tiktoken

    name = "o200k_base"
    url = f"https://openaipublic.blob.core.windows.net/encodings/{name}.tiktoken"
    monkeypatch.setenv("TIKTOKEN_CACHE_DIR", str(tmp_path))
    monkeypatch.setitem(
        token_counter._VOCABULARY_SHA256, name, sha256(b"test vocabulary").hexdigest(),
    )
    if cache_contents is not None:
        (tmp_path / sha1(url.encode()).hexdigest()).write_bytes(cache_contents)

    calls = []

    def get_encoding(encoding_name):
        calls.append(encoding_name)
        return SimpleNamespace(encode=lambda text: [1, 2])

    monkeypatch.setattr(tiktoken, "get_encoding", get_encoding)
    counter = token_counter.LocalTokenCounter(Provider.OPENAI, "gpt-unmapped-test", 10)
    token_counter._openai_encoding.cache_clear()
    try:
        # Startup preloads the encoding; later requests reuse the result.
        counter.count("")
        result = counter.count("customer question")
        if cache_contents == b"test vocabulary":
            assert calls == [name]
            assert result.method is TokenCountMethod.LOCAL_TOKENIZER
        else:
            assert calls == []
            assert result.method is TokenCountMethod.FALLBACK_ESTIMATE
    finally:
        token_counter._openai_encoding.cache_clear()


async def test_generation_records_actual_fallback_model_and_response_usage(monkeypatch):
    chunk = SafeChunk(
        chunk_id=uuid4(),
        content="Gói Pro giá 490.000đ.",
        authority_level="OFFICIAL_POLICY",
        effective_from="2026-01-01T00:00:00Z",
        index_version="index-v1",
    )

    class FakeLlm:
        async def generate_draft(self, prompt, response_schema):
            return DraftLlmResponse(
                text='{"draft_sentences":[{"text":"Gói Pro giá 490.000đ.","cited_chunk_ids":["c1"]}]}',
                provider="openai",
                model="gpt-fallback",
                input_tokens=321,
                output_tokens=24,
            )

    dependencies = SimpleNamespace(
        llm=FakeLlm(),
        token_counter=token_counter.LocalTokenCounter(
            Provider.GEMINI, "gemini-primary", safety_margin_percent=15
        ),
    )
    monkeypatch.setattr(generation, "get_pipeline_dependencies", lambda: dependencies)

    result = await generation.run(DraftGenerationInput(
        query="Giá gói Pro?",
        safe_chunks=[chunk],
        model_profile_id="gemini:gemini-primary",
    ))

    assert result.context_metadata is not None
    assert result.context_metadata.component_versions.model_profile_id == "openai:gpt-fallback"
    assert result.context_metadata.actual_input_tokens == 321
    assert result.context_metadata.actual_output_tokens == 24
    assert result.context_metadata.token_count_method is TokenCountMethod.PROVIDER_ESTIMATE
