import json
from types import SimpleNamespace
from uuid import uuid4

import pytest

from app.application.pipeline import generation
from app.application.pipeline.verification import verify_a
from app.application.ports.pipeline import DraftLlmResponse
from app.domain.pipeline.contracts import (
    DraftGenerationInput,
    DraftSentenceWithCitations,
    RetrievedChunk,
    SafeChunk,
    VerifyAInput,
)
from app.infrastructure.llm.types import Provider
from app.infrastructure.tokenization.counter import LocalTokenCounter


@pytest.mark.parametrize(("text", "labels", "expected", "numbers_match"), [
    ("SOLID là các nguyên lý thiết kế phần mềm. [c1]", ["c1"],
     "SOLID là các nguyên lý thiết kế phần mềm.", True),
    ("Gói Pro có 5 chỗ [c1].", ["c1"], "Gói Pro có 5 chỗ.", True),
    ("Gói Pro có 19 chỗ. [c1]", ["c1"], "Gói Pro có 19 chỗ.", False),
    ("SOLID là các nguyên lý thiết kế phần mềm. [c1]", [],
     "SOLID là các nguyên lý thiết kế phần mềm. [c1]", False),
    ("Docker Container là môi trường ảo. [1]", ["c1"],
     "Docker Container là môi trường ảo.", True),
    ("Gói Pro có 19 chỗ. [1]", ["c1"], "Gói Pro có 19 chỗ.", False),
    ("Gói Pro có 5 chỗ. [2]", ["c1"], "Gói Pro có 5 chỗ. [2]", False),
    ("Gói Pro có 5 chỗ. [1]", [], "Gói Pro có 5 chỗ. [1]", False),
    ("Mảng có phần tử [1].", ["c1"], "Mảng có phần tử [1].", False),
    ("Mảng có phần tử A[1]", ["c1"], "Mảng có phần tử A[1]", False),
])
async def test_generator_citation_suffix_and_verify_a(monkeypatch, text, labels, expected, numbers_match):
    chunk = SafeChunk(
        chunk_id=uuid4(),
        content="## PDF page 3\n\nSOLID là các nguyên lý thiết kế phần mềm. Gói Pro có 5 chỗ.",
        authority_level="PRODUCT_DOC",
        effective_from="2026-01-01T00:00:00Z",
    )

    async def generate_draft(prompt, response_schema):
        return DraftLlmResponse(
            text=json.dumps({"draft_sentences": [{"text": text, "cited_chunk_ids": labels}]}),
            provider="openai",
            model="test",
        )

    dependencies = SimpleNamespace(
        llm=SimpleNamespace(generate_draft=generate_draft),
        token_counter=LocalTokenCounter(Provider.GEMINI, "test", safety_margin_percent=15),
    )
    monkeypatch.setattr(generation, "get_pipeline_dependencies", lambda: dependencies)
    generated = await generation.run(DraftGenerationInput(query="SOLID là gì?", safe_chunks=[chunk]))
    sentence, = generated.draft_sentences
    assert sentence.text == expected
    assert sentence.cited_chunk_ids == ([chunk.chunk_id] if labels else [])

    result = await verify_a(VerifyAInput(
        draft_sentences=[DraftSentenceWithCitations(**sentence.model_dump())],
        source_chunks=[RetrievedChunk(
            **chunk.model_dump(), document_id=uuid4(), rerank_score=0.9,
        )],
        tool_result_literal=None,
    ))
    assert result.literal_number_match is numbers_match
    assert result.all_cited is bool(labels)


def test_numeric_citation_matches_the_second_structured_label():
    assert generation._strip_trailing_citations("Container nhẹ. [2]", ["c2"]) == "Container nhẹ."
    assert generation._strip_trailing_citations("Container nhẹ. [1] [2]", ["c1", "c2"]) == "Container nhẹ."
    assert generation._strip_trailing_citations("Container nhẹ. [1] [2]", ["c1"]) == "Container nhẹ. [1] [2]"
