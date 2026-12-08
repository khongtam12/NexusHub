

from __future__ import annotations

from dataclasses import dataclass
from html.parser import HTMLParser
import re
from typing import Any, Iterable

from app.domain.knowledge.models import MediaReference


_MARKDOWN_IMAGE_RE = re.compile(r"!\[([^\]]*)\]\(([^)]+)\)")
_IMAGE_SUFFIXES = (".png", ".jpg", ".jpeg", ".webp", ".gif", ".svg")


@dataclass(frozen=True)
class ImageContext:
    text: str
    image_count: int
    missing_text_count: int


class _HtmlImageParser(HTMLParser):
    def __init__(self) -> None:
        super().__init__(convert_charrefs=True)
        self.images: list[tuple[str, str]] = []

    def handle_starttag(self, tag: str, attrs: list[tuple[str, str | None]]) -> None:
        if tag.lower() != "img":
            return
        attributes = dict(attrs)
        url = (attributes.get("src") or "").strip()
        alt = (attributes.get("alt") or "").strip() or (attributes.get("title") or "").strip()
        self.images.append((url, alt))


def _is_image_attachment(attachment: dict[str, Any]) -> bool:
    content_type = str(attachment.get("contentType") or attachment.get("mimeType") or "").lower()
    name = str(attachment.get("fileName") or attachment.get("name") or attachment.get("url") or "").lower()
    return content_type.startswith("image/") or name.endswith(_IMAGE_SUFFIXES)


def _attachment_text(attachment: dict[str, Any]) -> str:
    candidates = (
        attachment.get("altText"),
        attachment.get("alt"),
        attachment.get("caption"),
        attachment.get("ocrText"),
        attachment.get("extractedText"),
    )
    parts = [str(value).strip() for value in candidates if value and str(value).strip()]
    text = "\n".join(dict.fromkeys(parts))
    page_number = attachment.get("pageNumber")
    if text and page_number is not None:
        return f"PDF page {page_number}: {text}"
    return text


def image_context_from_content(source_html: str, attachments: Iterable[dict[str, Any]] = ()) -> ImageContext:
    parser = _HtmlImageParser()
    parser.feed(source_html)
    parser.close()
    attachment_images: list[tuple[str, str, str]] = []
    ids_by_url: dict[str, set[str]] = {}
    for attachment in attachments:
        if not _is_image_attachment(attachment):
            continue
        url = str(attachment.get("url") or "").strip()
        asset_id = str(attachment.get("id") or attachment.get("assetId") or "").strip()
        attachment_images.append((asset_id, url, _attachment_text(attachment)))
        if asset_id and url:
            ids_by_url.setdefault(url, set()).add(asset_id)

    described_images: dict[tuple[str, str], bool] = {}
    descriptions: dict[str, None] = {}

    def record(url: str, description: str, asset_id: str = "") -> None:
        if not asset_id and url:
            matching_ids = ids_by_url.get(url)
            # Do not merge distinct assets when a URL is ambiguous.
            if matching_ids and len(matching_ids) == 1:
                asset_id = next(iter(matching_ids))
        if asset_id:
            key = ("asset", asset_id)
        elif url:
            key = ("url", url)
        else:
            key = ("occurrence", str(len(described_images)))
        described_images[key] = described_images.get(key, False) or bool(description)
        if description:
            descriptions.setdefault(description, None)

    for url, description in parser.images:
        record(url, description)
    for match in _MARKDOWN_IMAGE_RE.finditer(source_html):
        record(match.group(2).strip(), match.group(1).strip())
    for asset_id, url, description in attachment_images:
        record(url, description, asset_id)

    image_count = len(described_images)
    missing_text_count = sum(not described for described in described_images.values())
    if not descriptions:
        return ImageContext(text="", image_count=image_count, missing_text_count=missing_text_count)

    sections = ["## Image context"]
    sections.extend(f"- Image description: {description}" for description in descriptions)
    return ImageContext(text="\n".join(sections), image_count=image_count, missing_text_count=missing_text_count)


def append_image_context(normalized_text: str, image_context: ImageContext) -> str:
    if not image_context.text:
        return normalized_text
    return f"{normalized_text.rstrip()}\n\n{image_context.text}".strip()


