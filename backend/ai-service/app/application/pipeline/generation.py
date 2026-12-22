

from __future__ import annotations

import json
import re

from app.application.ports.pipeline import get_pipeline_dependencies
from app.application.pipeline.context_compiler import (
    CORE_SYSTEM_PROMPT_VERSION,
    compile_context,
    stable_context_hash,
)
from app.domain.context import CompiledContext, ContextComponentVersions
from app.domain.pipeline.contracts import DraftGenerationInput, DraftGenerationOutput, DraftSentence




_RESPONSE_SCHEMA = {
    "type": "object",
    "properties": {
        "draft_sentences": {
            "type": "array",
            "items": {
                "type": "object",
                "properties": {
                    "text": {"type": "string"},
                    "cited_chunk_ids": {"type": "array", "items": {"type": "string"}},
                },
                "required": ["text", "cited_chunk_ids"],
                "additionalProperties": False,
            },
        },
    },
    "required": ["draft_sentences"],
    "additionalProperties": False,
}

# The generator occasionally repeats its structured citations at the end of text.
_TRAILING_CITATIONS = re.compile(r"(?:[ \t]*\[c[1-9][0-9]*\])+[ \t]*(?=[.!?…]?\s*\Z)")
_CITATION_LABEL = re.compile(r"\[(c[1-9][0-9]*)\]")
# Some models render c1 as [1]. Only treat bare numbers as citations when
# they follow completed prose and match the structured source labels exactly.
_TRAILING_NUMERIC_CITATIONS = re.compile(
    r"(?<=[.!?…])[ \t]+(?:\[[1-9][0-9]*\][ \t]*)+(?=\s*\Z)"
)
_NUMERIC_CITATION_LABEL = re.compile(r"\[([1-9][0-9]*)\]")


def _strip_trailing_citations(text: str, cited_labels: list[str]) -> str:
    match = _TRAILING_CITATIONS.search(text)
    if match and set(_CITATION_LABEL.findall(match.group())) <= set(cited_labels):
        # Citation IDs stay in the structured field; only remove their duplicate in prose.
        return (text[:match.start()] + text[match.end():]).rstrip()
    numeric = _TRAILING_NUMERIC_CITATIONS.search(text)
    if numeric and {
        f"c{number}" for number in _NUMERIC_CITATION_LABEL.findall(numeric.group())
    } <= set(cited_labels):
        return text[:numeric.start()].rstrip()
    return text


def _compile(data: DraftGenerationInput) -> CompiledContext:
    dependencies = get_pipeline_dependencies()
    knowledge_versions = sorted({
        chunk.index_version for chunk in data.safe_chunks if chunk.index_version
    })
    return compile_context(
        query=data.query,
        safe_chunks=data.safe_chunks,
        persona=data.bot_persona or "trợ lý CSKH thân thiện, ngắn gọn",
        tenant_instructions=data.tenant_instructions,
        policy_summary=data.policy_summary,
        recent_messages=data.recent_messages,
        versions=ContextComponentVersions(
            system_prompt_version=CORE_SYSTEM_PROMPT_VERSION,
            business_prompt_version_id=data.prompt_version_id,
            policy_version_id=data.policy_version_id,
            knowledge_index_versions=knowledge_versions,
            knowledge_generation_id=data.knowledge_generation_id,
            model_profile_id=data.model_profile_id,
        ),
        budget=data.context_budget,
        token_counter=dependencies.token_counter,
    )


def _build_prompt(data: DraftGenerationInput) -> tuple[str, dict[str, object]]:
    """Compatibility helper used by tests and callers inspecting the prompt."""

    compiled = _compile(data)
    return compiled.prompt, compiled.chunk_labels


async def run(data: DraftGenerationInput) -> DraftGenerationOutput:
    compiled = _compile(data)
    llm_response = await get_pipeline_dependencies().llm.generate_draft(
        compiled.prompt, _RESPONSE_SCHEMA
    )
    actual_versions = compiled.metadata.component_versions.model_copy(
        update={"model_profile_id": f"{llm_response.provider}:{llm_response.model}"}
    )
    actual_metadata = compiled.metadata.model_copy(update={
        "prompt_hash": stable_context_hash(compiled.prompt, actual_versions),
        "component_versions": actual_versions,
        "actual_input_tokens": llm_response.input_tokens,
        "actual_output_tokens": llm_response.output_tokens,
    })
    parsed = json.loads(llm_response.text)
    sentences: list[DraftSentence] = []
    for s in parsed.get("draft_sentences", []):
        cited_labels = [
            label for label in s.get("cited_chunk_ids") or []
            if label in compiled.chunk_labels
        ]
        text = _strip_trailing_citations(s["text"], cited_labels)
        if text.strip():
            sentences.append(DraftSentence(
                text=text,
                cited_chunk_ids=[compiled.chunk_labels[label] for label in cited_labels],
            ))
    return DraftGenerationOutput(draft_sentences=sentences, context_metadata=actual_metadata)
