"""app/orchestrator.py — build-plan-v0.1.md Phase 4 task 4.2 (+ 4.3 trace
wiring, + 4.4 handoff). Ghép track INFO thành 1 lượt chạy thật theo
phase4-orchestrator-plan-v0.1.md + api-contract-v0.1.md §1/§4.

Scope (phase4-orchestrator-plan-v0.1.md §2): chỉ track INFO (use case
#1-3, §4.4 Retrieval). track=read/action mà Router trả về (nếu có) không có
executor ở M3.1 (§4.5 chưa code, thuộc M3.2/M3.3) — orchestrator không
crash, escalate đúng TASK đó (không escalate cả lượt nếu còn task info khác
trả lời được), ghi rõ lý do "chưa hỗ trợ ở v0.1".

Persistence (phase4-orchestrator-plan-v0.1.md §1, quyết định (b), xác nhận
2026-08-18): Turn/Task/Citation chỉ tồn tại trong biến Python suốt 1 lượt xử
lý, không ghi DB — `open_tasks` luôn `[]`. `bot_version` đọc qua
`app.bot_version.get_active_bot_version()` (seed_data demo, không phải DB
row) — sửa persistence thật ở M3.2 chỉ cần đổi bên trong hàm đó, không đụng
file này.

Trace: tập trung emit ở đây (quyết định 2026-08-18, không rải trong từng
pipeline module) — mọi module pipeline (retrieval.py, verification.py,...)
giữ nguyên thuần, không biết turn_id/task_id/bot_version_id.

2 chỗ gộp span so với hợp đồng gốc §4 (retrieval.py::run() và
assembler.py::run() đều là 1 hàm nguyên khối từ Phase 2/1, không lộ ranh
giới nội bộ giữa search/rerank hay consistency-check/render): emit 1 span
RETRIEVAL (không tách RERANK riêng) và 1 span ASSEMBLER (không tách RENDER
riêng). Sửa nếu sau này cần đo riêng latency/cost của rerank hoặc render —
đòi hỏi tách lại chữ ký hàm của 2 module đó trước.

Gap X-Tenant-Id (phát hiện 2026-08-18 khi wiring, không có trong
api-contract-v0.1.md — doc đó viết trước khi nhánh `dev` merge auth
work vào): `GET /conversations/{id}` và `GET /contacts/{id}` giờ bắt buộc
header `X-Tenant-Id`, phá đúng trình tự doc thiết kế (gọi conversation
trước để SUY RA tenant qua contact). v0.1 chỉ có đúng 1 tenant demo
(scope-v0.1.md §5) nên biết tenant_id ngay từ đầu là an toàn — xem
app/clients/external_services.py docstring. Không tổng quát hoá được cho
v0.2 đa tenant, cần bên platform mở một đường xác thực service-to-service
thật.

Escalation ladder cho track=info (đọc app/pipeline/escalation.py trước khi
sửa phần này): với mọi GateResult thất bại, `next_rung()` đi
RETRY_REFORMULATE -> HEDGE -> (CLARIFY tự động bị bỏ qua, vì không có gate
info nào của v0.1 set `reason="missing_slot"`) -> PARTIAL -> HANDOFF — hoàn
toàn tất định, không phụ thuộc nội dung. v0.1 không có bước sinh nội dung
riêng cho HEDGE/CLARIFY (chưa có module nào làm việc đó) nên hành vi thật
sự chỉ có 2 nhánh: còn ít nhất 1 câu `SUPPORTED` -> dùng làm câu trả lời
(kèm câu rào đón nếu không phải mọi câu đều `SUPPORTED` — đúng tinh thần
"hedge" dùng chính nội dung đã verify được, không cần lời gọi model riêng);
không còn câu nào -> escalate hẳn task đó. `next_rung()` vẫn được gọi thật
(không bypass) để có tên nấc chính xác ghi vào lý do/gói bàn giao.
"""

from __future__ import annotations

import asyncio
import logging
from dataclasses import dataclass
from datetime import datetime, timezone
from typing import Any
from uuid import UUID, uuid4

import httpx
from pydantic import BaseModel
from app.config import settings


from app.bot_version import BotVersionConfig, get_active_bot_version
from app.clients import analytics_store, external_services, llm_gateway, trace
from app.clients.llm_gateway import Role
from app.pipeline import (
    assembler,
    escalation,
    generation,
    guardrail_mid,
    guardrail_pre,
    policy,
    retrieval,
    router,
    verification,
)
from app.pipeline.assembler import AssemblerConsistencyError
from app.schemas.entities import SpanType, TaskStatus, Track, TraceSpan, VerifierVerdict, VisibilityMode
from app.schemas.pipeline_io import (
    AssemblerInput,
    CitationForAssembly,
    DraftGenerationInput,
    DraftSentenceWithCitations,
    GateResult,
    GuardrailMidChunk,
    GuardrailMidInput,
    GuardrailPreInput,
    LadderAction,
    PolicyAction,
    PolicyCheckPostInput,
    PolicyCheckPreInput,
    RetrievalInput,
    RetrievedChunk,
    RouterExample,
    RouterInput,
    RoutedTask,
    SafeChunk,
    TaskResultForAssembly,
    VerifyAInput,
    VerifyBInput,
    VerifyCInput,
)
from seed_data.confidence_thresholds import CONFIDENCE_THRESHOLDS_DEFAULT_CONSERVATIVE
from seed_data.demo_tenant import DEMO_TENANT_ID
from seed_data.tools_mock import ROUTER_EXAMPLES, TOOL_MOCK_DATA
from app.clients import process_events
from app.clients.process_events import ProcessEventType, emit_event


