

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
