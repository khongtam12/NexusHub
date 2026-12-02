from datetime import datetime, timezone
from unittest.mock import AsyncMock
from uuid import UUID, uuid4

import pytest

from app.application.knowledge import indexer, knowledge_sync
from app.application.knowledge.ingestion.normalizer import normalize_html
from app.domain.knowledge.chunker import build_chunks, chunk_text
from app.domain.knowledge.models import AuthorityLevel, Visibility
from app.workers.knowledge_sync_worker import ContentChangedEvent


def _build(text, authority=AuthorityLevel.FAQ, **kwargs):
    return build_chunks(
        document_id=uuid4(), tenant_id=uuid4(), text=text, visibility=Visibility.PUBLIC,
        effective_from=datetime.now(timezone.utc), authority_level=authority, **kwargs,
    )


@pytest.mark.parametrize(("question", "answer"), [("Q", "A"), ("Hỏi", "Đáp"), ("Hỏi", "Trả lời")])
def test_short_faq_pairs_do_not_merge_or_link(question, answer):
    chunks = _build(
        f"# Đổi trả\n\n{question}: Đổi trong bao lâu?\n{answer}: Trong 7 ngày.\n"
        f"{question}: Ai trả phí?\n{answer}: Cửa hàng."
    )
    assert [chunk.content for chunk in chunks] == [
        "# Đổi trả > ## Đổi trong bao lâu?\n\nTrong 7 ngày.",
        "# Đổi trả > ## Ai trả phí?\n\nCửa hàng.",
    ]
    assert all(chunk.previous_chunk_id is None and chunk.next_chunk_id is None for chunk in chunks)


def test_long_answer_repeats_question_and_links_only_inside_its_pair():
    question = "Điều kiện đổi hàng là gì?"
    sentence = "Sản phẩm phải còn nguyên tem và có hóa đơn hợp lệ. "
    chunks = _build(
        f"Hỏi: {question}\nĐáp: {sentence * 6}\n"
        f"Hỏi: {question}\nĐáp: Câu hỏi khác dù tiêu đề giống hệt.",
        max_chars=160, id_for_index=lambda i: UUID(int=i + 1),
    )
    assert len(chunks) > 2
    assert all(chunk.content.startswith(f"## {question}\n\n") for chunk in chunks)
    assert all(len(chunk.content) <= 160 for chunk in chunks)
    assert chunks[0].next_chunk_id == UUID(int=2)
    assert chunks[1].previous_chunk_id == UUID(int=1)
    assert chunks[-2].next_chunk_id is None
    assert chunks[-1].previous_chunk_id is None
    assert chunks[-2].section_path == chunks[-1].section_path


def test_short_faq_stays_whole_even_when_larger_than_normal_target():
    chunks = _build("Q: How do I get support?\nA: " + "Open the support page. " * 52)
    assert len(chunks) == 1
    assert 900 < len(chunks[0].content) <= 1500


def test_faq_heading_uses_question_and_preserves_fenced_code():
    chunks = _build("## How do I configure this?\n\nA: Add this example:\n\n```\nQ: example\n```")
    assert [chunk.content for chunk in chunks] == [
        "## How do I configure this?\n\nAdd this example:\n\n```\nQ: example\n```",
    ]


def test_incomplete_markers_fall_back_without_dropping_content():
    text = "## Troubleshooting\n\nQ: Proxy settings\nA: Setup instructions\nQ: Unanswered"
    chunks = _build(text)
    assert [chunk.content for chunk in chunks] == [text]


def test_short_snippet_preserves_content_and_long_snippet_uses_structural_split():
    text = "## Greeting\n\nHello.\n\n## Offer\n\nMay I help?"
    chunks = _build(text, AuthorityLevel.PRODUCT_DOC, source_type="SNIPPET")
    assert [chunk.content for chunk in chunks] == [text]
    long_text = "Open your account and choose the Security settings. " * 40
    assert len(_build(long_text, AuthorityLevel.PRODUCT_DOC, source_type="SNIPPET")) > 1


def test_policy_keeps_same_named_sections_separate_even_for_snippet_type():
    chunks = _build(
        "## Exceptions\n\nAnnual plans only.\n\n## Exceptions\n\nMonthly plans only.",
        AuthorityLevel.OFFICIAL_POLICY, source_type="SNIPPET", connector_kind="PDF_UPLOAD",
    )
    assert len(chunks) == 2
    assert chunks[0].next_chunk_id is None
    assert chunks[1].previous_chunk_id is None


def test_unclassified_article_still_matches_existing_chunker():
    text = "## Intro\n\nOne short paragraph.\n\n## End\n\nAnother short paragraph."
    chunks = _build(text, AuthorityLevel.EXTERNAL_CONTRIBUTED, source_type="PUBLIC_ARTICLE")
    assert [chunk.content for chunk in chunks] == chunk_text(text, max_chars=1500)
    assert len(chunks) == 1