logger = logging.getLogger(__name__)


def _now() -> datetime:
    return datetime.now(timezone.utc)


def _dump(value: Any) -> dict[str, Any] | None:
    if value is None:
        return None
    if isinstance(value, BaseModel):
        return value.model_dump(mode="json")
    if isinstance(value, dict):
        return value
    return {"value": str(value)}


async def _traced(
    fn,
    *,
    turn_id: UUID,
    tenant_id: UUID,
    bot_version_id: UUID,
    span_type: SpanType,
    input_obj: Any,
    task_id: UUID | None = None,
    model_used: str | None = None,
):
    started = _now()
    result = await fn()
    await trace.emit(
        TraceSpan(
            id=uuid4(),
            turn_id=turn_id,
            task_id=task_id,
            tenant_id=tenant_id,
            bot_version_id=bot_version_id,
            span_type=span_type,
            input_summary=_dump(input_obj),
            output_summary=_dump(result),
            model_used=model_used,
            latency_ms=int((_now() - started).total_seconds() * 1000),
            started_at=started,
        )
    )
    return result


async def _advance_rung(
    gate_result: GateResult, current: LadderAction | None, steps: int, max_clarification_turns: int
) -> LadderAction:
    rung = current
    for _ in range(steps):
        rung = await escalation.next_rung(
            gate_result,
            rung,
            Track.INFO,
            clarification_count=0,
            max_clarification_turns=max_clarification_turns,
        )
    return rung


@dataclass
class _TaskOutcome:
    result: TaskResultForAssembly
    reason: str | None
    sources: list[str]


