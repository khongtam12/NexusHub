
from __future__ import annotations

import asyncio
from datetime import datetime, timezone
from uuid import UUID
from weakref import WeakValueDictionary

from app.bot_version import get_active_bot_version
from app.config.settings import settings
from app.domain.channels import KnowledgeAudience
from app.domain.context import ContextBudget
from app.domain.conversation.models import Track
from app.domain.evaluation.models import VerifierVerdict
from app.domain.knowledge.access import KnowledgeScope
from app.application.pipeline import generation, retrieval, verification
from app.domain.pipeline import guardrail_mid, guardrail_pre, policy
from app.infrastructure.persistence import policy_store, prompt_store
from app.infrastructure.llm import gateway as llm_gateway
from app.infrastructure.llm.gateway import Role
from app.domain.pipeline.contracts import (
    DraftGenerationInput, DraftSentence, DraftSentenceWithCitations, GuardrailMidChunk, GuardrailMidInput,
    GuardrailPreInput, PolicyAction, PolicyCheckOutput, PolicyCheckPostInput, PolicyCheckPreInput, RetrievalInput,
    RetrievalOutput, RetrievedChunk, RoutedTask, SafeChunk, VerifyAInput, VerifyBInput, VerifyBOutput,
)
from app.domain.evaluation.test_lab import (
    PolicyAssertionAction,
    TestLabCitation,
    TestLabMedia,
    TestLabOutcome,
    TestLabPolicyDecision,
    TestLabResult,
    TestLabRunSpec,
)
from app.domain.policy import PolicyRule, PolicyStage


_VERIFY_B_CONCURRENCY = 4
_VERIFY_B_LIMITERS: WeakValueDictionary[asyncio.AbstractEventLoop, asyncio.Semaphore] = WeakValueDictionary()


async def _verify_draft_sentences(
    sentences: list[DraftSentence], chunks: list[RetrievedChunk],
) -> list[VerifyBOutput]:
    loop = asyncio.get_running_loop()
    limiter = _VERIFY_B_LIMITERS.get(loop)
    if limiter is None:
        limiter = asyncio.Semaphore(_VERIFY_B_CONCURRENCY)
        _VERIFY_B_LIMITERS[loop] = limiter

    by_chunk = {chunk.chunk_id: chunk.content for chunk in chunks}
    pending = iter(enumerate(sentences))
    results: dict[int, VerifyBOutput] = {}

    async def worker() -> None:
        for index, sentence in pending:
            source = " ".join(by_chunk[cid] for cid in sentence.cited_chunk_ids if cid in by_chunk)
            async with limiter:
                results[index] = await verification.verify_b(VerifyBInput(claim=sentence.text, source_text=source))

    workers = [asyncio.create_task(worker()) for _ in range(min(len(sentences), _VERIFY_B_CONCURRENCY))]
    try:
        await asyncio.gather(*workers)
    finally:
        # A failed or cancelled run must not leave background verifier calls running.
        for task in workers:
            if not task.done():
                task.cancel()
        await asyncio.gather(*workers, return_exceptions=True)
    return [results[index] for index in range(len(sentences))]


class TestLabConfigurationNotFoundError(ValueError):
    """A tenant-selected Prompt or Policy version no longer exists."""


class TestLabConfigurationConflictError(ValueError):
    """A pinned runtime configuration no longer matches the active worker."""


def _now() -> str:
    return datetime.now(timezone.utc).isoformat()


async def _selected_configuration(tenant_id: UUID, request: TestLabRunSpec):
    bot = await get_active_bot_version(tenant_id)
    policy_rules = bot.policy_rules
    policy_version_id = bot.policy_version_id
    persona = bot.prompt_persona
    instructions = bot.prompt_instructions
    prompt_version_id = bot.prompt_version_id
    if request.policy_version_id:
        selected = await policy_store.get_version(tenant_id, bot.id, request.policy_version_id)
        if selected is None:
            raise TestLabConfigurationNotFoundError("policy version not found for tenant")
        policy_rules, policy_version_id = selected.rules, selected.id
    if request.prompt_version_id:
        selected = await prompt_store.get_version(tenant_id, bot.id, request.prompt_version_id)
        if selected is None:
            raise TestLabConfigurationNotFoundError("prompt version not found for tenant")
        persona, instructions, prompt_version_id = selected.persona, selected.instructions, selected.id
    return policy_rules, policy_version_id, persona, instructions, prompt_version_id


def _response(outcome: TestLabOutcome, *, reason: str | None = None, **values) -> TestLabResult:
    return TestLabResult(outcome=outcome, reason=reason, **values)


def _policy_outcome(action: PolicyAction) -> TestLabOutcome:
    if action is PolicyAction.BLOCK:
        return TestLabOutcome.BLOCKED
    # REDACT remains fail-closed until the policy engine emits transformed text.
    return TestLabOutcome.HANDOFF