_PDF_PAGE_RE = re.compile(r"^PDF page\s+(\d+)$", re.IGNORECASE)
_MD_HEADING_RE = re.compile(r"^(#{1,6})\s+(.*)$")
_LEVEL2_HEADING_RE = re.compile(r"^##(?!#)\s+(.*)$")

# A slide divider such as "1. Project Overview" is too short to answer anything on
# its own; it reads better as the lead-in of the page that follows it.
PDF_TITLE_ONLY_MAX_CHARS = 60


def _attachment_pages(attachments: Iterable[dict[str, Any]]) -> set[int]:
    pages: set[int] = set()
    for attachment in attachments:
        if not _is_image_attachment(attachment):
            continue
        try:
            pages.add(int(attachment.get("pageNumber")))
        except (TypeError, ValueError):
            continue
    return pages


def prepare_pdf_text_for_index(text: str, attachments: Iterable[dict[str, Any]] = ()) -> str:
    """Tidy uploaded-PDF text for chunking without changing the stored article.

    PDF images reach answers through their page number, so the image links are
    dropped from the indexed text. A page that holds only a short title and no
    image is folded into the next page instead of becoming a chunk of its own.
    """
    pages_with_images = _attachment_pages(attachments)
    sections: list[tuple[str | None, list[str]]] = [(None, [])]
    for line in text.split("\n"):
        if _LEVEL2_HEADING_RE.match(line.strip()):
            sections.append((line.strip(), []))
        else:
            sections[-1][1].append(line)

    def page_of(heading: str | None) -> int | None:
        match = _LEVEL2_HEADING_RE.match(heading or "")
        page = _PDF_PAGE_RE.match(match.group(1).strip()) if match else None
        return int(page.group(1)) if page else None

    output: list[str] = []
    carried = ""
    for index, (heading, lines) in enumerate(sections):
        body = "\n".join(lines).strip()
        page = page_of(heading)
        if page is None:
            if carried:
                output.append(carried)
                carried = ""
            if heading:
                output.append(heading)
            if body:
                output.append(body)
            continue

        without_images = re.sub(r"\n{3,}", "\n\n", _MARKDOWN_IMAGE_RE.sub("", body)).strip()
        has_images = page in pages_with_images or without_images != body
        if not without_images and has_images:
            # Keep an image-only page findable through its links, as before.
            without_images = body
        title_only = bool(without_images) and not has_images and len(without_images) < PDF_TITLE_ONLY_MAX_CHARS
        if carried:
            without_images = f"{carried}\n\n{without_images}".strip()
            carried = ""

        next_heading = sections[index + 1][0] if index + 1 < len(sections) else None
        if title_only and page_of(next_heading) is not None:
            carried = without_images
            continue
        if without_images:
            output.extend([heading, without_images])

    if carried:
        output.append(carried)
    return "\n\n".join(part for part in output if part).strip()


def _normalize_section_key(section_path: Iterable[str]) -> tuple[str, ...]:
    return tuple(item.strip().casefold() for item in section_path if item and item.strip())


class _SectionImageParser(HTMLParser):
    def __init__(self) -> None:
        super().__init__(convert_charrefs=True)
        self._stack: list[tuple[int, str]] = []
        self._heading_level: int | None = None
        self._heading_parts: list[str] = []
        self.images_by_section: dict[tuple[str, ...], list[str]] = {}

    def _current_key(self) -> tuple[str, ...]:
        return tuple(title.casefold() for _, title in self._stack)

    def _push_heading(self, level: int, title: str) -> None:
        cleaned = title.strip()
        if not cleaned:
            return
        while self._stack and self._stack[-1][0] >= level:
            self._stack.pop()
        self._stack.append((level, cleaned))

    def _record_url(self, url: str) -> None:
        cleaned = url.strip()
        if not cleaned:
            return
        key = self._current_key()
        bucket = self.images_by_section.setdefault(key, [])
        if cleaned not in bucket:
            bucket.append(cleaned)

    def handle_starttag(self, tag: str, attrs: list[tuple[str, str | None]]) -> None:
        lower = tag.lower()
        if lower in {"h1", "h2", "h3", "h4", "h5", "h6"}:
            self._heading_level = int(lower[1])
            self._heading_parts = []
        elif lower == "img":
            attributes = dict(attrs)
            src = (attributes.get("src") or "").strip()
            if src:
                self._record_url(src)

    def handle_endtag(self, tag: str) -> None:
        lower = tag.lower()
        if lower in {"h1", "h2", "h3", "h4", "h5", "h6"} and self._heading_level is not None:
            self._push_heading(self._heading_level, "".join(self._heading_parts))
            self._heading_level = None
            self._heading_parts = []

    def handle_data(self, data: str) -> None:
        if self._heading_level is not None:
            self._heading_parts.append(data)
            return
        for line in data.splitlines():
            stripped = line.strip()
            if heading := _MD_HEADING_RE.match(stripped):
                self._push_heading(len(heading.group(1)), heading.group(2))
            for match in _MARKDOWN_IMAGE_RE.finditer(line):
                self._record_url(match.group(2))


