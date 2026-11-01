"""Integration test for app/pipeline/retrieval.py (build-plan-v0.1.md task 2.9).

Needs live Qdrant + OpenSearch, already seeded via `scripts/seed_kb.py`
(task 2.4), plus GEMINI_API_KEY (embedding) and COHERE_API_KEY (rerank).
Not part of the unit suite — costs real API calls each run.

Runs the 3 INFO use cases from scope-v0.1.md §3.1 against the real demo KB
and checks retrieval lands on the right document, not just "something".
"""

from app.application.pipeline.retrieval import run
from app.domain.pipeline.contracts import RetrievalInput
from seed_data.demo_tenant import DEMO_TENANT_ID

_NOW = "2026-08-18T00:00:00Z"


async def _retrieve(query: str):
    return await run(
        RetrievalInput(
            query=query,
            tenant_id=DEMO_TENANT_ID,
            visibility_allowed=["PUBLIC"],
            now_ts=_NOW,
            max_reformulate=2,
        )
    )


async def test_pricing_question_retrieves_pricing_doc():
    result = await _retrieve("gói Pro với Team khác gì?")

    assert len(result.chunks) > 0
    assert any("490.000" in c.content or "1.290.000" in c.content for c in result.chunks[:2])


async def test_webhook_question_retrieves_feature_guide():
    result = await _retrieve("làm sao tạo webhook trong FlowDesk?")

    assert len(result.chunks) > 0
    assert "webhook" in result.chunks[0].content.lower()


async def test_proration_question_retrieves_policy_doc():
    result = await _retrieve("đổi gói giữa kỳ tính phí thế nào?")

    assert len(result.chunks) > 0
    assert "prorate" in result.chunks[0].content.lower() or "giữa kỳ" in result.chunks[0].content.lower()


async def test_chunks_are_ordered_by_descending_rerank_score():
    result = await _retrieve("gói Pro giá bao nhiêu")

    scores = [c.rerank_score for c in result.chunks]
    assert scores == sorted(scores, reverse=True)


async def test_every_chunk_carries_authority_level_for_downstream_gate():
    result = await _retrieve("chính sách đổi gói")

    assert all(c.authority_level for c in result.chunks)
