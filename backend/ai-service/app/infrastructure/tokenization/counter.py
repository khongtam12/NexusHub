from __future__ import annotations

from functools import lru_cache
from math import ceil

from app.application.ports.token_counter import TokenCounterPort
from app.config.settings import settings
from app.domain.token_usage import TokenCount, TokenCountMethod
from app.infrastructure.llm.types import Provider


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

        try:
            return tiktoken.encoding_for_model(model)
        except KeyError:
            return tiktoken.get_encoding("o200k_base")
    except ImportError:
        return None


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
