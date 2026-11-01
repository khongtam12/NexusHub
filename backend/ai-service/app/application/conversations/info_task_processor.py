from __future__ import annotations

import asyncio
import logging
from typing import Any
from uuid import UUID, uuid4

from app.bot_version import BotVersionConfig
from app.domain.channels import KnowledgeAudience
from app.config.settings import settings
from app.domain.conversation.models import TaskStatus, Track
from app.domain.evaluation.models import VerifierVerdict
from app.domain.observability.models import SpanType
from app.domain.context import ContextBudget, ConversationMessage
from app.domain.analytics import CitationRecord
from app.application.pipeline import generation, retrieval, verification
from app.domain.pipeline import escalation, guardrail_mid, policy
from app.domain.pipeline.assembler import AssemblerConsistencyError
from app.infrastructure.http import platform_gateway as external_services
from app.infrastructure.http.process_event_gateway import ProcessEventType, emit_event
from app.infrastructure.llm import gateway as llm_gateway
from app.infrastructure.llm.gateway import Role
from app.infrastructure.persistence import analytics_store
from app.infrastructure.cache import verified_answers
from app.domain.pipeline.contracts import (
    AnswerAttachment, AssemblerInput, CitationForAssembly, DraftGenerationInput, DraftSentenceWithCitations,
    GateResult, GuardrailMidChunk, GuardrailMidInput, GuardrailPreInput, LadderAction,
    PolicyAction, PolicyCheckPostInput, PolicyCheckPreInput, RetrievalInput, RetrievedChunk,
    RouterExample, RouterInput, RoutedTask, SafeChunk, TaskResultForAssembly,
    VerifyAInput, VerifyBInput, VerifyCInput,
)
from seed_data.confidence_thresholds import CONFIDENCE_THRESHOLDS_DEFAULT_CONSERVATIVE
from seed_data.tools_mock import ROUTER_EXAMPLES, TOOL_MOCK_DATA
from app.application.conversations.escalation_service import ask_clarification, handoff
from app.application.conversations.models import TaskOutcome
from app.application.conversations.tracing import now, summarize, traced

logger = logging.getLogger(__name__)
_now = now
_dump = summarize
_traced = traced
_TaskOutcome = TaskOutcome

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

