
from __future__ import annotations

import re
from hashlib import sha256
from datetime import datetime, timezone
from uuid import UUID, uuid4

from app.domain.knowledge.models import AuthorityLevel, KBChunk, Visibility

_HEADING_RE = re.compile(r"^(#{1,6})\s+(.*)$")
_FENCE_RE = re.compile(r"^(`{3,}|~{3,})")
_TABLE_ROW_RE = re.compile(r"^\|.*\|$")

_SENTENCE_BOUNDARY_RE = re.compile(r"(?<=[.!?])\s+")

MIN_CHUNK_CHARS = 300
TARGET_CHUNK_CHARS = 900
OVERLAP_CHARS = 100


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


def _last_full_sentence(text: str, max_len: int = OVERLAP_CHARS) -> str:
    sentences = [s.strip() for s in _SENTENCE_BOUNDARY_RE.split(text.strip()) if s.strip()]
    if not sentences:
        return ""
    tail = sentences[-1]
    return tail if len(tail) <= max_len * 3 else ""


def _is_table_row(line: str) -> bool:
    stripped = line.strip()
    return bool(_TABLE_ROW_RE.match(stripped)) and stripped.count("|") >= 2


def _parse_blocks(text: str) -> list[tuple[str, ...]]:
    lines = text.strip("\n").split("\n") if text.strip() else []
    blocks: list[tuple[str, ...]] = []
    para_buf: list[str] = []

    def flush_para() -> None:
        if para_buf:
            joined = "\n".join(para_buf).strip()
            if joined:
                blocks.append(("para", joined))
            para_buf.clear()

    i = 0
    n = len(lines)
    while i < n:
        line = lines[i]
        stripped = line.strip()

        fence_match = _FENCE_RE.match(stripped)
        if fence_match:
            flush_para()
            marker = fence_match.group(1)
            fence_lines = [line]
            i += 1
            while i < n and not lines[i].strip().startswith(marker):
                fence_lines.append(lines[i])
                i += 1
            if i < n:
                fence_lines.append(lines[i])
                i += 1
            blocks.append(("code", "\n".join(fence_lines)))
            continue

        heading_match = _HEADING_RE.match(line)
        if heading_match:
            flush_para()
            blocks.append(("heading", str(len(heading_match.group(1))), heading_match.group(2).strip()))
            i += 1
            continue

        if stripped == "":
            flush_para()
            i += 1
            continue

        if _is_table_row(stripped):
            flush_para()
            table_lines = [line]
            i += 1
            while i < n and _is_table_row(lines[i]):
                table_lines.append(lines[i])
                i += 1
            blocks.append(("table", "\n".join(table_lines)))
            continue

        para_buf.append(line)
        i += 1

    flush_para()
    return blocks


def _group_sections(blocks: list[tuple[str, ...]]) -> list[tuple[str, list[tuple[str, str]]]]:
    sections: list[tuple[str, list[tuple[str, str]]]] = []
    stack: list[tuple[int, str]] = []
    current_units: list[tuple[str, str]] = []

    def flush_section() -> None:
        if current_units:
            prefix = " > ".join(f"{'#' * level} {htext}" for level, htext in stack)
            sections.append((prefix, current_units.copy()))
            current_units.clear()

    for block in blocks:
        if block[0] == "heading":
            flush_section()
            level = int(block[1])
            htext = block[2]
            stack = [item for item in stack if item[0] < level]
            stack.append((level, htext))
        else:
            current_units.append((block[0], block[1]))

    flush_section()
    return sections


def _merge_section(prefix: str, units: list[tuple[str, str]], max_chars: int) -> list[str]:
    ceiling = min(TARGET_CHUNK_CHARS, max_chars)
    prefix_cost = len(prefix) + 2 if prefix else 0
    budget = max(ceiling - prefix_cost, 100)

    def wrap(body: str) -> str:
        return f"{prefix}\n\n{body}" if prefix else body

    chunks: list[str] = []
    current = ""
    current_last_kind: str | None = None

    for kind, unit_text in units:
        piece = unit_text.strip()

        if kind == "para" and len(piece) > max_chars:
            if current:
                chunks.append(wrap(current))
                current = ""
            chunks.extend(wrap(sub) for sub in _split_oversized(piece, max_chars))
            current_last_kind = "para"
            continue

        candidate = f"{current}\n\n{piece}" if current else piece
        if current and len(candidate) > budget:
            chunks.append(wrap(current))
            overlap = _last_full_sentence(current) if current_last_kind == "para" else ""
            current = f"{overlap}\n\n{piece}" if overlap else piece
        else:
            current = candidate
        current_last_kind = kind

    if current:
        chunks.append(wrap(current))

    return chunks


