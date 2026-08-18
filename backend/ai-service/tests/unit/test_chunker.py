"""Unit tests for the chunker (app/ingestion/chunker.py, build-plan task 2.3)."""

from datetime import datetime, timezone
from pathlib import Path
from uuid import uuid4

from app.ingestion.chunker import build_chunks, chunk_text
from app.schemas.entities import AuthorityLevel, Visibility

_KB_DIR = Path(__file__).resolve().parents[2] / "seed_data" / "kb"


def test_splits_on_blank_line_paragraph_boundaries():
    text = "Đoạn một nói về giá.\n\nĐoạn hai nói về chính sách.\n\nĐoạn ba nói về hướng dẫn."
    chunks = chunk_text(text)
    assert chunks == [
        "Đoạn một nói về giá.",
        "Đoạn hai nói về chính sách.",
        "Đoạn ba nói về hướng dẫn.",
    ]


def test_ignores_extra_blank_lines_and_surrounding_whitespace():
    text = "\n\n  Đoạn một.  \n\n\n\n  Đoạn hai.  \n\n"
    assert chunk_text(text) == ["Đoạn một.", "Đoạn hai."]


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


def test_empty_text_yields_no_chunks():
    assert chunk_text("   \n\n  ") == []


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

    assert [c.chunk_index for c in chunks] == [0, 1, 2]
    assert [c.content for c in chunks] == ["Đoạn một.", "Đoạn hai.", "Đoạn ba."]
    for c in chunks:
        assert c.document_id == document_id
        assert c.tenant_id == tenant_id
        assert c.visibility == Visibility.PUBLIC
        assert c.effective_from == effective_from
        assert c.effective_to is None
        assert c.authority_level == AuthorityLevel.PRODUCT_DOC
        assert c.id is not None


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

    assert len(chunks) >= 3
    assert any("Pro" in c.content and "490.000" in c.content for c in chunks)