def test_large_markdown_table_keeps_rows_whole_and_repeats_header():
    header = "| Package | Notes |\n| :--- | ---: |"
    rows = [f"| Plan {n:02} | {'Long billing note. ' * 4} |" for n in range(9)]
    chunks = _build(
        "## Pricing\n\n" + header + "\n" + "\n".join(rows),
        AuthorityLevel.PRODUCT_DOC, max_chars=270,
    )
    assert len(chunks) > 1
    assert all(chunk.content.count(header) == 1 and len(chunk.content) <= 270 for chunk in chunks)
    assert [line for chunk in chunks for line in chunk.content.splitlines() if line.startswith("| Plan ")] == rows
    assert all(chunk.section_path == ["Pricing"] for chunk in chunks)


def test_single_long_table_row_is_never_split_or_dropped():
    row = "| Plan | " + "feature " * 100 + "|"
    chunks = _build("| Name | Notes |\n| --- | --- |\n" + row + "\n| Next | Free |", max_chars=160)
    assert [chunk.content.splitlines()[-1] for chunk in chunks] == [row, "| Next | Free |"]


def test_table_with_inconsistent_column_count_keeps_original_rows():
    text = "| Name | Notes |\n| --- | --- |\n| " + "combined " * 100 + "|\n| Next | Free |"
    chunks = _build(text, max_chars=160)
    assert [chunk.content for chunk in chunks] == [text]


def test_html_tables_use_actual_header_and_do_not_merge_adjacent_tables():
    text = normalize_html(
        "<h2>Pricing</h2><table><tr><th>Plan</th><th>Cost</th></tr>"
        "<tr><td>Basic</td><td>free<br>trial | included</td></tr></table>"
        "<table><tr><td>Starter</td><td>Free</td></tr></table>"
    )
    assert text == (
        "## Pricing\n\n| Plan | Cost |\n| --- | --- |\n| Basic | free trial \\| included |"
        "\n\n| Starter | Free |"
    )


async def test_product_embedding_gets_title_without_mutating_citation_content(monkeypatch):
    chunks = _build(
        "## Price\n\n500,000 VND/month.\n\n## Renewal\n\nEvery month.",
        AuthorityLevel.PRODUCT_DOC, title="NexusHub Advanced",
    )
    embed = AsyncMock(return_value=[1.0])
    search_write = AsyncMock()
    monkeypatch.setattr(indexer.llm_gateway, "embed_text", embed)
    monkeypatch.setattr(indexer.qdrant, "upsert_chunks", AsyncMock())
    monkeypatch.setattr(indexer.opensearch, "bulk_index_chunks", search_write)
    await indexer.ingest_chunks(chunks)
    assert len(chunks) == 2
    assert [call.args[0] for call in embed.await_args_list] == [
        f"NexusHub Advanced\n\n{chunk.content}" for chunk in chunks
    ]
    assert search_write.await_args.args[1][str(chunks[0].id)]["content"] == "## Price\n\n500,000 VND/month."


async def test_pdf_sync_keeps_page_metadata_and_media_on_the_correct_chunk(monkeypatch):
    event = ContentChangedEvent(
        content_id=str(uuid4()), tenant_id=str(uuid4()), action="PUBLISHED",
        fin_enabled=True, copilot_enabled=False,
    )
    monkeypatch.setattr(knowledge_sync.knowledge_service, "get_content", AsyncMock(return_value={
        "title": "PDF",
        "body": "## PDF page 1\n\nShort text one.\n\n## PDF page 2\n\nShort text two.",
        "type": "PUBLIC_ARTICLE", "connectorKind": "PDF_UPLOAD",
        "visibility": "PUBLIC", "authorityLevel": "EXTERNAL_CONTRIBUTED",
        "effectiveFrom": "2026-01-01T00:00:00",
        "attachments": [
            {"id": "one", "url": "/one.png", "contentType": "image/png", "pageNumber": 1},
            {"id": "two", "url": "/two.png", "contentType": "image/png", "pageNumber": 2},
        ],
    }))
    ingest = AsyncMock()
    publish = AsyncMock()
    monkeypatch.setattr(knowledge_sync, "ingest_chunks", ingest)
    monkeypatch.setattr(knowledge_sync.qc, "count_by_document_version", AsyncMock(return_value=2))
    monkeypatch.setattr(knowledge_sync.osc, "count_by_document_version", AsyncMock(return_value=2))
    monkeypatch.setattr(knowledge_sync.generation_registry, "publish_document_version", publish)
    monkeypatch.setattr(knowledge_sync, "_invalidate_verified_answers", AsyncMock())

    await knowledge_sync.handle_content_changed(event)

    chunks = ingest.await_args.args[0]
    assert [chunk.section_path for chunk in chunks] == [["PDF page 1"], ["PDF page 2"]]
    assert [[asset.asset_id for asset in chunk.media_references] for chunk in chunks] == [["one"], ["two"]]
    assert all(chunk.previous_chunk_id is None and chunk.next_chunk_id is None for chunk in chunks)
    assert all(chunk.id == knowledge_sync.chunk_id(chunk.document_id, chunk.chunk_index, chunk.index_version)
               for chunk in chunks)
    assert publish.await_args.kwargs["searchable_section_count"] == 2