async def _process_info_task(
    task: RoutedTask,
    task_id: UUID,
    redacted_text: str,
    turn_id: UUID,
    bot_version: BotVersionConfig,
    tenant_id: UUID,
) -> _TaskOutcome:
    VERIFY_B_CONCURRENCY = 4
    bvid = bot_version.id

    query = task.query or redacted_text
    limits = bot_version.runtime_limits

    def _escalated(reason: str, sources: list[str] | None = None) -> _TaskOutcome:
        return _TaskOutcome(
            result=TaskResultForAssembly(
                task_id=task_id, status=TaskStatus.ESCALATED.value, result_or_hedge="", citations=[]
            ),
            reason=reason,
            sources=sources or [],
        )

    async def _escalate_via_ladder(reason: str, sources: list[str] | None = None) -> _TaskOutcome:
        final_rung = await _advance_rung(
            GateResult(passed=False, reason=reason), None, 4, limits.max_clarification_turns
        )
        logger.info("task %s escalated: reason=%s final_rung=%s", task_id, reason, final_rung.value)
        return _escalated(reason, sources)

    # Policy pre-check (§4.7) — v0.1 policy_rules=[] luôn ALLOW, vẫn nối đúng
    # hợp đồng (real rule matching để dành khi tenant thật có rule, policy.py).
    policy_pre_input = PolicyCheckPreInput(task=task, policy_rules=bot_version.policy_rules)
    policy_pre = await _traced(
        lambda: policy.check_pre(policy_pre_input),
        turn_id=turn_id,
        tenant_id=tenant_id,
        bot_version_id=bvid,
        span_type=SpanType.POLICY_CHECK,
        input_obj={"stage": "pre", **(_dump(policy_pre_input) or {})},
        task_id=task_id,
    )
    if policy_pre.action != PolicyAction.ALLOW:
        return await _escalate_via_ladder(f"policy_pre_{policy_pre.action.value}")

    now_ts = _now().isoformat()
    retrieval_input = RetrievalInput(
        query=query,
        tenant_id=tenant_id,
        # B1.0 (knowledge-b1-backend-prep-plan-v0.1.md §11.4) -- nới từ
        # ["PUBLIC"]: theo ngữ nghĩa Intercom, Internal article/Snippet bật
        # Fin VẪN được dùng trả lời khách ("Internal" chỉ nghĩa là không lên
        # Help Center công khai). Cổng thật chặn/cho là channel="fin" ở dưới
        # (B0.5) -- visibility ở đây chỉ còn chặn AGENT_ONLY (dormant, không
        # ai dùng qua flow thật) khỏi lọt vào track khách hàng.
        visibility_allowed=["PUBLIC", "INTERNAL"],
        owner_id=None,
        now_ts=now_ts,
        max_reformulate=limits.max_retrieval_reformulate,
        # B0.5 -- track khách hàng = kênh Fin AI Agent.
        channel="fin",
    )
    await emit_event(task.conversation_id if hasattr(task, 'conversation_id') else "?",
                     ProcessEventType.STEP,
                     step="Đang tìm kiếm tài liệu liên quan...")
    retrieval_output = await _traced(
        lambda: retrieval.run(retrieval_input),
        turn_id=turn_id,
        tenant_id=tenant_id,
        bot_version_id=bvid,
        span_type=SpanType.RETRIEVAL,
        input_obj=retrieval_input,
        task_id=task_id,
    )
    await emit_event(task.conversation_id if hasattr(task, 'conversation_id') else "unknown",
                     ProcessEventType.STEP,
                     step="Đang kiểm chứng thông tin...")

    sources = [str(c.document_id) for c in retrieval_output.chunks]

    if not retrieval_output.chunks:
        return await _escalate_via_ladder("no_chunks_retrieved", sources)

    gm_input = GuardrailMidInput(
        chunks=[GuardrailMidChunk(chunk_id=c.chunk_id, content=c.content) for c in retrieval_output.chunks]
    )
    gm_output = await _traced(
        lambda: guardrail_mid.run(gm_input),
        turn_id=turn_id,
        tenant_id=tenant_id,
        bot_version_id=bvid,
        span_type=SpanType.GUARDRAIL_MID,
        input_obj=gm_input,
        task_id=task_id,
    )
    if not gm_output.safe_chunk_ids:
        # api-contract §4.4a: mọi chunk bị flag -> coi như answerable=false, thẳng thang leo.
        return await _escalate_via_ladder("all_chunks_flagged_injection", sources)

    chunks_by_id: dict[UUID, RetrievedChunk] = {c.chunk_id: c for c in retrieval_output.chunks}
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
    logger.info(
        "safe_chunks count=%d (after guardrail_mid) task_id=%s",
        len(safe_chunks), task_id,
    )

    gen_input = DraftGenerationInput(query=query, safe_chunks=safe_chunks, bot_persona=None)
    generator_model = llm_gateway.ROLE_CONFIG[Role.GENERATOR][1]
    gen_output = await _traced(
        lambda: generation.run(gen_input),
        turn_id=turn_id,
        tenant_id=tenant_id,
        bot_version_id=bvid,
        span_type=SpanType.GENERATE,
        input_obj=gen_input,
        task_id=task_id,
        model_used=generator_model,
    )
    if not gen_output.draft_sentences:
        return await _escalate_via_ladder("empty_draft", sources)

    va_input = VerifyAInput(
        draft_sentences=[
            DraftSentenceWithCitations(text=s.text, cited_chunk_ids=s.cited_chunk_ids)
            for s in gen_output.draft_sentences
        ],
        source_chunks=retrieval_output.chunks,
        tool_result_literal=None,
    )
    va_output = await _traced(
        lambda: verification.verify_a(va_input),
        turn_id=turn_id,
        tenant_id=tenant_id,
        bot_version_id=bvid,
        span_type=SpanType.VERIFY_A,
        input_obj=va_input,
        task_id=task_id,
    )

    verifier_model = llm_gateway.ROLE_CONFIG[Role.VERIFIER][1]
    verify_b_sem = asyncio.Semaphore(VERIFY_B_CONCURRENCY)

    async def _verify_one(sentence):
        # source_text = " ".join(
        #     chunks_by_id[cid].content for cid in sentence.cited_chunk_ids if cid in chunks_by_id
        # )
        # source_text = " ".join(c.content for c in safe_chunks)
        source_text = " ".join(
            chunks_by_id[cid].content
            for cid in sentence.cited_chunk_ids
            if cid in chunks_by_id
        )
        vb_input = VerifyBInput(claim=sentence.text, source_text=source_text)
        async with verify_b_sem:
            return await _traced(
            lambda: verification.verify_b(vb_input),
            turn_id=turn_id,
            tenant_id=tenant_id,
            bot_version_id=bvid,
            span_type=SpanType.VERIFY_B,
            input_obj=vb_input,
            task_id=task_id,
            model_used=verifier_model,
        )

    # §4.6 Tầng B: gọi tuần tự (sequential) để tránh lỗi 429 rate-limit của Gemini Free Tier.
    # Mỗi câu cách nhau 0.3s → tối đa ~3 RPM thực tế, an toàn dưới ngưỡng 15 RPM.
    verify_b_results = []
    for _s in gen_output.draft_sentences:
        _res = await _verify_one(_s)
        logger.info(
            "verify_b sentence=%r verdict=%s reason=%s",
            _s.text[:60], _res.verdict, (_res.reason or "")[:80],
        )
        verify_b_results.append(_res)
        await asyncio.sleep(0.3)

    # knowledge-epic34-ai-persistence-plan-v0.1.md §2.2 -- 1 dòng citation
    # cho mỗi (chunk, verdict) thực sự đã verify, bất kể task cuối cùng
    # DONE hay ESCALATED (đúng lý do đã nêu: Epic 4 cần biết cả trường hợp
    # không trả lời được, không chỉ lượt thành công). Ghi tại các điểm
    # return bên dưới (task_status đã biết ở đó) -- không ghi ở đây vì
    # task_status còn chưa xác định.
    async def _record_citations(task_status: str) -> None:
        for sentence, verdict in zip(gen_output.draft_sentences, verify_b_results, strict=True):
            for cid in sentence.cited_chunk_ids:
                chunk = chunks_by_id.get(cid)
                if chunk is None:
                    continue
                await analytics_store.record_citation(
                    analytics_store.CitationRecord(
                        id=uuid4(),
                        turn_id=turn_id,
                        task_id=task_id,
                        tenant_id=tenant_id,
                        query=query,
                        chunk_id=cid,
                        document_id=chunk.document_id,
                        verifier_verdict=verdict.verdict.value,
                        task_status=task_status,
                        created_at=_now(),
                    )
                )

    top_score = retrieval_output.chunks[0].rerank_score
    threshold = CONFIDENCE_THRESHOLDS_DEFAULT_CONSERVATIVE["ANSWERABILITY"]
    logger.info(
        "verify_c check: top_rerank_score=%.4f threshold=%.4f task_id=%s",
        top_score, threshold, task_id,
    )
    vc_input = VerifyCInput(
        query=query, top_chunk_rerank_score=top_score, threshold=threshold, generated_answer_variants=None
    )
    vc_output = await _traced(
        lambda: verification.verify_c(vc_input),
        turn_id=turn_id,
        tenant_id=tenant_id,
        bot_version_id=bvid,
        span_type=SpanType.ANSWERABILITY,
        input_obj=vc_input,
        task_id=task_id,
    )
    logger.info(
        "verify_c result: answerable=%s task_id=%s",
        vc_output.answerable, task_id,
    )

    # api-contract §4.6 escalate rule: CONFLICTING ở bất kỳ câu nào -> luôn
    # qua thang leo. Tier A ở đây là tổng hợp cả batch (không per-sentence,
    # quyết định task 1.1) -> fail bất kỳ tiêu chí nào thì fail-closed cả
    # task, không có cách tách "câu nào hỏng" ở tầng này.
    if settings.bypass_verification:
        logger.warning("⚠️ BYPASS_VERIFICATION IS ENABLED. Skipping all verifier checks!")
        supported = [(s, v) for s, v in zip(gen_output.draft_sentences, verify_b_results, strict=True)]
    else:
        if not vc_output.answerable:
            await _record_citations("ESCALATED")
            return await _escalate_via_ladder("unanswerable", sources)
        if any(v.verdict == VerifierVerdict.CONFLICTING for v in verify_b_results):
            await _record_citations("ESCALATED")
            return await _escalate_via_ladder("conflicting_claim", sources)
        if not (
            va_output.all_cited
            and va_output.citation_ids_valid
            and va_output.literal_number_match
            and va_output.all_sources_in_date
        ):
            await _record_citations("ESCALATED")
            return await _escalate_via_ladder("tier_a_failed", sources)

        supported = [
            (s, v)
            for s, v in zip(gen_output.draft_sentences, verify_b_results, strict=True)
            if v.verdict == VerifierVerdict.SUPPORTED
        ]
        if not supported:
            # UNSUPPORTED/NOT_CHECKED trên mọi câu -> escalate cả task (§4.6).
            await _record_citations("ESCALATED")
            return await _escalate_via_ladder("no_supported_sentences", sources)


    is_partial = len(supported) < len(gen_output.draft_sentences)
    result_text = " ".join(s.text for s, _ in supported)
    if is_partial:
        # UNSUPPORTED/NOT_CHECKED chỉ ở MỘT SỐ câu -> giữ lại phần đã verify
        # được, nêu rõ giới hạn (đúng tinh thần "hedge" §8.1 — dùng chính
        # nội dung đã verify, không cần lời gọi model riêng cho câu rào đón).
        result_text += " (Mình chưa xác nhận được toàn bộ chi tiết cho phần này — nếu cần chắc chắn tuyệt đối, bạn có thể hỏi thêm.)"

    policy_post_input = PolicyCheckPostInput(draft_segment=result_text, policy_rules=bot_version.policy_rules)
    policy_post = await _traced(
        lambda: policy.check_post(policy_post_input),
        turn_id=turn_id,
        tenant_id=tenant_id,
        bot_version_id=bvid,
        span_type=SpanType.POLICY_CHECK,
        input_obj={"stage": "post", **(_dump(policy_post_input) or {})},
        task_id=task_id,
    )
    if policy_post.action != PolicyAction.ALLOW:
        await _record_citations("ESCALATED")
        return await _escalate_via_ladder(f"policy_post_{policy_post.action.value}", sources)

    citations = [
        CitationForAssembly(chunk_id=cid, effective_to=chunks_by_id[cid].effective_to)
        for s, _ in supported
        for cid in s.cited_chunk_ids
        if cid in chunks_by_id
    ]
    await _record_citations("DONE")
    return _TaskOutcome(
        result=TaskResultForAssembly(
            task_id=task_id, status=TaskStatus.DONE.value, result_or_hedge=result_text, citations=citations
        ),
        reason=None,
        sources=sources,
    )


