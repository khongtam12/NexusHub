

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
        self.alt_texts: list[str] = []
        self.image_urls: set[str] = set()
        self.image_count = 0

    def handle_starttag(self, tag: str, attrs: list[tuple[str, str | None]]) -> None:
        if tag.lower() != "img":
            return
        self.image_count += 1
        attributes = dict(attrs)
        if attributes.get("src"):
            self.image_urls.add(attributes["src"])
        alt = (attributes.get("alt") or attributes.get("title") or "").strip()
        if alt:
            self.alt_texts.append(alt)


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
    """Collect image descriptions without downloading or inferring binary image data."""
    parser = _HtmlImageParser()
    parser.feed(source_html)
    parser.close()
    markdown_images = list(_MARKDOWN_IMAGE_RE.finditer(source_html))
    markdown_alt = [match.group(1).strip() for match in markdown_images if match.group(1).strip()]

    descriptions = [*parser.alt_texts, *markdown_alt]
    known_image_urls = {*parser.image_urls, *(match.group(2).strip() for match in markdown_images)}
    image_count = parser.image_count + len(markdown_images)
    for attachment in attachments:
        if not _is_image_attachment(attachment):
            continue
        attachment_url = str(attachment.get("url") or "").strip()
        if not attachment_url or attachment_url not in known_image_urls:
            image_count += 1
        known_image_urls.add(attachment_url)
        text = _attachment_text(attachment)
        if text:
            descriptions.append(text)

    unique_descriptions = list(dict.fromkeys(description for description in descriptions if description))
    missing_text_count = max(0, image_count - len(unique_descriptions))
    if not unique_descriptions:
        return ImageContext(text="", image_count=image_count, missing_text_count=missing_text_count)

    sections = ["## Image context"]
    sections.extend(f"- Image description: {description}" for description in unique_descriptions)
    return ImageContext(text="\n".join(sections), image_count=image_count, missing_text_count=missing_text_count)


def append_image_context(normalized_text: str, image_context: ImageContext) -> str:
    if not image_context.text:
        return normalized_text
    return f"{normalized_text.rstrip()}\n\n{image_context.text}".strip()


_PDF_PAGE_RE = re.compile(r"^PDF page\s+(\d+)$", re.IGNORECASE)


def media_references_for_section(
    section_path: Iterable[str], attachments: Iterable[dict[str, Any]]
) -> list[MediaReference]:

    page_number = next(
        (int(match.group(1)) for item in reversed(list(section_path))
         if (match := _PDF_PAGE_RE.match(item.strip()))),
        None,
    )
    if page_number is None:
        return []

    references: list[MediaReference] = []
    for attachment in attachments:
        try:
            attachment_page = int(attachment.get("pageNumber"))
        except (TypeError, ValueError):
            continue
        if not _is_image_attachment(attachment) or attachment_page != page_number:
            continue
        asset_id = str(attachment.get("id") or "").strip()
        url = str(attachment.get("url") or "").strip()
        content_type = str(attachment.get("contentType") or attachment.get("mimeType") or "").strip()
        if not (asset_id and url and content_type):
            continue
        references.append(MediaReference(
            asset_id=asset_id,
            url=url,
            content_type=content_type,
            label=str(attachment.get("fileName") or attachment.get("caption") or "").strip() or None,
            page_number=page_number,
            source_locator=str(attachment.get("sourceLocator") or "").strip() or None,
            confidence=0.90,
        ))
    return references
