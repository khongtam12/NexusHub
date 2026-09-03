"""Chunker — cuts raw KB document text into KBChunk rows (schema-v0.1.md
§5.2). Giai đoạn A of knowledge-w1-master-execution-plan-v1.0.md.

v0.1 (build-plan-v0.1.md task 2.3) split on blank lines only, with no floor
and no merge -- fine for the 3 demo docs (seed_data/kb/*.md, one
self-contained fact per paragraph, ~200-400 chars each) but wrong for real
Markdown: a lone heading line became its own ~20-char chunk (1 wasted
embedding call + 1 wasted slot out of RERANK_CANDIDATES=10 then
RESULT_LIMIT=5 in app/pipeline/retrieval.py), chunks carried no heading
context, there was no overlap between adjacent chunks, and a blank line
inside a fenced code block or a Markdown table cut straight through it.
Full failure analysis: docs/knowledge/knowledge-w1-web-connector-and-
remediation-plan-v0.2.md §3.

v0.2 fixes this in 4 steps, applied in order below:
  1. Parse into blocks (heading / fenced code / table / paragraph) instead
     of blind blank-line splitting -- code/table blocks become atomic units
     that are never split, even when they contain blank lines.
  2. Group blocks into sections by the active heading path, then
     greedy-merge each section's units up to a target ceiling (never split
     a paragraph unless it alone exceeds max_chars).
  3. Prefix every chunk with its section's heading breadcrumb ("# A > ## B")
     so a chunk never loses the context of which section it came from.
  4. A whole-document pass enforces a floor (MIN_CHUNK_CHARS): no chunk is
     ever emitted below the floor unless the entire document is shorter
     than the floor.

Still not a semantic/recursive chunker -- structural (headings/code/tables)
plus a size floor/ceiling is the right amount of machinery for this KB's
content, not NLP.
"""

from __future__ import annotations

import re
from datetime import datetime, timezone
from uuid import UUID, uuid4

from app.schemas.entities import AuthorityLevel, KBChunk, Visibility

_HEADING_RE = re.compile(r"^(#{1,6})\s+(.*)$")
_FENCE_RE = re.compile(r"^(`{3,}|~{3,})")
_TABLE_ROW_RE = re.compile(r"^\|.*\|$")

# Splits after . / ! / ? only when followed by whitespace -- Vietnamese
# thousands-formatted numbers like "490.000đ" have no space after the dot,
# so they survive intact; only real sentence boundaries get cut.
_SENTENCE_BOUNDARY_RE = re.compile(r"(?<=[.!?])\s+")

MIN_CHUNK_CHARS = 300  # never emit a chunk shorter than this, unless the whole document is
TARGET_CHUNK_CHARS = 900  # merge ceiling within one section, capped by max_chars -- see _merge_section
OVERLAP_CHARS = 100  # ~1 sentence carried into the next chunk of the same section


def _split_oversized(paragraph: str, max_chars: int) -> list[str]:
    """Unchanged from v0.1 -- still the right fallback for a single
    paragraph that alone exceeds max_chars (rare, but not impossible)."""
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
    """Tail sentence of `text`, used to seed the next chunk in the same
    section so 2 adjacent chunks share ~1 sentence of context (spec item 4:
    "~100 ký tự (1 câu trọn vẹn)"). "1 câu trọn vẹn" (one whole/intact
    sentence) is the actual requirement, ~100 chars just the rough target --
    a plain `tail[-max_len:]` char-slice would cut mid-word (e.g. "không" ->
    "hông") whenever the last sentence runs longer, which breaks "trọn vẹn"
    outright. Only skip the overlap (return "") when the sentence itself is
    absurdly long relative to the target -- otherwise use it whole, even if
    that runs a bit past max_len."""
    sentences = [s.strip() for s in _SENTENCE_BOUNDARY_RE.split(text.strip()) if s.strip()]
    if not sentences:
        return ""
    tail = sentences[-1]
    return tail if len(tail) <= max_len * 3 else ""


def _is_table_row(line: str) -> bool:
    stripped = line.strip()
    return bool(_TABLE_ROW_RE.match(stripped)) and stripped.count("|") >= 2


def _parse_blocks(text: str) -> list[tuple[str, ...]]:
    """Splits raw Markdown into ('heading', level_str, text) /
    ('code', raw) / ('table', raw) / ('para', raw) blocks, in document
    order. Fenced code blocks and tables are atomic -- a blank line inside
    either does NOT end the block. This is the actual fix for the v0.1 bug:
    v0.1's blind `\\n\\s*\\n` split cut straight through both."""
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
            if i < n:  # closing fence found -- include it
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
    """Groups non-heading blocks under the heading path active at that
    point in the document -- (prefix, units) per section. `prefix` is a
    "# A > ## B" breadcrumb (spec item 3); empty string for content before
    the first heading -- the common case today, since all 3 seed_data/kb/
    *.md demo docs have no headings at all."""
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
    """Greedy-merges a section's units up to ~TARGET_CHUNK_CHARS (capped by
    max_chars, minus the prefix's own length -- spec item 6: the prefix
    must come out of the budget, not on top of it). A paragraph that alone
    exceeds max_chars falls back to _split_oversized (unchanged from v0.1);
    a code/table block is always emitted whole regardless of size -- spec
    item 1, never split inside either."""
    ceiling = min(TARGET_CHUNK_CHARS, max_chars)
    prefix_cost = len(prefix) + 2 if prefix else 0  # +2 for the "\n\n" separator before the body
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
            # Overlap only carries from a paragraph -- a code/table unit has
            # no "sentence" to seed the next chunk with.
            overlap = _last_full_sentence(current) if current_last_kind == "para" else ""
            current = f"{overlap}\n\n{piece}" if overlap else piece
        else:
            current = candidate
        current_last_kind = kind

    if current:
        chunks.append(wrap(current))

    return chunks


def _enforce_floor(chunks: list[str], min_chars: int, max_chars: int) -> list[str]:
    """Merges any chunk shorter than min_chars into a neighbor -- runs
    across section boundaries (unlike _merge_section's target ceiling,
    which stays within one section). Stops once every chunk clears the
    floor, or exactly one chunk remains -- the spec's own stated exception
    ("trừ khi đó là toàn bộ tài liệu").

    The ceiling (max_chars) always wins over the floor: a merge that would
    push the result past max_chars is skipped and the short chunk is left
    as-is. This matters for _split_oversized's output -- those sub-chunks
    are already sized up to max_chars each, so blindly enforcing the floor
    on them would just re-create the "chunk blows past max_chars" problem
    max_chars exists to prevent, one level up."""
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

    # A trailing chunk that had nothing left to absorb forward still gets
    # one shot at merging backward into what's already built.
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
    # Giai đoạn A2 (knowledge-w1-master-execution-plan-v1.0.md) -- denormalized
    # same as visibility/authority_level below, needed so citations can show
    # "Nguồn: <title>" without a join back to knowledge-service. Every field
    # added here that also needs to land in the index payload must be added
    # to `touchesIndex` in KnowledgeContentService.java -- see the comment
    # there.
    title: str | None = None,
    # Giai đoạn D8 -- URL trang gốc, cùng lý do denormalize như title.
    external_ref: str | None = None,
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
        )
        for index, content in enumerate(chunk_text(text, max_chars=max_chars))
    ]