# Số lần tối đa AI hỏi lại trước khi chuyển cho nhân viên.
# Ví dụ: MAX=2 → AI hỏi lại lần 1 → lần 2 → lần 3 thất bại → HANDOFF.
_MAX_CLARIFICATION_ATTEMPTS = 2


async def _ask_clarification(
    *,
    conversation_id: str,
    bot_version: BotVersionConfig,
    turn_raw_text: str,
    task_summaries: list[dict[str, Any]],
    turn_id: UUID,
    tenant_id: UUID,
) -> bool:
    """Hỏi lại khách hàng với gợi ý khi AI không tìm được câu trả lời xác thực.

    Trả về True nếu đã gửi clarification (caller không HANDOFF).
    Trả về False nếu đã vượt quá số lần tối đa → caller cần HANDOFF.
    Dùng Redis counter `ai:clarify_count:{conversation_id}` để theo dõi số lần."""
    # Tăng counter và kiểm tra giới hạn
    count = await process_events.increment_clarification_count(conversation_id)
    logger.info(
        "clarification attempt %d/%d for conversation_id=%s",
        count, _MAX_CLARIFICATION_ATTEMPTS, conversation_id,
    )
    if count > _MAX_CLARIFICATION_ATTEMPTS:
        # Đã hỏi lại đủ số lần, báo caller cần HANDOFF
        await process_events.reset_clarification_count(conversation_id)
        return False

    # Thu thập các chủ đề từ chunk nguồn đã tìm thấy qua task_summaries
    all_sources: list[dict] = []
    for s in task_summaries:
        all_sources.extend(s.get("sources") or [])

    # Tạo danh sách gợi ý từ tiêu đề tài liệu / query của task
    seen: set[str] = set()
    suggestions: list[str] = []
    for s in task_summaries:
        q = s.get("query", "").strip()
        if q and q not in seen:
            seen.add(q)
            suggestions.append(q)
    # Nếu không có query từ tasks, dùng tên tài liệu từ sources
    if not suggestions:
        for src in all_sources[:3]:
            title = src.get("title") or src.get("document_id", "")
            if title and title not in seen:
                seen.add(title)
                suggestions.append(title)

    remaining = _MAX_CLARIFICATION_ATTEMPTS - count  # số lần còn lại sau lần này
    attempt_note = (
        f" (còn {remaining} lần thử nữa)"
        if remaining > 0 else " (đây là lần cuối trước khi chuyển nhân viên hỗ trợ)"
    )
    suggestion_lines = "\n".join(f"• {hint}" for hint in suggestions[:4]) if suggestions else ""
    clarification_body = (
        f"Tôi chưa tìm được câu trả lời chính xác cho: \"{turn_raw_text}\"{attempt_note}.\n\n"
        "Bạn có thể hỏi lại cụ thể hơn về một trong các chủ đề sau:\n"
        f"{suggestion_lines}\n\n"
        "Hoặc mô tả chi tiết hơn điều bạn muốn biết, tôi sẽ cố hỗ trợ bạn tốt nhất! 😊"
    ) if suggestion_lines else (
        f"Tôi chưa tìm được câu trả lời chính xác cho câu hỏi của bạn{attempt_note}. "
        "Bạn có thể đặt lại câu hỏi cụ thể hơn hoặc bổ sung thêm từ khóa để "
        "tôi tìm kiếm chính xác hơn nhé!"
    )

    await emit_event(conversation_id, ProcessEventType.FAILED, data={"reason": "clarification_requested"})
    await external_services.send_message(
        {
            "conversation_id": conversation_id,
            "direction": "OUTBOUND",
            "sender_type": "BOT",
            "sender_id": str(bot_version.id),
            "message_type": "TEXT",
            "content": clarification_body,
        }
    )
    logger.info(
        "clarification sent (attempt %d/%d) for conversation_id=%s query=%r",
        count, _MAX_CLARIFICATION_ATTEMPTS, conversation_id, turn_raw_text[:60],
    )
    return True


