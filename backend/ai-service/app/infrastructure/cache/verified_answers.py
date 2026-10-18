"""Tenant-scoped, exact-match cache for answers that passed verification."""

from __future__ import annotations

import hashlib
import json
import re
import unicodedata
from dataclasses import asdict, dataclass
from typing import Any, Protocol
from uuid import UUID

import redis.asyncio as redis

from app.config.settings import settings

_SPACE_RE = re.compile(r"\s+")
_PREFIX = "fin:verified-answer"


class RedisLike(Protocol):
    async def get(self, name: str) -> bytes | str | None: ...
    async def set(self, name: str, value: str, ex: int) -> Any: ...
    async def incr(self, name: str) -> Any: ...


@dataclass(frozen=True)
class CachedCitation:
    chunk_id: str
    effective_to: str | None = None


@dataclass(frozen=True)
class CachedAnswer:
    text: str
    citations: tuple[CachedCitation, ...]
    source_document_ids: tuple[str, ...]


_client: redis.Redis | None = None


def _redis() -> redis.Redis:
    global _client
    if _client is None:
        _client = redis.Redis.from_url(f"redis://{settings.redis_addr}")
    return _client


def normalize_query(query: str) -> str:
    """Make harmless casing/whitespace differences hit the same exact cache key."""
    return _SPACE_RE.sub(" ", unicodedata.normalize("NFKC", query).casefold()).strip()


def _epoch_key(tenant_id: UUID) -> str:
    return f"{_PREFIX}:epoch:{tenant_id}"


def _answer_key(tenant_id: UUID, bot_version_id: UUID, epoch: str, query: str) -> str:
    query_hash = hashlib.sha256(normalize_query(query).encode("utf-8")).hexdigest()
    return f"{_PREFIX}:v1:{tenant_id}:{bot_version_id}:{epoch}:{query_hash}"


async def current_epoch(tenant_id: UUID, *, client: RedisLike | None = None) -> str:
    value = await (client or _redis()).get(_epoch_key(tenant_id))
    if isinstance(value, bytes):
        value = value.decode("utf-8")
    return value or "0"


async def invalidate_tenant(tenant_id: UUID, *, client: RedisLike | None = None) -> None:
    """Advance the tenant epoch; old answer keys become unreachable without a scan."""
    await (client or _redis()).incr(_epoch_key(tenant_id))


async def get(tenant_id: UUID, bot_version_id: UUID, query: str, *, client: RedisLike | None = None) -> CachedAnswer | None:
    redis_client = client or _redis()
    epoch = await current_epoch(tenant_id, client=redis_client)
    value = await redis_client.get(_answer_key(tenant_id, bot_version_id, epoch, query))
    if value is None:
        return None
    if isinstance(value, bytes):
        value = value.decode("utf-8")
    try:
        data = json.loads(value)
        return CachedAnswer(
            text=str(data["text"]),
            citations=tuple(CachedCitation(**citation) for citation in data["citations"]),
            source_document_ids=tuple(str(item) for item in data["source_document_ids"]),
        )
    except (KeyError, TypeError, ValueError, json.JSONDecodeError):
        return None


async def put(tenant_id: UUID, bot_version_id: UUID, query: str, answer: CachedAnswer, *, client: RedisLike | None = None) -> None:
    redis_client = client or _redis()
    epoch = await current_epoch(tenant_id, client=redis_client)
    payload = json.dumps(
        {"text": answer.text, "citations": [asdict(citation) for citation in answer.citations], "source_document_ids": list(answer.source_document_ids)},
        ensure_ascii=False,
    )
    await redis_client.set(_answer_key(tenant_id, bot_version_id, epoch, query), payload, ex=settings.verified_answer_cache_ttl_seconds)
