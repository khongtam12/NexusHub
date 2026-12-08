from __future__ import annotations

import logging
import os
from functools import lru_cache
from hashlib import sha1, sha256
from math import ceil
from pathlib import Path

from app.application.ports.token_counter import TokenCounterPort
from app.config.settings import settings
from app.domain.token_usage import TokenCount, TokenCountMethod
from app.infrastructure.llm.types import Provider


logger = logging.getLogger(__name__)

# Match the vocabularies and content hashes in the pinned tiktoken release.
_VOCABULARY_SHA256 = {
    "cl100k_base": "223921b76ee99bde995b7ff738513eef100fb51d18c93597a113bcffe865b2a7",
    "o200k_base": "446a9538cb6c348e3516120d7c08b09f57c36495e2acfffe59a5bf8b0cfb1a2d",
}

_PROVIDER_CHAR_RATIOS = {
    Provider.GEMINI: 3.5,
    Provider.ANTHROPIC: 3.5,
    Provider.COHERE: 3.5,
}


def _with_margin(tokens: int, margin_percent: float) -> int:
    return ceil(tokens * (1 + margin_percent / 100))


@lru_cache(maxsize=32)
def _openai_encoding(model: str):
    try:
        import tiktoken
        from tiktoken.model import encoding_name_for_model
    except ImportError:
        return None

    try:
        name = encoding_name_for_model(model)
    except KeyError:
        name = "o200k_base"

    cache_dir = os.environ.get("TIKTOKEN_CACHE_DIR")
    expected_hash = _VOCABULARY_SHA256.get(name)
    if not cache_dir or expected_hash is None:
        return None

    url = f"https://openaipublic.blob.core.windows.net/encodings/{name}.tiktoken"
    cache_file = Path(cache_dir) / sha1(url.encode()).hexdigest()
    try:
        with cache_file.open("rb") as vocabulary:
            valid = sha256(vocabulary.read()).hexdigest() == expected_hash
    except OSError:
        valid = False
    # tiktoken downloads on missing/corrupt cache; use the existing estimate instead.
    if not valid:
        logger.warning("Local tokenizer vocabulary unavailable encoding=%s; using estimate", name)
        return None
    return tiktoken.get_encoding(name)


class LocalTokenCounter(TokenCounterPort):

    def __init__(self, provider: Provider, model: str, safety_margin_percent: float) -> None:
        self.provider_enum = provider
        self.provider = provider.value
        self.model = model
        self.safety_margin_percent = safety_margin_percent

    def count(self, text: str) -> TokenCount:
        if self.provider_enum is Provider.OPENAI:
            encoding = _openai_encoding(self.model)
            if encoding is not None:
                tokens = len(encoding.encode(text))
                return self._result(tokens, TokenCountMethod.LOCAL_TOKENIZER, exact=True)

        ratio = _PROVIDER_CHAR_RATIOS.get(self.provider_enum, 3.0)
        tokens = ceil(len(text) / ratio) if text else 0
        method = (
            TokenCountMethod.PROVIDER_ESTIMATE
            if self.provider_enum in _PROVIDER_CHAR_RATIOS
            else TokenCountMethod.FALLBACK_ESTIMATE
        )
        return self._result(tokens, method, exact=False)

    def _result(self, tokens: int, method: TokenCountMethod, *, exact: bool) -> TokenCount:
        return TokenCount(
            tokens=tokens,
            budget_tokens=_with_margin(tokens, self.safety_margin_percent),
            method=method,
            provider=self.provider,
            model=self.model,
            exact=exact,
            safety_margin_percent=self.safety_margin_percent,
        )


@lru_cache(maxsize=64)
def counter_for(provider: Provider, model: str) -> LocalTokenCounter:
    return LocalTokenCounter(
        provider,
        model,
        settings.token_count_safety_margin_percent,
    )
