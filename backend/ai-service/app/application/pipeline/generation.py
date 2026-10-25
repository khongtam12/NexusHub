

from __future__ import annotations

import json

from app.application.ports.pipeline import get_pipeline_dependencies
from app.application.pipeline.context_compiler import CORE_SYSTEM_PROMPT_VERSION, compile_context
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


def _compile(data: DraftGenerationInput) -> CompiledContext:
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
            model_profile_id=data.model_profile_id,
        ),
        budget=data.context_budget,
    )


def _build_prompt(data: DraftGenerationInput) -> tuple[str, dict[str, object]]:
    """Compatibility helper used by tests and callers inspecting the prompt."""

    compiled = _compile(data)
    return compiled.prompt, compiled.chunk_labels


async def run(data: DraftGenerationInput) -> DraftGenerationOutput:
    compiled = _compile(data)
    raw = await get_pipeline_dependencies().llm.generate_draft(compiled.prompt, _RESPONSE_SCHEMA)
    parsed = json.loads(raw)
    sentences = [
        DraftSentence(
            text=s["text"],
            cited_chunk_ids=[
                compiled.chunk_labels[label]
                for label in s.get("cited_chunk_ids") or []
                if label in compiled.chunk_labels
            ],
        )
        for s in parsed.get("draft_sentences", [])
    ]
    return DraftGenerationOutput(draft_sentences=sentences, context_metadata=compiled.metadata)
