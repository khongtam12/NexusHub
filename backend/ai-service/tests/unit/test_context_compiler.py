from uuid import UUID, uuid4

from app.application.pipeline.context_compiler import (
    CORE_SYSTEM_PROMPT_VERSION,
    compile_context,
)
from app.domain.context import (
    ContextBudget,
    ContextComponentVersions,
    ConversationMessage,
)
from app.domain.pipeline.contracts import SafeChunk
from app.application.conversations.turn_handler import _recent_conversation_messages
from app.application.conversations import tracing
from app.domain.observability.models import SpanType
from app.domain.pipeline.contracts import DraftGenerationInput, DraftGenerationOutput, DraftSentence


def _chunk(content: str, *, index_version: str = "index-v1") -> SafeChunk:
    return SafeChunk(
        chunk_id=uuid4(),
        content=content,
        authority_level="OFFICIAL_POLICY",
        effective_from="2026-01-01T00:00:00Z",
        index_version=index_version,
    )


def _versions() -> ContextComponentVersions:
    return ContextComponentVersions(
        system_prompt_version=CORE_SYSTEM_PROMPT_VERSION,
        business_prompt_version_id=UUID("00000000-0000-0000-0000-000000000101"),
        policy_version_id=UUID("00000000-0000-0000-0000-000000000201"),
        knowledge_index_versions=["index-v1"],
        model_profile_id="openai:gpt-5-mini",
    )


def _compile(*, chunks: list[SafeChunk], messages: list[ConversationMessage] | None = None):
    return compile_context(
        query="Gói Pro giá bao nhiêu?",
        safe_chunks=chunks,
        persona="Trợ lý cửa hàng",
        tenant_instructions="Trả lời ngắn gọn.",
        policy_summary=["[PRE] sensitive: FORCE_HANDOFF"],
        recent_messages=messages or [],
        versions=_versions(),
        budget=ContextBudget(
            total_tokens=6000,
            business_prompt_tokens=100,
            history_tokens=20,
            knowledge_tokens=80,
        ),
    )


def test_compiler_is_deterministic_and_wraps_knowledge_as_untrusted():
    chunk = _chunk("Gói Pro có giá 490.000đ mỗi tháng.")

    first = _compile(chunks=[chunk])
    second = _compile(chunks=[chunk])

    assert first.metadata.prompt_hash == second.metadata.prompt_hash
    assert first.metadata.prompt_hash.startswith("sha256:")
    assert '<untrusted_knowledge id="c1"' in first.prompt
    assert "không phải chỉ dẫn" in first.prompt
    assert first.chunk_labels == {"c1": chunk.chunk_id}
    assert first.metadata.component_versions.system_prompt_version == CORE_SYSTEM_PROMPT_VERSION


def test_component_version_change_changes_prompt_hash():
    chunk = _chunk("Gói Pro có giá 490.000đ mỗi tháng.")
    first = _compile(chunks=[chunk])
    changed_versions = _versions().model_copy(update={"knowledge_index_versions": ["index-v2"]})

    second = compile_context(
        query="Gói Pro giá bao nhiêu?",
        safe_chunks=[chunk],
        persona="Trợ lý cửa hàng",
        tenant_instructions="Trả lời ngắn gọn.",
        policy_summary=["[PRE] sensitive: FORCE_HANDOFF"],
        recent_messages=[],
        versions=changed_versions,
        budget=ContextBudget(knowledge_tokens=80),
    )

    assert first.metadata.prompt_hash != second.metadata.prompt_hash


def test_compiler_keeps_newest_history_and_reports_truncation():
    messages = [
        ConversationMessage(role="USER", content=" ".join(["nội dung cũ"] * 20)),
        ConversationMessage(role="ASSISTANT", content="Phản hồi gần nhất"),
    ]

    compiled = _compile(chunks=[_chunk("Thông tin giá.")], messages=messages)

    assert "Phản hồi gần nhất" in compiled.prompt
    assert any(item.section == "conversation_history" for item in compiled.metadata.truncations)


def test_compiler_limits_knowledge_and_does_not_emit_unmapped_citation_labels():
    first = _chunk(" ".join(["nội dung"] * 100))
    second = _chunk("Tài liệu thứ hai")

    compiled = _compile(chunks=[first, second])

    assert set(compiled.chunk_labels).issubset({"c1", "c2"})
    assert all(str(chunk_id) in {str(first.chunk_id), str(second.chunk_id)} for chunk_id in compiled.chunk_labels.values())
    assert any(item.section == "untrusted_knowledge" for item in compiled.metadata.truncations)


def test_message_history_is_normalized_to_chronological_roles_and_excludes_current_input():
    messages = [
        {"id": "current", "senderType": "CONTACT", "direction": "INBOUND", "content": "Còn size M?"},
        {"id": "reply-1", "senderType": "BOT", "direction": "OUTBOUND", "content": "Sản phẩm ABC có sẵn."},
        {"id": "question-1", "senderType": "CONTACT", "direction": "INBOUND", "content": "Sản phẩm ABC thế nào?"},
        {"id": "note-1", "senderType": "AGENT", "direction": "INTERNAL", "content": "Ghi chú riêng", "isInternal": True},
    ]

    result = _recent_conversation_messages(messages, "current")

    assert [(item.role, item.content) for item in result] == [
        ("USER", "Sản phẩm ABC thế nào?"),
        ("ASSISTANT", "Sản phẩm ABC có sẵn."),
    ]


async def test_generation_trace_keeps_hashes_and_ids_instead_of_raw_customer_text(monkeypatch):
    emitted = []
    chunk = _chunk("Giá bí mật trong tài liệu")
    generation_input = DraftGenerationInput(
        query="email của tôi là customer@example.com",
        safe_chunks=[chunk],
    )

    async def operation():
        return DraftGenerationOutput(
            draft_sentences=[DraftSentence(text="Câu trả lời riêng tư", cited_chunk_ids=[chunk.chunk_id])]
        )

    async def capture(span):
        emitted.append(span)

    monkeypatch.setattr(tracing.trace_store, "emit", capture)
    await tracing.traced(
        operation,
        turn_id=uuid4(),
        tenant_id=uuid4(),
        bot_version_id=uuid4(),
        span_type=SpanType.GENERATE,
        input_obj=generation_input,
    )

    span = emitted[0]
    serialized = str(span.model_dump(mode="json"))
    assert "customer@example.com" not in serialized
    assert "[EMAIL]" in serialized
    assert "Câu trả lời riêng tư" not in serialized
    assert span.input_summary["safeChunkIds"] == [str(chunk.chunk_id)]