def _policy_decision(
    stage: PolicyStage,
    output: PolicyCheckOutput,
    rules: list[PolicyRule],
) -> TestLabPolicyDecision:
    matched_rule = next(
        (rule for rule in rules if rule.code == output.matched_rule_code),
        None,
    )
    return TestLabPolicyDecision(
        stage=stage,
        action=PolicyAssertionAction(output.action.value),
        matched_rule_code=output.matched_rule_code,
        matched_rule_name=(matched_rule.name or matched_rule.code) if matched_rule else None,
        matched_phrase=output.matched_phrase,
    )


async def run(
    tenant_id: UUID,
    request: TestLabRunSpec,
    *,
    retrieved_for_benchmark: RetrievalOutput | None = None,
) -> TestLabResult:
    from app.domain.observability.usage_models import UsageSurface
    from app.infrastructure.observability.usage_context import current_usage_context, usage_scope

    surface = (
        UsageSurface.TEST_LAB
        if current_usage_context().surface is UsageSurface.UNSPECIFIED
        else None
    )
    with usage_scope(tenant_id=tenant_id, surface=surface):
        return await _run_inner(
            tenant_id,
            request,
            retrieved_for_benchmark=retrieved_for_benchmark,
        )


async def _run_inner(
    tenant_id: UUID,
    request: TestLabRunSpec,
    *,
    retrieved_for_benchmark: RetrievalOutput | None = None,
) -> TestLabResult:
    policy_rules, policy_version_id, persona, instructions, prompt_version_id = await _selected_configuration(tenant_id, request)
    pre = await guardrail_pre.run(GuardrailPreInput(
        turn_raw_text=request.question, contact_id="test-lab", tenant_id=tenant_id, rate_limit_counters={},
    ))
    base = {"prompt_version_id": prompt_version_id, "policy_version_id": policy_version_id}
    if not pre.passed:
        return _response(TestLabOutcome.BLOCKED, reason=pre.blocked_reason, **base)

    from app.application.conversations import read_task_processor as read
    fixture = request.ticket_status_fixture
    task = RoutedTask(id="test-lab", query=pre.redacted_text, track=Track.READ if fixture else Track.INFO,
                      task=read.CODE if fixture else None, confidence=1.0)
    policy_pre = await policy.check_pre(PolicyCheckPreInput(task=task, policy_rules=policy_rules))
    policy_decisions = [_policy_decision(PolicyStage.PRE, policy_pre, policy_rules)]
    base["policy_decisions"] = policy_decisions
    if policy_pre.action is not PolicyAction.ALLOW:
        return _response(_policy_outcome(policy_pre.action), reason=f"policy_pre_{policy_pre.action.value}:{policy_pre.matched_rule_code}", **base)

    if fixture:
        answer = read.CLARIFY if read.broad_request(request.question) else "Phiếu #101: đang xử lý. Cập nhật: 07:00 01/01/2026 (UTC+7)."
        post = await policy.check_post(PolicyCheckPostInput(draft_segment=answer, policy_rules=policy_rules))
        policy_decisions.append(_policy_decision(PolicyStage.POST, post, policy_rules))
        if post.action != PolicyAction.ALLOW:
            return _response(_policy_outcome(post.action), reason="policy_post_" + post.action.value, **base)
        return _response(TestLabOutcome.ANSWER, answer=answer, verification={"fixture": read.CODE}, **base)

    found = retrieved_for_benchmark if retrieved_for_benchmark is not None else await retrieval.run(RetrievalInput(
        query=task.query or pre.redacted_text, tenant_id=tenant_id, visibility_allowed=KnowledgeScope.CUSTOMER_FIN.visibility,
        now_ts=_now(), max_reformulate=0, audience=KnowledgeAudience.FIN,
        knowledge_generation_id=request.knowledge_generation_id,
    ))
    mid = await guardrail_mid.run(GuardrailMidInput(chunks=[GuardrailMidChunk(chunk_id=c.chunk_id, content=c.content) for c in found.chunks]))
    safe_ids = set(mid.safe_chunk_ids)
    safe_chunks = [SafeChunk(chunk_id=c.chunk_id, content=c.content, authority_level=c.authority_level, effective_from=c.effective_from, effective_to=c.effective_to, index_version=c.index_version) for c in found.chunks if c.chunk_id in safe_ids]
    common = {
        **base,
        "retrieved_count": len(found.chunks),
        "retrieved_source_ids": [
            chunk.source_content_id or str(chunk.document_id)
            for chunk in found.chunks
        ],
        "safe_chunk_count": len(safe_chunks),
        "flagged_chunk_ids": [item.chunk_id for item in mid.flagged],
    }
    if not safe_chunks:
        return _response(TestLabOutcome.HANDOFF, reason="no_safe_retrieval_context", **common)

    generator_provider, generator_model = llm_gateway.ROLE_CONFIG[Role.GENERATOR]
    active_model_profile = f"{generator_provider.value}:{generator_model}"
    if request.model_profile_id and request.model_profile_id != active_model_profile:
        raise TestLabConfigurationConflictError(
            "Pinned model profile no longer matches the active worker configuration"
        )
    generated = await generation.run(DraftGenerationInput(
        query=task.query or pre.redacted_text,
        safe_chunks=safe_chunks,
        bot_persona=persona,
        tenant_instructions=instructions,
        policy_summary=[
            f"[{rule.stage.value}] {rule.code}: {rule.action.value}"
            for rule in policy_rules
            if rule.enabled
        ],
        recent_messages=request.messages[:-1],
        prompt_version_id=prompt_version_id,
        policy_version_id=policy_version_id,
        knowledge_generation_id=found.knowledge_generation_id,
        model_profile_id=request.model_profile_id or active_model_profile,
        context_budget=ContextBudget(
            total_tokens=settings.generator_context_max_tokens,
            business_prompt_tokens=settings.generator_business_prompt_max_tokens,
            history_tokens=settings.generator_history_max_tokens,
            knowledge_tokens=settings.generator_knowledge_max_tokens,
        ),
    ))
    if not generated.draft_sentences:
        return _response(TestLabOutcome.HANDOFF, reason="empty_draft", **common)
    verify_a = await verification.verify_a(VerifyAInput(
        draft_sentences=[DraftSentenceWithCitations(text=s.text, cited_chunk_ids=s.cited_chunk_ids) for s in generated.draft_sentences],
        source_chunks=found.chunks,
    ))
    if not (verify_a.all_cited and verify_a.citation_ids_valid and verify_a.literal_number_match and verify_a.all_sources_in_date):
        return _response(TestLabOutcome.HANDOFF, reason="verification_a_failed", verification=verify_a.model_dump(), **common)

    verdicts = await _verify_draft_sentences(generated.draft_sentences, found.chunks)
    verifier_results = [result.model_dump(mode="json") for result in verdicts]
    supported = [sentence for sentence, result in zip(generated.draft_sentences, verdicts, strict=True)
                 if result.verdict is VerifierVerdict.SUPPORTED]
    if not supported:
        return _response(TestLabOutcome.HANDOFF, reason="no_supported_sentences", verification={"verifyA": verify_a.model_dump(), "verifyB": verifier_results}, **common)

    answer = " ".join(sentence.text for sentence in supported)
    policy_post = await policy.check_post(PolicyCheckPostInput(draft_segment=answer, policy_rules=policy_rules))
    policy_decisions.append(_policy_decision(PolicyStage.POST, policy_post, policy_rules))
    common["policy_decisions"] = policy_decisions
    if policy_post.action is not PolicyAction.ALLOW:
        return _response(_policy_outcome(policy_post.action), reason=f"policy_post_{policy_post.action.value}:{policy_post.matched_rule_code}", verification={"verifyA": verify_a.model_dump(), "verifyB": verifier_results}, **common)

    cited_ids = {chunk_id for sentence in supported for chunk_id in sentence.cited_chunk_ids}
    citations = []
    for chunk in found.chunks:
        if chunk.chunk_id not in cited_ids:
            continue
        source_reference = chunk.media_references[0] if chunk.media_references else None
        citations.append(TestLabCitation(
            chunk_id=chunk.chunk_id,
            document_id=chunk.document_id,
            score=chunk.rerank_score,
            title=chunk.title,
            section_title=chunk.section_title,
            logical_content_id=chunk.source_content_id,
            content_version_id=chunk.source_version,
            page_number=source_reference.page_number if source_reference else None,
            source_locator=source_reference.source_locator if source_reference else None,
            content_preview=chunk.content[:300],
        ))
    media, seen_assets = [], set()
    for chunk in found.chunks:
        if chunk.chunk_id not in cited_ids:
            continue
        for reference in chunk.media_references:
            if reference.asset_id in seen_assets:
                continue
            seen_assets.add(reference.asset_id)
            media.append(TestLabMedia(
                asset_id=reference.asset_id,
                url=reference.url,
                content_type=reference.content_type,
                source_chunk_id=chunk.chunk_id,
                confidence=reference.confidence,
                page_number=reference.page_number,
                source_locator=reference.source_locator,
            ))
    return _response(TestLabOutcome.ANSWER, answer=answer, citations=citations, media=media, verification={"verifyA": verify_a.model_dump(), "verifyB": verifier_results}, **common)
