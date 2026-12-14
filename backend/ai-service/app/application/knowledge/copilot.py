

from __future__ import annotations

from app.domain.knowledge.access import KnowledgeScope

import asyncio
import logging
from datetime import datetime, timezone
from uuid import UUID, uuid4

from pydantic import BaseModel, Field

from app.application.pipeline import generation, retrieval, verification
from app.domain.pipeline import guardrail_mid
from app.domain.evaluation.models import VerifierVerdict
from app.domain.channels import KnowledgeAudience
from app.domain.analytics import CitationRecord
from app.domain.context import ConversationMessage
from app.infrastructure.persistence import analytics_store
from app.domain.pipeline.contracts import (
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


logger = logging.getLogger(__name__)


class CopilotCitation(BaseModel):
    chunk_id: UUID
    document_id: UUID


class CopilotMediaItem(BaseModel):
    asset_id: str
    url: str
    content_type: str
    label: str | None = None
    page_number: int | None = None


class CopilotSuggestion(BaseModel):
    confident: bool
    suggestion: str | None = None
    citations: list[CopilotCitation] = Field(default_factory=list)
    media: list[CopilotMediaItem] = Field(default_factory=list)


def _unconfident() -> CopilotSuggestion:
    return CopilotSuggestion(confident=False)


async def suggest(
    query: str, tenant_id: UUID, *, customer_draft: bool = False,
    recent_messages: list[ConversationMessage] | None = None,
) -> CopilotSuggestion:
    retrieval_output = await retrieval.run(
        RetrievalInput(
            query=query,
            tenant_id=tenant_id,
            visibility_allowed=(KnowledgeScope.CUSTOMER_FIN if customer_draft else KnowledgeScope.STAFF_COPILOT).visibility,
            owner_id=None,
            now_ts=datetime.now(timezone.utc).isoformat(),
            max_reformulate=0,
            audience=KnowledgeAudience.FIN if customer_draft else KnowledgeAudience.COPILOT,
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

    gen_output = await generation.run(DraftGenerationInput(
        query=query,
        safe_chunks=safe_chunks,
        bot_persona=None,
        recent_messages=recent_messages or [],
        knowledge_generation_id=retrieval_output.knowledge_generation_id,
    ))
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
    cited_chunk_ids = {c.chunk_id for c in citations}
    seen_assets: set[str] = set()
    media: list[CopilotMediaItem] = []
    for chunk in retrieval_output.chunks:
        if chunk.chunk_id not in cited_chunk_ids:
            continue
        for ref in chunk.media_references:
            if not ref.asset_id or not ref.url or ref.asset_id in seen_assets:
                continue
            seen_assets.add(ref.asset_id)
            media.append(
                CopilotMediaItem(
                    asset_id=ref.asset_id,
                    url=ref.url,
                    content_type=ref.content_type,
                    label=ref.label,
                    page_number=ref.page_number,
                )
            )
            if len(media) >= 6:
                break
        if len(media) >= 6:
            break
    if not customer_draft:
        await _record_citations(query, tenant_id, supported, chunks_by_id)
    return CopilotSuggestion(confident=True, suggestion=text, citations=citations, media=media)


async def _record_citations(query: str, tenant_id: UUID, supported, chunks_by_id) -> None:
    suggestion_id = uuid4()
    now = datetime.now(timezone.utc)
    try:
        for sentence, verdict in supported:
            for cid in sentence.cited_chunk_ids:
                chunk = chunks_by_id.get(cid)
                if chunk is None:
                    continue
                await analytics_store.record_citation(CitationRecord(
                    id=uuid4(),
                    task_id=suggestion_id,
                    tenant_id=tenant_id,
                    query=query,
                    chunk_id=cid,
                    document_id=chunk.document_id,
                    verifier_verdict=verdict.verdict.value,
                    task_status="SUGGESTED",
                    created_at=now,
                    source="COPILOT",
                ))
    except Exception:
        logger.warning("Failed to record Copilot citations tenant=%s", tenant_id, exc_info=True)
