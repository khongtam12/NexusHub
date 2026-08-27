"""build-plan-v0.1.md task 2.3 — Chunker.

Cuts raw KB document text into KBChunk rows (schema-v0.1.md §5.2). v0.1
scope: paragraph-based splitting (blank-line-delimited) — the 3 demo docs
(seed_data/kb/*.md) were written with one self-contained fact per
paragraph, so this needs no NLP. Oversized paragraphs (rare in v0.1 demo
content, but not assumed impossible) fall back to greedy sentence packing
so no single chunk blows past `max_chars`.

Not a semantic/recursive chunker — that's more machinery than "vài đoạn KB
giả để chứng minh pipeline chạy" (build-plan-v0.1.md Phase 2 intro) needs.
"""

from __future__ import annotations

import re
from datetime import datetime, timezone
from uuid import UUID, uuid4

from app.schemas.entities import AuthorityLevel, KBChunk, Visibility

_PARAGRAPH_SPLIT_RE = re.compile(r"\n\s*\n")
# Splits after . / ! / ? only when followed by whitespace -- Vietnamese
# thousands-formatted numbers like "490.000đ" have no space after the dot,
# so they survive intact; only real sentence boundaries get cut.
_SENTENCE_BOUNDARY_RE = re.compile(r"(?<=[.!?])\s+")


def _split_oversized(paragraph: str, max_chars: int) -> list[str]:
    sentences = _SENTENCE_BOUNDARY_RE.split(paragraph)
    chunks: list[str] = []
    current = ""
    for sentence in sentences:
        candidate = f"{current} {sentence}".strip() if current else sentence
        if len(candidate) > max_chars and current:
            chunks.append(current)
            current = sentence
        else:
            current = candidate
    if current:
        chunks.append(current)
    return chunks




def chunk_text(text: str, max_chars: int = 1500, overlap_chars: int = 120) -> list[str]:
    paragraphs = [p.strip() for p in _PARAGRAPH_SPLIT_RE.split(text.strip()) if p.strip()]
    chunks: list[str] = []
    current_chunk = ""

    for paragraph in paragraphs:
        parts = [paragraph] if len(paragraph) <= max_chars else _split_oversized(paragraph, max_chars)

        for part in parts:
            candidate = f"{current_chunk}\n\n{part}".strip() if current_chunk else part
            if len(candidate) > max_chars and current_chunk:
                chunks.append(current_chunk)

                tail = current_chunk[-overlap_chars:].strip() if overlap_chars > 0 else ""
                current_chunk = f"{tail}\n\n{part}".strip() if tail else part
            else:
                current_chunk = candidate

    if current_chunk:
        chunks.append(current_chunk)

    return chunks



def build_chunks(
    *,
    document_id: UUID,
    tenant_id: UUID,
    text: str,
    visibility: Visibility,
    effective_from: datetime,
    authority_level: AuthorityLevel,
    owner_id: UUID | None = None,
    effective_to: datetime | None = None,
    max_chars: int = 1500,
    # B0.5 -- mặc định False (KHÔNG index cho kênh nào) chỉ áp dụng cho caller
    # cũ chưa truyền; 2 caller thật (seed.py::seed_document, knowledge_sync.py)
    # đều truyền tường minh.
    fin_enabled: bool = False,
    copilot_enabled: bool = False,
) -> list[KBChunk]:
    """KBChunk rows for one document, ready to upsert (task 2.4).

    ACL/date/authority fields are denormalized onto every chunk from the
    parent document, per schema-v0.1.md §5.2 ("KBChunk giữ bản sao...
    pre-filter tại tầng index") -- not re-derived here, just copied through.
    """
    now = datetime.now(timezone.utc)
    return [
        KBChunk(
            id=uuid4(),
            document_id=document_id,
            tenant_id=tenant_id,
            chunk_index=index,
            content=content,
            visibility=visibility,
            owner_id=owner_id,
            effective_from=effective_from,
            effective_to=effective_to,
            authority_level=authority_level,
            created_at=now,
            fin_enabled=fin_enabled,
            copilot_enabled=copilot_enabled,
        )
        for index, content in enumerate(chunk_text(text, max_chars=max_chars))
    ]