async def _handoff(
    *,
    turn_id: UUID,
    tenant_id: UUID,
    bot_version: BotVersionConfig,
    conversation_id: str,
    turn_raw_text: str,
    reason: str,
    task_summaries: list[dict[str, Any]],
) -> None:
    """api-contract §4.8 + design-criteria §8.3 — gói bàn giao + gửi
    `direction=INTERNAL` (luôn luôn, bất kể visibility_mode — khác quy tắc
    direction của câu trả lời bình thường) + PATCH status khi LIVE."""
    
    # 1. Phát sự kiện kết thúc tiến trình AI thất bại/chuyển tiếp để ẩn indicator ở Widget
    await emit_event(conversation_id, ProcessEventType.FAILED, data={"reason": reason})
    # 2. Việt hóa các mã lỗi kỹ thuật hiển thị cho Agent dễ đọc
    vietnamese_reasons = {
        "unanswerable": "Không tìm thấy câu trả lời có độ tin cậy cao trong tài liệu (Độ khớp thấp).",
        "no_chunks_retrieved": "Không tìm thấy đoạn tài liệu nào liên quan đến câu hỏi.",
        "guardrail_pre_blocked": "Câu hỏi bị chặn bởi bộ lọc an toàn đầu vào.",
        "all_chunks_flagged_injection": "Tài liệu tìm thấy bị nghi ngờ chứa mã độc hại/tấn công prompt.",
        "empty_draft": "Không thể tạo bản nháp câu trả lời từ tài liệu tìm được.",
        "tier_a_failed": "Câu trả lời nháp không đáp ứng tiêu chuẩn kiểm chứng (Tier A).",
        "no_supported_sentences": "Câu trả lời tạo ra không được hỗ trợ bởi tài liệu nguồn.",
        "conflicting_claim": "Tài liệu nguồn chứa thông tin mâu thuẫn nhau.",
        "all_tasks_escalated": "Tất cả các tác vụ phân tích đều yêu cầu chuyển tiếp cho nhân viên.",
        "max_clarification_exceeded": f"Đã hỏi lại khách hàng {_MAX_CLARIFICATION_ATTEMPTS} lần nhưng vẫn không tìm được câu trả lời.",

    }
    
    friendly_reason = vietnamese_reasons.get(reason, reason)
    
    lines = [
        "🚨 [YÊU CẦU BÀN GIAO CHO NHÂN VIÊN]",
        f"👤 Khách hỏi: \"{turn_raw_text}\"",
        f"📝 Lý do bàn giao: {friendly_reason}",
        "\n🔍 Chi tiết phân tích của AI:"
    ]
    for s in task_summaries:
        status_vn = "Chuyển tiếp cho người" if s['status'] == "ESCALATED" else "Đã trả lời"
        reason_vn = vietnamese_reasons.get(s.get("reason"), s.get("reason") or "")
        detail = f" ({reason_vn})" if reason_vn else ""
        lines.append(f"  • Ý định \"{s['query']}\": {status_vn}{detail}")
        
    lines.append(f"\n🤖 Bot Version: {bot_version.id}")
    content = "\n".join(lines)
    send_response = await external_services.send_message(
        {
            "conversation_id": conversation_id,
            "direction": "INTERNAL",
            "sender_type": "BOT",
            "sender_id": str(bot_version.id),
            "message_type": "TEXT",
            "content": content,
        }
    )
    handoff_message_id = (send_response.get("data") or {}).get("id")
    await analytics_store.record_handoff(
        analytics_store.HandoffRecord(
            id=uuid4(),
            turn_id=turn_id,
            conversation_id=conversation_id,
            tenant_id=tenant_id,
            query=turn_raw_text,
            reason=reason,
            handoff_message_id=handoff_message_id,
            created_at=_now(),
        )
    )
    if bot_version.visibility_mode == VisibilityMode.LIVE:
        await external_services.update_conversation_status(
            conversation_id,
            {"toStatus": "PENDING_AGENT", "trigger": "LOW_AI_CONFIDENCE", "reason": reason},
        )

