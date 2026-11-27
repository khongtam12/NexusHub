"""Tenant-scoped, exact-match cache for answers that passed verification."""

from __future__ import annotations

import hashlib
import json
import re
import unicodedata
from dataclasses import asdict, dataclass
from datetime import datetime, timezone
from typing import Any, Protocol
from uuid import UUID

import redis.asyncio as redis

from app.config.settings import settings
from app.domain.knowledge.access import KnowledgeScope

_SPACE_RE = re.compile(r"\s+")
_PREFIX = "fin:verified-answer"


class RedisLike(Protocol):
    async def get(self, name: str) -> bytes | str | None: ...
    async def eval(self, script: str, numkeys: int, *args: str) -> Any: ...
    async def incr(self, name: str) -> Any: ...


@dataclass(frozen=True)
class CachedCitation:
    chunk_id: str
    effective_to: str | None = None
    document_id: str | None = None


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


def _answer_key(tenant_id: UUID, bot_version_id: UUID, epoch: str, query: str, scope: KnowledgeScope) -> str:
    query_hash = hashlib.sha256(normalize_query(query).encode("utf-8")).hexdigest()
    return f"{_PREFIX}:v3:{tenant_id}:{bot_version_id}:{epoch}:{scope.value}:{query_hash}"


_CHECK_EPOCH = "if (redis.call('GET', KEYS[1]) or '0') ~= ARGV[1] then return nil end\n"
_GET = _CHECK_EPOCH + "return redis.call('GET', KEYS[2])"
_PUT = _CHECK_EPOCH + "return redis.call('SET', KEYS[2], ARGV[2], 'EX', ARGV[3])"


async def current_epoch(tenant_id: UUID, *, client: RedisLike | None = None) -> str:
    value = await (client or _redis()).get(_epoch_key(tenant_id))
    if isinstance(value, bytes):
        value = value.decode("utf-8")
    return value or "0"


async def invalidate_tenant(tenant_id: UUID, *, client: RedisLike | None = None) -> None:
    """Advance the tenant epoch; old answer keys become unreachable without a scan."""
    await (client or _redis()).incr(_epoch_key(tenant_id))


async def get(tenant_id: UUID, bot_version_id: UUID, query: str, *, scope: KnowledgeScope, epoch: str, client: RedisLike | None = None) -> CachedAnswer | None:
    redis_client = client or _redis()
    value = await redis_client.eval(_GET, 2, _epoch_key(tenant_id), _answer_key(tenant_id, bot_version_id, epoch, query, scope), epoch)
    if value is None:
        return None
    if isinstance(value, bytes):
        value = value.decode("utf-8")
    try:
        data = json.loads(value)
        if not isinstance(data, dict) or data.get("schema_version") != 3:
            return None
        answer = CachedAnswer(
            text=str(data["text"]),
            citations=tuple(CachedCitation(**citation) for citation in data["citations"]),
            source_document_ids=tuple(str(item) for item in data["source_document_ids"]),
        )
        now = datetime.now(timezone.utc)
        for citation in answer.citations:
            if citation.effective_to:
                expiry = datetime.fromisoformat(citation.effective_to.replace("Z", "+00:00"))
                if expiry.tzinfo is None:
                    expiry = expiry.replace(tzinfo=timezone.utc)
                if expiry < now:
                    return None
        return answer
    except (KeyError, TypeError, ValueError, json.JSONDecodeError):
        return None


async def put(tenant_id: UUID, bot_version_id: UUID, query: str, answer: CachedAnswer, *, scope: KnowledgeScope, epoch: str, client: RedisLike | None = None) -> bool:
    redis_client = client or _redis()
    payload = json.dumps(
        {"schema_version": 3, "text": answer.text, "citations": [asdict(citation) for citation in answer.citations], "source_document_ids": list(answer.source_document_ids)},
        ensure_ascii=False,
    )
    return bool(await redis_client.eval(_PUT, 2, _epoch_key(tenant_id), _answer_key(tenant_id, bot_version_id, epoch, query, scope), epoch, payload, str(settings.verified_answer_cache_ttl_seconds)))