async def process_info_task(
    task: RoutedTask,
    task_id: UUID,
    redacted_text: str,
    turn_id: UUID,
    bot_version: BotVersionConfig,
    tenant_id: UUID,
    *,
    recent_messages: list[ConversationMessage] | None = None,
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
        matched_rule = policy_pre.matched_rule_code or "unknown"
        return await _escalate_via_ladder(f"policy_pre_{policy_pre.action.value}:{matched_rule}")

    # Exact cache hits are safe only after tenant policy has allowed the task.
    # The key also includes bot version and knowledge epoch, so rules/content
    # changes cannot reuse a previous answer.
    cached = None
    if settings.verified_answer_cache_enabled:
        try:
            cached = await verified_answers.get(tenant_id, bvid, query)
        except Exception:
            logger.warning("verified-answer cache lookup failed task_id=%s", task_id, exc_info=True)
    if cached is not None:
        return _TaskOutcome(
            result=TaskResultForAssembly(
                task_id=task_id,
                status=TaskStatus.DONE.value,
                result_or_hedge=cached.text,
                citations=[CitationForAssembly(chunk_id=UUID(c.chunk_id), effective_to=c.effective_to) for c in cached.citations],
            ),
            reason="verified_answer_cache_hit",
            sources=list(cached.source_document_ids),
        )

    now_ts = _now().isoformat()
    retrieval_input = RetrievalInput(
        query=query,
        tenant_id=tenant_id,






        visibility_allowed=["PUBLIC", "INTERNAL"],
        owner_id=None,
        now_ts=now_ts,
        max_reformulate=limits.max_retrieval_reformulate,

        audience=KnowledgeAudience.FIN,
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

    # Gate low-confidence retrieval before generation: an answer without a
    # sufficiently relevant source should be clarified or handed to a person,
    # rather than spending a generation call on a likely unsupported answer.
    if not settings.bypass_verification:
        top_score = retrieval_output.chunks[0].rerank_score
        threshold = CONFIDENCE_THRESHOLDS_DEFAULT_CONSERVATIVE["ANSWERABILITY"]
        logger.info(
            "pre-generation answerability check: top_rerank_score=%.4f threshold=%.4f task_id=%s",
            top_score, threshold, task_id,
        )
        vc_input = VerifyCInput(
            query=query,
            top_chunk_rerank_score=top_score,
            threshold=threshold,
            generated_answer_variants=None,
        )
        vc_output = await _traced(
            lambda: verification.verify_c(vc_input),
            turn_id=turn_id,
            tenant_id=tenant_id,
            bot_version_id=bvid,
            span_type=SpanType.ANSWERABILITY,
            input_obj={"stage": "pre_generation", **(_dump(vc_input) or {})},
            task_id=task_id,
        )
        if not vc_output.answerable:
            return await _escalate_via_ladder("insufficient_retrieval_evidence", sources)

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
            index_version=c.index_version,
        )
        for c in retrieval_output.chunks
        if c.chunk_id in safe_ids
    ]
    logger.info(
        "safe_chunks count=%d (after guardrail_mid) task_id=%s",
        len(safe_chunks), task_id,
    )

    generator_provider, generator_model = llm_gateway.ROLE_CONFIG[Role.GENERATOR]
    policy_summary = [
        f"[{rule.stage.value}] {rule.code}: {rule.action.value}"
        for rule in bot_version.policy_rules
        if rule.enabled
    ]
    gen_input = DraftGenerationInput(
        query=query,
        safe_chunks=safe_chunks,
        bot_persona=bot_version.prompt_persona,
        tenant_instructions=bot_version.prompt_instructions,
        policy_summary=policy_summary,
        recent_messages=recent_messages or [],
        prompt_version_id=bot_version.prompt_version_id,
        policy_version_id=bot_version.policy_version_id,
        knowledge_generation_id=retrieval_output.knowledge_generation_id,
        model_profile_id=f"{generator_provider.value}:{generator_model}",
        context_budget=ContextBudget(
            total_tokens=settings.generator_context_max_tokens,
            business_prompt_tokens=settings.generator_business_prompt_max_tokens,
            history_tokens=settings.generator_history_max_tokens,
            knowledge_tokens=settings.generator_knowledge_max_tokens,
        ),
    )
    gen_output = await _traced(
        lambda: generation.run(gen_input),
        turn_id=turn_id,
        tenant_id=tenant_id,
        bot_version_id=bvid,
        span_type=SpanType.GENERATE,
        input_obj=gen_input,
        task_id=task_id,
        provider_used=generator_provider.value,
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

    verifier_provider, verifier_model = llm_gateway.ROLE_CONFIG[Role.VERIFIER]
    verify_b_sem = asyncio.Semaphore(VERIFY_B_CONCURRENCY)

    async def _verify_one(sentence):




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
            provider_used=verifier_provider.value,
            model_used=verifier_model,
        )



    verify_b_results = []
    for _s in gen_output.draft_sentences:
        _res = await _verify_one(_s)
        logger.info(
            "verify_b sentence=%r verdict=%s reason=%s",
            _s.text[:60], _res.verdict, (_res.reason or "")[:80],
        )
        verify_b_results.append(_res)
        await asyncio.sleep(0.3)







    async def _record_citations(task_status: str) -> None:
        for sentence, verdict in zip(gen_output.draft_sentences, verify_b_results, strict=True):
            for cid in sentence.cited_chunk_ids:
                chunk = chunks_by_id.get(cid)
                if chunk is None:
                    continue
                await analytics_store.record_citation(
                    CitationRecord(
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

    if settings.bypass_verification:
        logger.warning("âš ï¸ BYPASS_VERIFICATION IS ENABLED. Skipping all verifier checks!")
        supported = [(s, v) for s, v in zip(gen_output.draft_sentences, verify_b_results, strict=True)]
    else:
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

            await _record_citations("ESCALATED")
            return await _escalate_via_ladder("no_supported_sentences", sources)


    is_partial = len(supported) < len(gen_output.draft_sentences)
    result_text = " ".join(s.text for s, _ in supported)
    if is_partial:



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
        matched_rule = policy_post.matched_rule_code or "unknown"
        return await _escalate_via_ladder(f"policy_post_{policy_post.action.value}:{matched_rule}", sources)

    citations = [
        CitationForAssembly(chunk_id=cid, effective_to=chunks_by_id[cid].effective_to)
        for s, _ in supported
        for cid in s.cited_chunk_ids
        if cid in chunks_by_id
    ]
    cited_chunk_ids = {citation.chunk_id for citation in citations}
    attachments = [
        AnswerAttachment(
            asset_id=reference.asset_id,
            url=reference.url,
            content_type=reference.content_type,
            label=reference.label,
            page_number=reference.page_number,
            source_locator=reference.source_locator,
            source_chunk_id=chunk.chunk_id,
            confidence=reference.confidence,
        )
        for chunk in retrieval_output.chunks
        if chunk.chunk_id in cited_chunk_ids
        for reference in chunk.media_references
    ]
    await _record_citations("DONE")
    if settings.verified_answer_cache_enabled and not settings.bypass_verification and not is_partial:
        try:
            await verified_answers.put(
                tenant_id,
                bvid,
                query,
                verified_answers.CachedAnswer(
                    text=result_text,
                    citations=tuple(
                        verified_answers.CachedCitation(chunk_id=str(c.chunk_id), effective_to=c.effective_to)
                        for c in citations
                    ),
                    source_document_ids=tuple(dict.fromkeys(sources)),
                ),
            )
        except Exception:
            logger.warning("verified-answer cache write failed task_id=%s", task_id, exc_info=True)
    return _TaskOutcome(
        result=TaskResultForAssembly(
            task_id=task_id, status=TaskStatus.DONE.value, result_or_hedge=result_text,
            citations=citations, attachments=attachments,
        ),
        reason=None,
        sources=sources,
    )