async def handle_turn(conversation_id: str, inbound_message_id: str, turn_raw_text: str, tenant_id_str: str = "") -> None:
    """Entry point called by app.clients.redis_subscriber's debounce flush
    (task 4.1) once per coalesced customer turn."""
    turn_id = uuid4()
    # tenant_id_str từ Redis event (message-service đính kèm khi publish).
    # Nếu rỗng (event cũ chưa có field này) thì fallback dùng DEMO_TENANT_ID
    # và orchestrator sẽ đọc tenantId thật từ response conversation-service.
    if not tenant_id_str:
        tenant_id_str = str(DEMO_TENANT_ID)
    try:
        from uuid import UUID as _UUID
        tenant_id = _UUID(tenant_id_str)
    except ValueError:
        tenant_id = DEMO_TENANT_ID
        tenant_id_str = str(DEMO_TENANT_ID)
    bot_version = get_active_bot_version(tenant_id)
    await emit_event(conversation_id, ProcessEventType.STARTED)

    try:
        conversation_resp = await external_services.get_conversation(conversation_id, tenant_id_str)
    except httpx.HTTPError:
        logger.exception("get_conversation failed for conversation_id=%s", conversation_id)
        return
    conversation = conversation_resp.get("data") or {}

    # Đọc tenantId thật từ response — safety net cho trường hợp Redis event
    # chưa mang tenantId (event từ message cũ) hoặc bị mismatch.
    real_tenant_id_str = conversation.get("tenantId")
    if real_tenant_id_str and real_tenant_id_str != tenant_id_str:
        tenant_id_str = real_tenant_id_str
        try:
            from uuid import UUID as _UUID
            tenant_id = _UUID(real_tenant_id_str)
        except ValueError:
            pass
        bot_version = get_active_bot_version(tenant_id)

    # schema-v0.1.md §4.1.1 rule 2 — kích hoạt bot đảo ngược ở SHADOW.
    required_status = "BOT_HANDLED" if bot_version.visibility_mode == VisibilityMode.LIVE else "AGENT_HANDLED"
    if conversation.get("status") != required_status:
        return  # không phải lượt của bot lúc này — không phải lỗi.

    contact_id = conversation.get("contactId")
    if not contact_id:
        logger.error("conversation %s has no contactId", conversation_id)
        return

    try:
        contact = await external_services.get_contact(contact_id, tenant_id_str)
    except httpx.HTTPError:
        logger.exception("get_contact failed for contact_id=%s", contact_id)
        return

    # §0.2 — ai-service tự đối chiếu tenant, không tin endpoint tự lọc hộ.
    # Không nên xảy ra (contact-service đã filter theo X-Tenant-Id ở server),
    # nếu xảy ra là lỗi dữ liệu/hạ tầng, không phải gate độ tin cậy nội dung
    # — log + bỏ lượt, không cố render câu trả lời từ dữ liệu không tin được.
    if contact.get("tenantId") != tenant_id_str:
        logger.error(
            "tenant mismatch: contact %s tenantId=%s, expected %s",
            contact_id,
            contact.get("tenantId"),
            tenant_id_str,
        )
        return

    # Từ đây trở đi, mọi lỗi bất ngờ (Qdrant/OpenSearch/LLM/message-service
    # chập chờn — không phải gate thất bại có chủ đích, những cái đó đã có
    # đường escalate riêng bên trong _run_pipeline/_process_info_task) phải
    # kết thúc bằng handoff, không phải im lặng biến mất — đúng tinh thần
    # "graceful degradation" (design-criteria §8.1), không dựng tường im
    # lặng cho khách. Phát hiện thiếu lưới an toàn này lúc review sau khi
    # chạy E2E thật (2026-08-18) — trước đó một exception ở bất kỳ đâu giữa
    # guardrail_pre và send_message sẽ chỉ bị `Debouncer.flush()` log rồi
    # nuốt, khách không nhận được gì cả.
    try:
        await _run_pipeline(turn_id, tenant_id, bot_version, conversation_id, contact_id, turn_raw_text)
    except Exception:
        logger.exception(
            "unexpected error running pipeline for turn_id=%s conversation_id=%s", turn_id, conversation_id
        )
        await emit_event(conversation_id, ProcessEventType.FAILED, data={"reason": "system_error"})

        try:
            await _handoff(
                turn_id=turn_id,
                tenant_id=tenant_id,
                bot_version=bot_version,
                conversation_id=conversation_id,
                turn_raw_text=turn_raw_text,
                reason="unexpected_error",
                task_summaries=[],
            )
        except Exception:
            logger.exception(
                "handoff itself failed after unexpected error, turn_id=%s conversation_id=%s",
                turn_id,
                conversation_id,
            )


