
from __future__ import annotations

import re
from collections.abc import Callable
from dataclasses import dataclass
from hashlib import sha256
from datetime import datetime, timezone
from textwrap import wrap as wrap_text
from uuid import UUID, uuid4

from app.domain.knowledge.models import AuthorityLevel, KBChunk, Visibility

_HEADING_RE = re.compile(r"^(#{1,6})\s+(.*)$")
_FENCE_RE = re.compile(r"^(`{3,}|~{3,})")
_TABLE_ROW_RE = re.compile(r"^\|.*\|$")
_TABLE_DIVIDER_RE = re.compile(r"^\|(?:\s*:?-{3,}:?\s*\|)+$")

_SENTENCE_BOUNDARY_RE = re.compile(r"(?<=[.!?])\s+")
_QA_MARKER_RE = re.compile(r"^(?:[-*]\s+)?(?:(Q|Hỏi)|(A|Đáp|Trả lời))\s*:\s*(.*)$", re.IGNORECASE)

MIN_CHUNK_CHARS = 300
TARGET_CHUNK_CHARS = 900
OVERLAP_CHARS = 100


@dataclass(frozen=True)
class ChunkPolicy:
    keep_whole_max_chars: int = 0
    recognize_faq: bool = False
    merge_across_sections: bool = True


def resolve_chunk_policy(
    source_type: str | None, authority_level: AuthorityLevel, connector_kind: str | None = None,
) -> ChunkPolicy:
    if authority_level == AuthorityLevel.OFFICIAL_POLICY:
        return ChunkPolicy(merge_across_sections=False)
    if authority_level == AuthorityLevel.FAQ:
        return ChunkPolicy(recognize_faq=True, merge_across_sections=False)
    if connector_kind == "PDF_UPLOAD":
        return ChunkPolicy(merge_across_sections=False)
    if authority_level == AuthorityLevel.PRODUCT_DOC and source_type != "SNIPPET":
        return ChunkPolicy(merge_across_sections=False)
    if source_type == "SNIPPET":
        return ChunkPolicy(keep_whole_max_chars=1500)
    return ChunkPolicy()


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


def _split_table(table: str, budget: int) -> list[str]:
    lines = table.splitlines()
    if len(lines) < 3 or not _TABLE_DIVIDER_RE.fullmatch(lines[1].strip()):
        return [table]  # Do not assume the first data row is a header.
    # Inconsistent columns can indicate a malformed table or flattened merged cells.
    # Keep the original block rather than repeat a potentially misleading header.
    columns = lines[1].count("|")
    if any(len(re.findall(r"(?<!\\)\|", line)) != columns for line in [lines[0], *lines[2:]]):
        return [table]
    header = "\n".join(lines[:2])
    groups: list[str] = []
    current = header
    for row in lines[2:]:
        if current != header and len(current) + 1 + len(row) > budget:
            groups.append(current)
            current = header
        # A row is atomic even if it exceeds the target size by itself.
        current += "\n" + row
    groups.append(current)
    return groups


def _contains_table_header(chunk: str) -> bool:
    return any(_TABLE_DIVIDER_RE.fullmatch(line.strip()) for line in chunk.splitlines())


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


def _merge_section(
    prefix: str, units: list[tuple[str, str]], max_chars: int, *, fit_prefix: bool = False,
) -> list[str]:
    ceiling = min(TARGET_CHUNK_CHARS, max_chars)
    prefix_cost = len(prefix) + 2 if prefix else 0
    budget = max(ceiling - prefix_cost, 100)
    # Always repeat the full question and reserve space for a useful answer fragment.
    body_limit = max(max_chars - prefix_cost, min(max_chars, 100)) if fit_prefix else max_chars
    if fit_prefix:
        budget = min(budget, body_limit)

    def wrap(body: str) -> str:
        return f"{prefix}\n\n{body}" if prefix else body

    chunks: list[str] = []
    current = ""
    current_last_kind: str | None = None

    for kind, unit_text in units:
        piece = unit_text.strip()

        if kind == "table" and len(piece) > budget:
            table_groups = _split_table(piece, budget)
            if len(table_groups) > 1:
                if current:
                    chunks.append(wrap(current))
                    current = ""
                chunks.extend(wrap(table_group) for table_group in table_groups)
                current_last_kind = "table"
                continue

        if kind == "para" and len(piece) > body_limit:
            if current:
                chunks.append(wrap(current))
                current = ""
            for sub in _split_oversized(piece, body_limit):
                if fit_prefix and len(sub) > body_limit:
                    chunks.extend(wrap(line) for line in wrap_text(sub, width=body_limit, break_on_hyphens=False))
                else:
                    chunks.append(wrap(sub))
            current_last_kind = "para"
            continue

        candidate = f"{current}\n\n{piece}" if current else piece
        if current and len(candidate) > budget:
            chunks.append(wrap(current))
            overlap = _last_full_sentence(current) if current_last_kind == "para" else ""
            if fit_prefix and len(overlap) + 2 + len(piece) > body_limit:
                overlap = ""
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
        while (len(current) < min_chars and j < n and len(current) + 2 + len(chunks[j]) <= max_chars
               and not _contains_table_header(current) and not _contains_table_header(chunks[j])):
            current = f"{current}\n\n{chunks[j]}"
            j += 1
        result.append(current)
        i = j

    if len(result) > 1 and len(result[-1]) < min_chars:
        combined = f"{result[-2]}\n\n{result[-1]}"
        if (len(combined) <= max_chars
                and not _contains_table_header(result[-2]) and not _contains_table_header(result[-1])):
            result[-2:] = [combined]

    return result


