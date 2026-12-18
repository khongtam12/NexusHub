"""Lightweight multilingual helpers for customer-facing system messages."""

from __future__ import annotations

import asyncio
import json
import logging
import re

from app.domain.observability.usage_models import UsageOperation
from app.infrastructure.llm import gateway as llm_gateway
from app.infrastructure.observability.usage_context import usage_scope

logger = logging.getLogger(__name__)

# Characters unique to Vietnamese orthography (never appear in English, French,
# Spanish, German, Japanese, Korean, Chinese, etc.).
_VI_UNIQUE_CHARS_RE = re.compile(
    r"[ăâđêôơưĂÂĐÊÔƠƯ"
    r"ảãạằắẳẵặầấẩẫậẻẽẹềếểễệỉĩịỏõọồốổỗộờớởỡợủũụừứửữựỳỷỹỵ"
    r"ẢÃẠẰẮẲẴẶẦẤẨẪẬẺẼẸỀẾỂỄỆỈĨỊỎÕỌỒỐỔỖỘỜỚỞỠỢỦŨỤỪỨỬỮỰỲỶỸỴ]"
)

# High-signal ASCII Vietnamese bigrams/words for unaccented Vietnamese messages.
_VI_ASCII_HINT_RE = re.compile(
    r"\b(chinh sach|van chuyen|don hang|bao nhieu|nhu the nao|la gi|cho minh|cho toi|kiem tra|goi dich vu|ho tro)\b",
    re.IGNORECASE,
)

_TRANSLATE_SCHEMA = {
    "type": "object",
    "properties": {
        "text": {"type": "string"},
    },
    "required": ["text"],
    "additionalProperties": False,
}


def is_likely_vietnamese(text: str | None) -> bool:
    """Return True when customer text is empty or clearly Vietnamese."""
    cleaned = (text or "").strip()
    if not cleaned:
        return True
    if _VI_UNIQUE_CHARS_RE.search(cleaned):
        return True
    if _VI_ASCII_HINT_RE.search(cleaned):
        return True
    return False


async def localize_system_message(
    *,
    customer_text: str | None,
    vi_text: str,
    en_fallback: str | None = None,
) -> str:
    """Render a customer-facing system message in the exact language of customer_text.

    Fast-paths Vietnamese with zero LLM latency. For any other language (English,
    Japanese, Korean, Chinese, French, Spanish, Thai, etc.), translates naturally
    while preserving numbers, quoted excerpts, and bullet structure.
    """
    if is_likely_vietnamese(customer_text):
        return vi_text

    sample = (customer_text or "").strip()[:300]
    source = en_fallback or vi_text
    prompt = (
        "Translate the customer-support system message below into the EXACT language "
        "used in the customer's message (e.g. English, Japanese, Korean, Chinese, French, "
        "Spanish, German, Thai, etc.).\n"
        "Rules:\n"
        "1. Keep the tone polite, concise, and natural for customer support.\n"
        "2. Preserve all numbers, quoted customer text, and bullet list formatting.\n"
        "3. Output ONLY the translated message in JSON field `text`.\n\n"
        f"Customer message: {json.dumps(sample, ensure_ascii=False)}\n"
        f"System message to localize: {json.dumps(source, ensure_ascii=False)}"
    )
    try:
        async with asyncio.timeout(4.0):
            with usage_scope(operation=UsageOperation.TRANSLATE):
                raw = await llm_gateway.generate_draft(prompt, _TRANSLATE_SCHEMA)
            parsed = json.loads(raw)
            translated = str(parsed.get("text") or "").strip()
            if translated:
                return translated[:1800]
    except Exception:
        logger.debug("system message localization fell back to default copy", exc_info=True)
    return en_fallback or vi_text

