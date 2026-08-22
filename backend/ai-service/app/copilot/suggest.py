"""Epic 5.1 — Copilot suggest API (knowledge-feature-plan-v0.1.md Epic 5.1).

Gap thật đã nêu lúc phân tích: pipeline hiện tại (orchestrator.py) chỉ có
đúng 1 lối vào — Redis event từ tin nhắn khách (§2.1 api-contract-v0.1.md).
Không có đường HTTP đồng bộ cho agent đang gõ trả lời cần gợi ý. Module này
mở lối vào thứ 2, KHÔNG sửa orchestrator.py.

Quyết định thiết kế (không hỏi lại người dùng — lý do đủ rõ để tự quyết,
rủi ro thấp vì đây là module cộng thêm hoàn toàn mới, không đụng pipeline
khách hàng đang chạy):

1. **Tái dùng đủ retrieval + guardrail_mid + generation + verify A/B/C**,
   KHÔNG rút gọn để nhanh hơn. Lý do: gợi ý Copilot có thể được agent copy
   thẳng gửi cho khách — rủi ro bịa/sai giống hệt track INFO của khách hàng,
   không có lý do để verify lỏng hơn.
2. **Bỏ hẳn**: guardrail_pre (input là câu hỏi/nội dung agent tự gõ hoặc
   trích từ hội thoại đã qua guardrail_pre lúc vào hệ thống — không phải
   input thô chưa lọc), escalation ladder (không có "leo thang" cho API
   đồng bộ — không confident thì trả `confident=false`, agent tự quyết định
   tiếp), gửi message/handoff (Copilot không tự gửi gì, chỉ trả gợi ý).
3. **visibility_allowed mở rộng `["PUBLIC", "INTERNAL"]`** (khác track INFO
   của khách hàng chỉ `["PUBLIC"]`) — agent được phép thấy tài liệu nội bộ,
   đúng đúng vai trò Copilot của Intercom.
4. Không ghi `CitationRecord`/`HandoffRecord` — dữ liệu đó gắn với
   turn_id/task_id của 1 lượt hội thoại thật (schema đã định), gọi Copilot
   không có turn/task nào cả. Nếu sau này cần đo hiệu suất riêng cho
   Copilot, đó là quyết định mới, không tự mở rộng ở đây.
"""

from __future__ import annotations

import asyncio
from datetime import datetime, timezone
from uuid import UUID

from pydantic import BaseModel

from app.pipeline import generation, guardrail_mid, retrieval, verification
from app.schemas.entities import VerifierVerdict
from app.schemas.pipeline_io import (
    DraftGenerationInput,
    DraftSentenceWithCitations,
    GuardrailMidChunk,
    GuardrailMidInput,
    RetrievalInput,
    SafeChunk,
    VerifyAInput,
    VerifyBInput,
    VerifyCInput,
)
from seed_data.confidence_thresholds import CONFIDENCE_THRESHOLDS_DEFAULT_CONSERVATIVE


class CopilotCitation(BaseModel):
    chunk_id: UUID
    document_id: UUID


class CopilotSuggestion(BaseModel):
    confident: bool
    suggestion: str | None = None
    citations: list[CopilotCitation] = []


def _unconfident() -> CopilotSuggestion:
    return CopilotSuggestion(confident=False)


async def suggest(query: str, tenant_id: UUID) -> CopilotSuggestion:
    retrieval_output = await retrieval.run(
        RetrievalInput(
            query=query,
            tenant_id=tenant_id,
            visibility_allowed=["PUBLIC", "INTERNAL"],
            owner_id=None,
            now_ts=datetime.now(timezone.utc).isoformat(),
            max_reformulate=0,
            # B0.5 (knowledge-b0-index-sync-fix-plan-v0.1.md §4) -- trước B0
            # đây không lọc theo kênh gì cả, nên Copilot thấy mọi content có
            # finEnabled=true bất kể copilotEnabled. Giờ đúng ranh giới của nó.
            channel="copilot",
        )
    )
    if not retrieval_output.chunks:
        return _unconfident()

    gm_output = await guardrail_mid.run(
        GuardrailMidInput(
            chunks=[GuardrailMidChunk(chunk_id=c.chunk_id, content=c.content) for c in retrieval_output.chunks]
        )
    )
    if not gm_output.safe_chunk_ids:
        return _unconfident()

    chunks_by_id = {c.chunk_id: c for c in retrieval_output.chunks}
    safe_ids = set(gm_output.safe_chunk_ids)
    safe_chunks = [
        SafeChunk(
            chunk_id=c.chunk_id,
            content=c.content,
            authority_level=c.authority_level,
            effective_from=c.effective_from,
            effective_to=c.effective_to,
        )
        for c in retrieval_output.chunks
        if c.chunk_id in safe_ids
    ]

    gen_output = await generation.run(DraftGenerationInput(query=query, safe_chunks=safe_chunks, bot_persona=None))
    if not gen_output.draft_sentences:
        return _unconfident()

    va_output = await verification.verify_a(
        VerifyAInput(
            draft_sentences=[
                DraftSentenceWithCitations(text=s.text, cited_chunk_ids=s.cited_chunk_ids)
                for s in gen_output.draft_sentences
            ],
            source_chunks=retrieval_output.chunks,
            tool_result_literal=None,
        )
    )

    async def _verify_one(sentence):
        source_text = " ".join(
            chunks_by_id[cid].content for cid in sentence.cited_chunk_ids if cid in chunks_by_id
        )
        return await verification.verify_b(VerifyBInput(claim=sentence.text, source_text=source_text))

    verify_b_results = await asyncio.gather(*[_verify_one(s) for s in gen_output.draft_sentences])

    threshold = CONFIDENCE_THRESHOLDS_DEFAULT_CONSERVATIVE["ANSWERABILITY"]
    vc_output = await verification.verify_c(
        VerifyCInput(
            query=query,
            top_chunk_rerank_score=retrieval_output.chunks[0].rerank_score,
            threshold=threshold,
            generated_answer_variants=None,
        )
    )

    # Cùng luật chấp nhận với orchestrator.py::_process_info_task — không
    # nới lỏng (lý do §1 docstring trên).
    if (
        not vc_output.answerable
        or any(v.verdict == VerifierVerdict.CONFLICTING for v in verify_b_results)
        or not (
            va_output.all_cited
            and va_output.citation_ids_valid
            and va_output.literal_number_match
            and va_output.all_sources_in_date
        )
    ):
        return _unconfident()

    supported = [
        (s, v)
        for s, v in zip(gen_output.draft_sentences, verify_b_results, strict=True)
        if v.verdict == VerifierVerdict.SUPPORTED
    ]
    if not supported:
        return _unconfident()

    text = " ".join(s.text for s, _ in supported)
    citations = [
        CopilotCitation(chunk_id=cid, document_id=chunks_by_id[cid].document_id)
        for s, _ in supported
        for cid in s.cited_chunk_ids
        if cid in chunks_by_id
    ]
    return CopilotSuggestion(confident=True, suggestion=text, citations=citations)
