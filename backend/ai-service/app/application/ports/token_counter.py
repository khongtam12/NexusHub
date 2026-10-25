
from __future__ import annotations

from typing import Protocol

from app.domain.token_usage import TokenCount


class TokenCounterPort(Protocol):
    provider: str
    model: str

    def count(self, text: str) -> TokenCount: ...
