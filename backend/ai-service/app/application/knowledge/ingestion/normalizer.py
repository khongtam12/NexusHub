
from __future__ import annotations

import re
import unicodedata
from html.parser import HTMLParser


_BLOCK_TAGS = {"article", "aside", "blockquote", "div", "dl", "dt", "dd", "figcaption", "figure", "footer", "header", "main", "nav", "ol", "p", "pre", "section", "ul"}
_IGNORED_TAGS = {"head", "noscript", "script", "style", "template"}
_HEADING_TAGS = {f"h{level}": level for level in range(1, 7)}


class _StructuredHtmlParser(HTMLParser):
    """Dependency-free parser that emits markdown-like document structure."""

    def __init__(self) -> None:
        super().__init__(convert_charrefs=True)
        self.parts: list[str] = []
        self._ignored_depth = 0
        self._heading_level: int | None = None
        self._heading_parts: list[str] = []
        self._in_table_cell = False
        self._table_cells: list[str] = []
        self._table_cell_parts: list[str] = []

    def handle_starttag(self, tag: str, attrs: list[tuple[str, str | None]]) -> None:
        tag = tag.lower()
        if tag in _IGNORED_TAGS:
            self._ignored_depth += 1
            return
        if self._ignored_depth:
            return
        if tag in _HEADING_TAGS:
            self._flush_heading()
            self._line_break()
            self._heading_level = _HEADING_TAGS[tag]
            self._heading_parts = []
        elif tag == "br":
            self._line_break()
        elif tag in _BLOCK_TAGS:
            self._flush_heading()
            self._line_break()
        elif tag == "li":
            self._line_break()
            self.parts.append("- ")
        elif tag == "tr":
            self._line_break()
            self._table_cells = []
        elif tag in {"td", "th"}:
            self._in_table_cell = True
            self._table_cell_parts = []

    def handle_endtag(self, tag: str) -> None:
        tag = tag.lower()
        if tag in _IGNORED_TAGS:
            self._ignored_depth = max(0, self._ignored_depth - 1)
            return
        if self._ignored_depth:
            return
        if tag in _HEADING_TAGS and self._heading_level is not None:
            self._flush_heading()
            self._line_break()
        elif tag in {"td", "th"} and self._in_table_cell:
            self._table_cells.append("".join(self._table_cell_parts).strip())
            self._in_table_cell = False
            self._table_cell_parts = []
        elif tag == "tr" and self._table_cells:
            self.parts.append("| " + " | ".join(self._table_cells) + " |")
            self._table_cells = []
            self._line_break()
        elif tag in _BLOCK_TAGS | {"li"}:
            self._line_break()

    def handle_data(self, data: str) -> None:
        if self._ignored_depth:
            return
        if self._heading_level is not None:
            self._heading_parts.append(data)
        elif self._in_table_cell:
            self._table_cell_parts.append(data)
        else:
            self.parts.append(data)

    def _line_break(self) -> None:
        if not self.parts or not self.parts[-1].endswith("\n"):
            self.parts.append("\n")

    def _flush_heading(self) -> None:
        if self._heading_level is None:
            return
        heading = "".join(self._heading_parts).strip()
        if heading:
            self.parts.append(f"{'#' * self._heading_level} {heading}")
        self._heading_level = None
        self._heading_parts = []

    def finish(self) -> None:
        """Flush text buffered by malformed HTML with omitted closing tags."""
        if self._heading_level is not None:
            self._flush_heading()
        elif self._in_table_cell:
            self._table_cells.append("".join(self._table_cell_parts).strip())
            if self._table_cells:
                self.parts.append("| " + " | ".join(self._table_cells) + " |")


def normalize_html(source: str) -> str:
    """Create deterministic text while retaining headings, lists, and tables."""
    if not source:
        return ""

    parser = _StructuredHtmlParser()
    parser.feed(source)
    parser.close()
    parser.finish()
    text = unicodedata.normalize("NFKC", "".join(parser.parts))
    text = text.replace("\u200b", "").replace("\u200c", " ").replace("\u200d", " ").replace("\ufeff", "")
    text = re.sub(r"[^\S\n]+", " ", text)
    text = re.sub(r" *\n *", "\n", text)
    text = re.sub(r"\n{3,}", "\n\n", text)
    return text.strip()