async def _run_pipeline(
    turn_id: UUID,
    tenant_id: UUID,
    bot_version: BotVersionConfig,
    conversation_id: str,
    contact_id: str,
    turn_raw_text: str,
) -> None:
    # Tránh race condition: Cho widget của khách hàng có đủ thời gian (800ms)
    # để kết nối WebSocket và subscribe phòng chat sau khi nhận conversationId từ API gửi tin nhắn.
    await asyncio.sleep(0.8)

    gp_input = GuardrailPreInput(
        turn_raw_text=turn_raw_text, contact_id=contact_id, tenant_id=tenant_id, rate_limit_counters={}
    )

    gp_output = await _traced(
        lambda: guardrail_pre.run(gp_input),
        turn_id=turn_id,
        tenant_id=tenant_id,
        bot_version_id=bot_version.id,
        span_type=SpanType.GUARDRAIL_PRE,
        input_obj=gp_input,
    )
    if not gp_output.passed:
        await _handoff(
            turn_id=turn_id,
            tenant_id=tenant_id,
            bot_version=bot_version,
            conversation_id=conversation_id,
            turn_raw_text=turn_raw_text,
            reason=gp_output.blocked_reason or "guardrail_pre_blocked",
            task_summaries=[],
        )
        return

    router_examples = [
        RouterExample(bot_version_id=bot_version.id, tool_code=code, sample_text=text)
        for code, texts in ROUTER_EXAMPLES.items()
        for text in texts
    ]
    tool_param_schemas = {code: data["param_schema"] for code, data in TOOL_MOCK_DATA.items()}
    router_input = RouterInput(
        redacted_text=gp_output.redacted_text,
        open_tasks=[],
        bot_version_id=bot_version.id,
        router_examples=router_examples,
        tool_param_schemas=tool_param_schemas,
    )
    router_model = llm_gateway.ROLE_CONFIG[Role.ROUTER][1]
    route_result = await _traced(
        lambda: router.route(router_input),
        turn_id=turn_id,
        tenant_id=tenant_id,
        bot_version_id=bot_version.id,
        span_type=SpanType.ROUTER,
        input_obj=router_input,
        model_used=router_model,
    )
    coverage = await _traced(
        lambda: router.check_coverage(gp_output.redacted_text, route_result.tasks),
        turn_id=turn_id,
        tenant_id=tenant_id,
        bot_version_id=bot_version.id,
        span_type=SpanType.COVERAGE_CHECK,
        input_obj={
            "redacted_text": gp_output.redacted_text,
            "tasks": [t.model_dump(mode="json") for t in route_result.tasks],
        },
        model_used=router_model,
    )

    task_results: list[TaskResultForAssembly] = []
    task_summaries: list[dict[str, Any]] = []
    for task in route_result.tasks:
        task_id = uuid4()
        logger.info(
            "routing task to _process_info_task: track=%s task=%s query=%r tenant_id=%s",
            task.track, task.task, task.query, tenant_id
        )
        if task.track == Track.INFO:
            try:
                outcome = await _process_info_task(task, task_id, gp_output.redacted_text, turn_id, bot_version, tenant_id)


            except Exception:
                # 1 task crash không được kéo sập task khác trong cùng lượt
                # (§4.3 "task độc lập chạy song song") — escalate đúng task
                # này, giữ nguyên phần còn lại của lượt.
                logger.exception("task %s crashed unexpectedly", task_id)
                outcome = _TaskOutcome(
                    result=TaskResultForAssembly(
                        task_id=task_id, status=TaskStatus.ESCALATED.value, result_or_hedge="", citations=[]
                    ),
                    reason="unexpected_error",
                    sources=[],
                )
        else:
            reason = f"track_{task.track.value.lower()}_not_implemented_v0.1"
            logger.info("task %s (%s) escalated: %s", task_id, task.track.value, reason)
            outcome = _TaskOutcome(
                result=TaskResultForAssembly(
                    task_id=task_id, status=TaskStatus.ESCALATED.value, result_or_hedge="", citations=[]
                ),
                reason=reason,
                sources=[],
            )
        task_results.append(outcome.result)
        task_summaries.append(
            {
                "query": task.query or task.task or task.track.value,
                "status": outcome.result.status,
                "reason": outcome.reason,
                "sources": outcome.sources,
            }
        )

    all_escalated = not task_results or all(
        r.status == TaskStatus.ESCALATED.value for r in task_results
    )
    if all_escalated:
        # Nếu lý do là no_supported_sentences (AI tìm được chunk nhưng không
        # tạo được câu trả lời xác thực), hỏi lại người dùng với gợi ý thay vì
        # HANDOFF ngay. Chỉ HANDOFF khi lý do khác (unanswerable, guardrail...).
        dominant_reason = (
            task_summaries[0].get("reason") if len(task_summaries) == 1
            else next(
                (s.get("reason") for s in task_summaries if s.get("reason")),
                "all_tasks_escalated",
            )
        )
        clarifiable_reasons = {"no_supported_sentences", "empty_draft", "tier_a_failed", "unanswerable"}

        if dominant_reason in clarifiable_reasons:
            clarified = await _ask_clarification(
                conversation_id=conversation_id,
                bot_version=bot_version,
                turn_raw_text=turn_raw_text,
                task_summaries=task_summaries,
                turn_id=turn_id,
                tenant_id=tenant_id,
            )
            if not clarified:
                # Đã hết số lần hỏi lại → HANDOFF
                await _handoff(
                    turn_id=turn_id,
                    tenant_id=tenant_id,
                    bot_version=bot_version,
                    conversation_id=conversation_id,
                    turn_raw_text=turn_raw_text,
                    reason="max_clarification_exceeded",
                    task_summaries=task_summaries,
                )

        else:
            await _handoff(
                turn_id=turn_id,
                tenant_id=tenant_id,
                bot_version=bot_version,
                conversation_id=conversation_id,
                turn_raw_text=turn_raw_text,
                reason=dominant_reason or "all_tasks_escalated",
                task_summaries=task_summaries,
            )
        return

    assembler_input = AssemblerInput(
        tasks=task_results,
        uncovered_spans=[
            *coverage.uncovered_spans,
            *[s["query"] for s in task_summaries if s["status"] == TaskStatus.ESCALATED.value],
        ],
    )
    try:
        assembler_output = await _traced(
            lambda: assembler.run(assembler_input),
            turn_id=turn_id,
            tenant_id=tenant_id,
            bot_version_id=bot_version.id,
            span_type=SpanType.ASSEMBLER,
            input_obj=assembler_input,
        )
    except AssemblerConsistencyError:
        # assembler.py's own contract: a §6.8 invariant violation is always
        # an upstream bug, never a soft gate outcome — treat as system error.
        logger.exception("assembler consistency error for turn_id=%s", turn_id)
        await _handoff(
            turn_id=turn_id,
            tenant_id=tenant_id,
            bot_version=bot_version,
            conversation_id=conversation_id,
            turn_raw_text=turn_raw_text,
            reason="assembler_consistency_error",
            task_summaries=task_summaries,
        )
        return

    direction = "OUTBOUND" if bot_version.visibility_mode == VisibilityMode.LIVE else "INTERNAL"
    await external_services.send_message(
        {
            "conversation_id": conversation_id,
            "direction": direction,
            "sender_type": "BOT",
            "sender_id": str(bot_version.id),
            "message_type": "TEXT",
            "content": assembler_output.final_text,
        }

    )
    await emit_event(
        conversation_id,
        ProcessEventType.COMPLETED,
        data={
            "message": assembler_output.final_text,
            "citations": [
                {"chunk_id": str(c.chunk_id)}
                for task in task_results
                for c in task.citations
            ]
        })
