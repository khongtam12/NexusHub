"""Unit tests for the chunker (app/ingestion/chunker.py).

v0.2 rewrite -- Giai đoạn A of knowledge-w1-master-execution-plan-v1.0.md.
Some v0.1 tests below were rewritten, not just relaxed: v0.1 asserted the
exact bug this rewrite fixes (each blank-line-separated paragraph becomes
its own chunk, no floor, no merge) as correct behavior. See
docs/knowledge/knowledge-w1-web-connector-and-remediation-plan-v0.2.md §3
for the failure analysis.
"""

from datetime import datetime, timezone
from pathlib import Path
from uuid import uuid4

from app.ingestion.chunker import MIN_CHUNK_CHARS, build_chunks, chunk_text
from app.schemas.entities import AuthorityLevel, Visibility

_KB_DIR = Path(__file__).resolve().parents[2] / "seed_data" / "kb"


def test_merges_short_paragraphs_under_the_floor_into_one_chunk():
    """v0.1 made each of these 3 short paragraphs its own chunk -- 3 wasted
    embedding calls + 3 wasted retrieval slots for ~20-char fragments. All
    3 are well under MIN_CHUNK_CHARS, so v0.2 merges them into 1 chunk,
    order preserved."""
    text = "Đoạn một nói về giá.\n\nĐoạn hai nói về chính sách.\n\nĐoạn ba nói về hướng dẫn."
    chunks = chunk_text(text)
    assert chunks == ["Đoạn một nói về giá.\n\nĐoạn hai nói về chính sách.\n\nĐoạn ba nói về hướng dẫn."]


def test_ignores_extra_blank_lines_and_surrounding_whitespace():
    text = "\n\n  Đoạn một.  \n\n\n\n  Đoạn hai.  \n\n"
    assert chunk_text(text) == ["Đoạn một.\n\nĐoạn hai."]


def test_does_not_split_thousands_formatted_numbers():
    text = "Gói Pro giá 490.000đ/tháng, gói Team giá 1.290.000đ/tháng."
    chunks = chunk_text(text)
    assert len(chunks) == 1
    assert "490.000đ" in chunks[0]
    assert "1.290.000đ" in chunks[0]


def test_oversized_paragraph_is_split_and_stays_under_max_chars():
    sentence = "Đây là một câu ví dụ đủ dài để kiểm tra việc tách đoạn quá khổ ra nhiều chunk nhỏ hơn. "
    paragraph = sentence * 20  # way over max_chars
    chunks = chunk_text(paragraph, max_chars=200)
    assert len(chunks) > 1
    assert all(len(c) <= 200 or c.strip() == sentence.strip() for c in chunks)
    # no sentence lost: rejoining should reproduce every sentence
    assert "".join(chunks).count("Đây là một câu ví dụ") == 20


def test_oversized_paragraph_split_is_not_re_merged_past_the_ceiling():
    """The floor (MIN_CHUNK_CHARS=300) and this test's max_chars=200 are in
    tension on purpose: every sub-chunk from _split_oversized is under the
    floor here, but merging any two would blow past max_chars. The ceiling
    must win -- re-merging would just recreate the "chunk exceeds max_chars"
    problem max_chars exists to prevent."""
    sentence = "Đây là một câu ví dụ đủ dài để kiểm tra việc tách đoạn quá khổ ra nhiều chunk nhỏ hơn. "
    chunks = chunk_text(sentence * 20, max_chars=200)
    assert all(len(c) <= 200 for c in chunks)


def test_empty_text_yields_no_chunks():
    assert chunk_text("   \n\n  ") == []


def test_single_short_sentence_does_not_crash():
    assert chunk_text("Một câu.") == ["Một câu."]


def test_heading_with_short_body_produces_no_heading_only_chunk():
    """The exact v0.1 bug this rewrite exists to fix: a heading followed by
    a short body used to be its own bare-heading chunk (~20 chars, no
    content). Every chunk here must carry real body content, not just the
    heading line."""
    text = (
        "## Chính sách đổi trả\n\n"
        "Áp dụng cho đơn hàng trong 7 ngày kể từ khi nhận hàng.\n\n"
        "- Sản phẩm còn nguyên tem\n"
        "- Có hoá đơn\n"
    )
    chunks = chunk_text(text)
    assert not any(c.strip() == "## Chính sách đổi trả" for c in chunks)
    assert any("Sản phẩm còn nguyên tem" in c for c in chunks)


def test_chunk_starts_with_heading_breadcrumb_prefix():
    text = (
        "## Chính sách đổi trả\n\n"
        "Áp dụng cho đơn hàng trong 7 ngày kể từ khi nhận hàng.\n\n"
        "- Sản phẩm còn nguyên tem\n"
        "- Có hoá đơn\n"
    )
    chunks = chunk_text(text)
    assert all(c.startswith("#") for c in chunks)
    assert chunks[0].startswith("## Chính sách đổi trả")