def _faq_markers(units: list[tuple[str, str]]) -> list[tuple[str, str]]:
    marked: list[tuple[str, str]] = []
    for kind, text in units:
        if kind != "para":
            marked.append((kind, text))
            continue
        lines: list[str] = []
        for line in text.splitlines():
            match = _QA_MARKER_RE.fullmatch(line.strip())
            if match is None:
                lines.append(line)
                continue
            if lines:
                marked.append(("para", "\n".join(lines)))
                lines.clear()
            marked.append(("question" if match[1] else "answer", match[3]))
        if lines:
            marked.append(("para", "\n".join(lines)))
    return marked


def _faq_sections(
    prefix: str, units: list[tuple[str, str]],
) -> list[tuple[str, list[tuple[str, str]], bool]] | None:
    parts = _faq_markers(units)
    markers = [i for i, (kind, _) in enumerate(parts) if kind in {"question", "answer"}]
    if not any(parts[i][0] == "question" for i in markers):
        heading = _section_metadata(prefix)[1]
        if not heading or not heading.endswith("?") or markers not in ([], [0]):
            return None
        if markers:
            intro = [("para", parts[0][1])] if parts[0][1] else []
            parts = [*intro, *parts[1:]]
        return [(prefix, parts, True)] if parts else None

    sections: list[tuple[str, list[tuple[str, str]], bool]] = []
    if len(markers) % 2:
        return None
    if markers[0]:
        sections.append((prefix, parts[:markers[0]], False))
    for i in range(0, len(markers), 2):
        q, a = markers[i:i + 2]
        end = markers[i + 2] if i + 2 < len(markers) else len(parts)
        if parts[q][0] != "question" or parts[a][0] != "answer":
            return None
        question_parts = parts[q + 1:a]
        if any(kind != "para" for kind, _ in question_parts):
            return None
        question = " ".join(" ".join([parts[q][1], *(text for _, text in question_parts)]).split())
        answer = ([("para", parts[a][1])] if parts[a][1] else []) + parts[a + 1:end]
        if not question or not answer:
            return None
        # Keep a parent breadcrumb (including PDF page markers) when present.
        question_prefix = f"{prefix} > ## {question}" if prefix else f"## {question}"
        sections.append((question_prefix, answer, True))
    return sections


def _chunk_groups(
    text: str, max_chars: int, min_chars: int, policy: ChunkPolicy,
) -> list[list[str]]:
    trimmed = text.strip()
    if trimmed and len(trimmed) <= min(max_chars, policy.keep_whole_max_chars):
        return [[trimmed]]
    blocks = _parse_blocks(text)
    if not blocks:
        return []

    groups: list[list[str]] = []
    for prefix, units in _group_sections(blocks):
        sections = _faq_sections(prefix, units) if policy.recognize_faq else None
        for section_prefix, section_units, is_qa in sections or [(prefix, units, False)]:
            if is_qa:
                whole = section_prefix + "\n\n" + "\n\n".join(value for _, value in section_units)
                group = [whole] if len(whole) <= max_chars else _merge_section(
                    section_prefix, section_units, max_chars, fit_prefix=True,
                )
            else:
                group = _merge_section(section_prefix, section_units, max_chars)
                if not policy.merge_across_sections:
                    group = _enforce_floor(group, min_chars, max_chars)
            if group:
                groups.append(group)

    if policy.merge_across_sections:
        return [_enforce_floor([chunk for group in groups for chunk in group], min_chars, max_chars)]
    return groups


def chunk_text(text: str, max_chars: int = 800, min_chars: int = MIN_CHUNK_CHARS) -> list[str]:
    return [chunk for group in _chunk_groups(text, max_chars, min_chars, ChunkPolicy()) for chunk in group]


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
    connector_kind: str | None = None,
    id_for_index: Callable[[int], UUID] | None = None,
) -> list[KBChunk]:
    now = datetime.now(timezone.utc)
    policy = resolve_chunk_policy(source_type, authority_level, connector_kind)

    def make_chunk(index: int, content: str) -> KBChunk:
        section_path, section_title = _section_metadata(content)
        return KBChunk(
            id=id_for_index(index) if id_for_index is not None else uuid4(),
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
            section_path=section_path,
            section_title=section_title,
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
    chunks: list[KBChunk] = []
    for group in _chunk_groups(text, max_chars, MIN_CHUNK_CHARS, policy):
        section_chunks = [make_chunk(i, content) for i, content in enumerate(group, start=len(chunks))]
        link_adjacent_chunks(section_chunks)
        chunks.extend(section_chunks)
    return chunks