def section_image_urls_from_content(source: str) -> dict[tuple[str, ...], list[str]]:
    if not source:
        return {}
    parser = _SectionImageParser()
    parser.feed(source)
    parser.close()
    return parser.images_by_section


def _build_media_reference(
    attachment: dict[str, Any], *, page_number: int | None = None
) -> MediaReference | None:
    if not _is_image_attachment(attachment):
        return None
    asset_id = str(attachment.get("id") or attachment.get("assetId") or "").strip()
    url = str(attachment.get("url") or "").strip()
    content_type = str(attachment.get("contentType") or attachment.get("mimeType") or "").strip()
    if not (asset_id and url and content_type):
        return None
    return MediaReference(
        asset_id=asset_id,
        url=url,
        content_type=content_type,
        label=str(attachment.get("fileName") or attachment.get("caption") or "").strip() or None,
        page_number=page_number,
        source_locator=str(attachment.get("sourceLocator") or "").strip() or None,
        confidence=0.90,
    )


def _url_matches_attachment(candidate_url: str, attachment_url: str, asset_id: str) -> bool:
    if not candidate_url:
        return False
    if attachment_url and (candidate_url == attachment_url or candidate_url.endswith(attachment_url)):
        return True
    return bool(asset_id and f"/{asset_id}" in candidate_url)


def media_references_for_section(
    section_path: Iterable[str],
    attachments: Iterable[dict[str, Any]],
    *,
    chunk_content: str = "",
    section_image_urls: dict[tuple[str, ...], list[str]] | None = None,
) -> list[MediaReference]:
    section_items = list(section_path)
    attachment_list = list(attachments)
    if not attachment_list:
        return []

    page_number = next(
        (int(match.group(1)) for item in reversed(section_items)
         if (match := _PDF_PAGE_RE.match(item.strip()))),
        None,
    )
    if page_number is not None:
        references: list[MediaReference] = []
        for attachment in attachment_list:
            try:
                attachment_page = int(attachment.get("pageNumber"))
            except (TypeError, ValueError):
                continue
            if attachment_page != page_number:
                continue
            ref = _build_media_reference(attachment, page_number=page_number)
            if ref is not None:
                references.append(ref)
        return references

    section_key = _normalize_section_key(section_items)
    if section_key and section_key[-1] == "image context":
        return []

    candidate_urls: list[str] = []
    if chunk_content:
        for match in _MARKDOWN_IMAGE_RE.finditer(chunk_content):
            url = match.group(2).strip()
            if url and url not in candidate_urls:
                candidate_urls.append(url)
    if section_image_urls and section_key:
        for url in section_image_urls.get(section_key, ()):
            if url not in candidate_urls:
                candidate_urls.append(url)

    references = []
    seen_asset_ids: set[str] = set()
    for attachment in attachment_list:
        if attachment.get("pageNumber") is not None:
            continue
        asset_id = str(attachment.get("id") or attachment.get("assetId") or "").strip()
        attachment_url = str(attachment.get("url") or "").strip()
        if not asset_id or asset_id in seen_asset_ids:
            continue
        matched = (
            (bool(chunk_content) and bool(attachment_url) and attachment_url in chunk_content)
            or any(_url_matches_attachment(url, attachment_url, asset_id) for url in candidate_urls)
        )
        if not matched:
            continue
        ref = _build_media_reference(attachment, page_number=None)
        if ref is not None:
            seen_asset_ids.add(asset_id)
            references.append(ref)
    return references
