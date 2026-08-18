"""Unit tests for Tier A (app/pipeline/verification.py::verify_a).

Covers the acceptance criteria from build-plan-v0.1.md task 1.1:
- câu thiếu citation -> all_cited=False
- số lệch tool_result -> literal_number_match=False
- chunk hết hạn -> all_sources_in_date=False
Plus citation_ids_valid and the all-pass happy path, since those are the
other two fields of the same contract (api-contract-v0.1.md §4.6 Tầng A).
"""

from uuid import uuid4

from app.pipeline.verification import verify_a, verify_c
from app.schemas.pipeline_io import (
    DraftSentenceWithCitations,
    RetrievedChunk,
    VerifyAInput,
    VerifyCInput,
)


def _chunk(chunk_id=None, effective_to=None, content="nội dung nguồn") -> RetrievedChunk:
    return RetrievedChunk(
        chunk_id=chunk_id or uuid4(),
        document_id=uuid4(),
        content=content,
        rerank_score=0.9,
        authority_level="PRODUCT_DOC",
        effective_from="2026-01-01T00:00:00Z",
        effective_to=effective_to,
    )


async def test_sentence_without_citation_fails_all_cited():
    chunk = _chunk()
    data = VerifyAInput(
        draft_sentences=[
            DraftSentenceWithCitations(text="Giá gói Pro là 490k/tháng.", cited_chunk_ids=[]),
        ],
        source_chunks=[chunk],
        tool_result_literal=None,
    )

    result = await verify_a(data)

    assert result.all_cited is False
    assert result.citation_ids_valid is True
    assert result.all_sources_in_date is True


async def test_number_mismatch_against_tool_result_fails_literal_match():
    chunk = _chunk()
    data = VerifyAInput(
        draft_sentences=[
            DraftSentenceWithCitations(
                text="Hoá đơn của bạn là 490k.", cited_chunk_ids=[chunk.chunk_id]
            ),
        ],
        source_chunks=[chunk],
        tool_result_literal={"amount": 470000},
    )

    result = await verify_a(data)

    assert result.literal_number_match is False
    assert result.all_cited is True
    assert result.citation_ids_valid is True


async def test_number_matching_tool_result_passes_literal_match():
    chunk = _chunk()
    data = VerifyAInput(
        draft_sentences=[
            DraftSentenceWithCitations(
                text="Hoá đơn của bạn là 490k.", cited_chunk_ids=[chunk.chunk_id]
            ),
        ],
        source_chunks=[chunk],
        tool_result_literal={"amount": 490000},
    )

    result = await verify_a(data)

    assert result.literal_number_match is True


async def test_expired_cited_chunk_fails_all_sources_in_date():
    expired_chunk = _chunk(effective_to="2020-01-01T00:00:00Z")
    data = VerifyAInput(
        draft_sentences=[
            DraftSentenceWithCitations(
                text="Chính sách đổi gói giữa kỳ là miễn phí.",
                cited_chunk_ids=[expired_chunk.chunk_id],
            ),
        ],
        source_chunks=[expired_chunk],
        tool_result_literal=None,
    )

    result = await verify_a(data)

    assert result.all_sources_in_date is False


async def test_citation_pointing_to_unknown_chunk_fails_citation_ids_valid():
    known_chunk = _chunk()
    data = VerifyAInput(
        draft_sentences=[
            DraftSentenceWithCitations(text="Trả lời có trích dẫn.", cited_chunk_ids=[uuid4()]),
        ],
        source_chunks=[known_chunk],
        tool_result_literal=None,
    )

    result = await verify_a(data)

    assert result.citation_ids_valid is False


async def test_info_track_number_grounded_in_cited_chunk_passes():
    chunk = _chunk(content="Gói Pro giá 490.000đ/tháng.")
    data = VerifyAInput(
        draft_sentences=[
            DraftSentenceWithCitations(
                text="Gói Pro có giá 490k mỗi tháng.", cited_chunk_ids=[chunk.chunk_id]
            ),
        ],
        source_chunks=[chunk],
        tool_result_literal=None,
    )

    result = await verify_a(data)

    assert result.literal_number_match is True


async def test_info_track_number_not_in_cited_chunk_fails_even_if_in_another_chunk():
    cited_chunk = _chunk(content="Gói Pro giá 490.000đ/tháng.")
    other_chunk = _chunk(content="Gói Team giá 1.290.000đ/tháng.")
    data = VerifyAInput(
        draft_sentences=[
            # Claims Team's price but only cites the Pro chunk -> must fail,
            # even though the number is real and appears in *some* source.
            DraftSentenceWithCitations(
                text="Gói Pro có giá 1.290.000đ mỗi tháng.", cited_chunk_ids=[cited_chunk.chunk_id]
            ),
        ],
        source_chunks=[cited_chunk, other_chunk],
        tool_result_literal=None,
    )

    result = await verify_a(data)

    assert result.literal_number_match is False


async def test_all_pass_when_grounded_cited_and_in_date():
    chunk = _chunk(effective_to="2099-01-01T00:00:00Z")
    data = VerifyAInput(
        draft_sentences=[
            DraftSentenceWithCitations(
                text="Gói Pro có giá 490k/tháng.", cited_chunk_ids=[chunk.chunk_id]
            ),
        ],
        source_chunks=[chunk],
        tool_result_literal={"price": 490000},
    )

    result = await verify_a(data)

    assert result == type(result)(
        all_cited=True,
        citation_ids_valid=True,
        literal_number_match=True,
        all_sources_in_date=True,
    )


# --- Tier C (build-plan-v0.1.md task 3.7) -----------------------------------


async def test_rerank_score_above_threshold_is_answerable():
    result = await verify_c(
        VerifyCInput(query="gói Pro giá bao nhiêu", top_chunk_rerank_score=0.9, threshold=0.65)
    )

    assert result.answerable is True
    assert result.self_consistency_score is None


async def test_rerank_score_below_threshold_is_not_answerable():
    result = await verify_c(
        VerifyCInput(query="gói Pro giá bao nhiêu", top_chunk_rerank_score=0.4, threshold=0.65)
    )

    assert result.answerable is False


async def test_rerank_score_equal_to_threshold_is_answerable():
    result = await verify_c(
        VerifyCInput(query="gói Pro giá bao nhiêu", top_chunk_rerank_score=0.65, threshold=0.65)
    )

    assert result.answerable is True


async def test_consistent_variants_score_1():
    result = await verify_c(
        VerifyCInput(
            query="gói Pro giá bao nhiêu",
            top_chunk_rerank_score=0.9,
            threshold=0.65,
            generated_answer_variants=["Gói Pro giá 490k.", "Gói Pro giá 490k/tháng."],
        )
    )

    assert result.self_consistency_score == 1.0


async def test_conflicting_variants_score_below_1():
    result = await verify_c(
        VerifyCInput(
            query="gói Pro giá bao nhiêu",
            top_chunk_rerank_score=0.9,
            threshold=0.65,
            generated_answer_variants=["Gói Pro giá 490k.", "Gói Pro giá 470k."],
        )
    )

    assert result.self_consistency_score == 0.0