def test_every_chunk_clears_the_floor_unless_whole_document_is_shorter():
    # Whole document shorter than the floor -- stays as 1 chunk, allowed exception.
    short_doc = "## Mục ngắn\n\nChỉ có một câu ở đây thôi."
    short_chunks = chunk_text(short_doc)
    assert len(short_chunks) == 1
    assert len(short_chunks[0]) < MIN_CHUNK_CHARS

    # A short section sandwiched between 2 long ones -- must merge into a
    # neighbor rather than stand alone below the floor.
    long_a = "Nội dung mục A khá dài để tự nó đã vượt ngưỡng tối thiểu ba trăm ký tự. " * 6
    short_b = "Mục B chỉ có một câu ngắn."
    long_c = "Nội dung mục C cũng đủ dài để tự nó vượt ngưỡng tối thiểu mà không cần gộp thêm gì cả. " * 6
    long_doc = f"## Mục A\n\n{long_a}\n\n## Mục B\n\n{short_b}\n\n## Mục C\n\n{long_c}"
    long_chunks = chunk_text(long_doc)
    assert len(long_chunks) > 1
    assert all(len(c) >= MIN_CHUNK_CHARS for c in long_chunks)
    assert not any(c.strip() == f"## Mục B\n\n{short_b}" for c in long_chunks)


def test_fenced_code_block_with_blank_line_stays_intact():
    """v0.1's blind blank-line split cut straight through fenced code
    blocks -- a blank line inside ``` ... ``` used to end up as 2 chunks,
    neither containing a matched opening/closing fence."""
    text = (
        "# API\n\n"
        "Gửi request kèm header sau:\n\n"
        "```\n"
        "Authorization: Bearer <token>\n"
        "\n"
        "X-Tenant-Id: <tenant>\n"
        "```\n\n"
        "Hết.\n"
    )
    chunks = chunk_text(text)
    fence_chunks = [c for c in chunks if "Authorization: Bearer" in c]
    assert len(fence_chunks) == 1
    chunk = fence_chunks[0]
    assert chunk.count("```") % 2 == 0
    assert "X-Tenant-Id: <tenant>" in chunk


def test_markdown_table_stays_intact():
    text = (
        "# Mã lỗi\n\n"
        "| Mã | Ý nghĩa |\n"
        "|----|---------|\n"
        "| 400 | Request sai |\n"
        "| 401 | Chưa xác thực |\n"
        "| 429 | Quá nhiều request |\n"
    )
    chunks = chunk_text(text)
    table_chunks = [c for c in chunks if "| 400 |" in c]
    assert len(table_chunks) == 1
    chunk = table_chunks[0]
    assert "| 401 |" in chunk
    assert "| 429 |" in chunk


def test_build_chunks_assigns_sequential_index_and_denormalizes_document_fields():
    document_id = uuid4()
    tenant_id = uuid4()
    owner_id = None
    effective_from = datetime(2026, 1, 1, tzinfo=timezone.utc)
    text = "Đoạn một.\n\nĐoạn hai.\n\nĐoạn ba."

    chunks = build_chunks(
        document_id=document_id,
        tenant_id=tenant_id,
        text=text,
        visibility=Visibility.PUBLIC,
        owner_id=owner_id,
        effective_from=effective_from,
        effective_to=None,
        authority_level=AuthorityLevel.PRODUCT_DOC,
    )

    # 3 short paragraphs merge into 1 chunk (same fix as the module-level
    # chunk_text test above) -- indices are sequential over however many
    # chunks come out, not fixed at 3.
    assert [c.chunk_index for c in chunks] == list(range(len(chunks)))
    assert chunks[0].content == "Đoạn một.\n\nĐoạn hai.\n\nĐoạn ba."
    for c in chunks:
        assert c.document_id == document_id
        assert c.tenant_id == tenant_id
        assert c.visibility == Visibility.PUBLIC
        assert c.effective_from == effective_from
        assert c.effective_to is None
        assert c.authority_level == AuthorityLevel.PRODUCT_DOC
        assert c.id is not None


def test_build_chunks_propagates_title_to_every_chunk():
    chunks = build_chunks(
        document_id=uuid4(),
        tenant_id=uuid4(),
        text="Đoạn một.\n\nĐoạn hai.",
        visibility=Visibility.PUBLIC,
        effective_from=datetime(2026, 1, 1, tzinfo=timezone.utc),
        authority_level=AuthorityLevel.PRODUCT_DOC,
        title="Tiêu đề tài liệu",
    )
    assert chunks
    assert all(c.title == "Tiêu đề tài liệu" for c in chunks)


def test_build_chunks_title_defaults_to_none():
    chunks = build_chunks(
        document_id=uuid4(),
        tenant_id=uuid4(),
        text="Đoạn một.",
        visibility=Visibility.PUBLIC,
        effective_from=datetime(2026, 1, 1, tzinfo=timezone.utc),
        authority_level=AuthorityLevel.PRODUCT_DOC,
    )
    assert all(c.title is None for c in chunks)


def test_build_chunks_over_real_pricing_doc_produces_multiple_grounded_chunks():
    body = (_KB_DIR / "pricing.md").read_text(encoding="utf-8").split("---\n", 2)[2]

    chunks = build_chunks(
        document_id=uuid4(),
        tenant_id=uuid4(),
        text=body,
        visibility=Visibility.PUBLIC,
        effective_from=datetime(2026, 6, 1, tzinfo=timezone.utc),
        authority_level=AuthorityLevel.OFFICIAL_POLICY,
    )

    assert len(chunks) >= 2
    assert any("Pro" in c.content and "490.000" in c.content for c in chunks)