def _enforce_floor(chunks: list[str], min_chars: int, max_chars: int) -> list[str]:
    if len(chunks) <= 1:
        return list(chunks)

    result: list[str] = []
    i = 0
    n = len(chunks)
    while i < n:
        current = chunks[i]
        j = i + 1
        while len(current) < min_chars and j < n and len(current) + 2 + len(chunks[j]) <= max_chars:
            current = f"{current}\n\n{chunks[j]}"
            j += 1
        result.append(current)
        i = j

    if len(result) > 1 and len(result[-1]) < min_chars:
        combined = f"{result[-2]}\n\n{result[-1]}"
        if len(combined) <= max_chars:
            result[-2:] = [combined]

    return result


def chunk_text(text: str, max_chars: int = 800, min_chars: int = MIN_CHUNK_CHARS) -> list[str]:
    blocks = _parse_blocks(text)
    if not blocks:
        return []

    chunks: list[str] = []
    for prefix, units in _group_sections(blocks):
        chunks.extend(_merge_section(prefix, units, max_chars))

    return _enforce_floor(chunks, min_chars, max_chars)


def _section_metadata(content: str) -> tuple[list[str], str | None]:
    """Extract the heading breadcrumb prepended to a chunk for retrieval."""
    first_line = content.split("\n", 1)[0]
    headings = re.findall(r"#{1,6}\s+(.+?)(?=\s+>\s+#{1,6}\s+|$)", first_line)
    path = [heading.strip() for heading in headings if heading.strip()]
    return path, path[-1] if path else None


def link_adjacent_chunks(chunks: list[KBChunk]) -> None:
    """Link chunks from one document so retrieval can expand local context."""
    for index, chunk in enumerate(chunks):
        chunk.previous_chunk_id = chunks[index - 1].id if index > 0 else None
        chunk.next_chunk_id = chunks[index + 1].id if index + 1 < len(chunks) else None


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
    fin_enabled: bool = False,
    copilot_enabled: bool = False,
    title: str | None = None,
    external_ref: str | None = None,
    raw_content_hash: str | None = None,
    normalized_content_hash: str | None = None,
    source_version: str | None = None,
    parser_version: str | None = None,
    quality_flags: list[str] | None = None,
    index_version: str | None = None,
    is_active: bool = True,
    source_image_count: int = 0,
    source_content_id: str | None = None,
    source_type: str | None = None,
) -> list[KBChunk]:
    now = datetime.now(timezone.utc)
    chunks = [
        KBChunk(
            id=uuid4(),
            document_id=document_id,
            source_content_id=source_content_id,
            source_type=source_type,
            tenant_id=tenant_id,
            chunk_index=index,
            content=content,
            title=title,
            external_ref=external_ref,
            visibility=visibility,
            owner_id=owner_id,
            effective_from=effective_from,
            effective_to=effective_to,
            authority_level=authority_level,
            created_at=now,
            fin_enabled=fin_enabled,
            copilot_enabled=copilot_enabled,
            section_path=_section_metadata(content)[0],
            section_title=_section_metadata(content)[1],
            content_hash=sha256(content.encode("utf-8")).hexdigest(),
            raw_content_hash=raw_content_hash,
            normalized_content_hash=normalized_content_hash,
            source_version=source_version,
            parser_version=parser_version,
            quality_flags=quality_flags or [],
            index_version=index_version,
            is_active=is_active,
            source_image_count=source_image_count,
        )
        for index, content in enumerate(chunk_text(text, max_chars=max_chars))
    ]
    link_adjacent_chunks(chunks)
    return chunks
