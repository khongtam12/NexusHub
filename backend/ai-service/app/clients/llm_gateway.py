"""LLM Gateway — the ONLY place that knows which provider/model plays which
role. Everything else (app/pipeline/router.py, generation.py,
verification.py, retrieval.py) calls generate_draft()/route_call()/
verify_claim()/embed_text()/score_pairs() and, for the 3 structured-JSON
roles, writes schemas in one standard dialect (lowercase JSON Schema — the
same one OpenAI's Structured Outputs already uses natively); this module
converts that schema to whatever the *actual* configured provider needs.

Changing which provider plays a role (design-criteria.md §6.0: Generator
and Verifier must stay on *different* providers; Router/Embedding/Reranker
have no such constraint) is a **one-line edit to ROLE_CONFIG below** — no
other file in the codebase needs to change. This replaces the 2026-08-18
first pass at the OpenAI/Gemini swap (Milestone.md 1g), which hardcoded
each role's provider into its own function — correct behavior, but meant a
full rewrite of router.py/generation.py's schemas (Gemini-format ->
OpenAI-format) was needed just to move which provider did what. That
rewrite cost is exactly what this refactor removes for the next swap.
Embedding/Reranker joined the same ROLE_CONFIG in the code-organization-
refactor-v0.1.md D.2 pass (same day) — they used to be hardcoded to one
provider each (Gemini, Cohere) with no swap mechanism at all; reranker.py
as a separate file is gone, merged in here.

Adding a new provider for a structured-JSON role (Generator/Router/
Verifier): write `_call_<provider>()` matching `_call_gemini`/`_call_openai`,
add it to `_CALLERS`, point a ROLE_CONFIG entry at it. `_call_anthropic` is
a stub for exactly this.

Adding a new provider for Embedding or Reranker: these have genuinely
different request/response shapes per provider (unlike the 3 JSON-schema
roles, which share one shape) — write `_embed_<provider>()` /
`_rerank_<provider>()` with the same signature as the existing one, add it
to `_EMBEDDERS` / `_RERANKERS`, point ROLE_CONFIG at it. `_embed_openai` is
a stub for exactly this; there is currently only one reranker provider
wired (Cohere), so no stub exists yet for a second.
"""
from __future__ import annotations

import asyncio
import logging
from enum import Enum
from typing import Any, Callable

import httpx

from app.clients.http import client as http_client
from app.config import settings

logger = logging.getLogger(__name__)


class Provider(str, Enum):
    GEMINI = "gemini"
    OPENAI = "openai"
    ANTHROPIC = "anthropic"  # not implemented yet — see _call_anthropic
    COHERE = "cohere"


class Role(str, Enum):
    GENERATOR = "generator"
    ROUTER = "router"
    VERIFIER = "verifier"
    EMBEDDING = "embedding"
    RERANKER = "reranker"


# --- THE one place to change provider/model per role ------------------------
# (provider, model). design-criteria.md §6.0: ROLE_CONFIG[GENERATOR][0] must
# differ from ROLE_CONFIG[VERIFIER][0] — no other role pair has a
# decorrelation constraint.
#
# Generator/Router/Verifier assignment — changed 2026-08-18 (Milestone.md
# 1g): Gemini's free-tier `generateContent` quota is
# `GenerateRequestsPerDayPerProjectPerModel-FreeTier: 20`, **per model**
# (confirmed from the actual 429 error body, not assumed). Splitting
# Generator+Router+Verifier across Gemini models exhausted it in one test
# session. OpenAI is on a paid plan here (no such cap), so the two
# higher-call-volume roles (Router: 2 calls/turn; Generator: 1 call/task)
# moved there; Verifier (highest volume of all — one call *per sentence*,
# api-contract §4.6) stays on Gemini, now with the full daily budget to
# itself instead of splitting it three ways.
# Still true regardless of this assignment: 20 req/day cannot support real
# production traffic on *any* role — Gemini billing must be enabled before
# Milestone 5, independent of which role ends up on which provider.
#
# Embedding = Gemini `gemini-embedding-001` (Milestone.md 1d — MTEB-leading
# multilingual, proper asymmetric query/document task types). Reranker =
# Cohere `rerank-v4.0-pro` (Milestone.md 1d — self-hosted bge-reranker-v2-m3
# segfaulted on the dev machine's RAM loading a 2.1GB model; moved to a
# hosted API). Neither has a decorrelation constraint (not verification
# steps) and `embedContent` is a separate Gemini quota bucket from
# `generateContent`, so Embedding never competed with Generator/Router/
# Verifier for the 20/day budget above.

ROLE_CONFIG: dict[Role, tuple[Provider, str]] = {
    # Temporary production-free setup: use Gemini for the two highest-volume
    # roles until you are ready to switch Generator/Router back to OpenAI.
    Role.GENERATOR: (Provider.GEMINI, settings.generator_model),
    Role.ROUTER: (Provider.GEMINI, settings.router_model),
    Role.VERIFIER: (Provider.GEMINI, settings.verifier_model),
    Role.EMBEDDING: (Provider.GEMINI, settings.embedding_model),
    Role.RERANKER: (Provider.COHERE, settings.reranker_model),
}

ROLE_FALLBACK_CONFIG: dict[Role, list[tuple[Provider, str]]] = {
    Role.GENERATOR: [
        (Provider.GEMINI, settings.generator_model),      # primary
        (Provider.OPENAI, settings.generator_model),       # fallback
    ],
    Role.ROUTER: [
        (Provider.GEMINI, settings.router_model),
        (Provider.OPENAI, settings.router_model),
    ],
    Role.VERIFIER: [
        (Provider.GEMINI, settings.verifier_model),
        (Provider.OPENAI, settings.generator_model),
    ],
    Role.EMBEDDING: [
        (Provider.GEMINI, settings.embedding_model),
    ],
    Role.RERANKER: [
        (Provider.COHERE, settings.reranker_model),
    ],
}
_RETRIABLE_STATUS = {429, 500, 502, 503, 504}
_MAX_RETRIES_PER_PROVIDER = 2
_RETRY_DELAY_SECONDS = 1.0

EMBEDDING_DIM = 768  # smallest of gemini-embedding-001's recommended MRL sizes (768/1536/3072)


def _require_api_key(value: str, env_name: str, provider: str) -> str:
    value = (value or "").strip()
    if not value:
        raise RuntimeError(
            f"Missing {env_name}. Set it in the environment before calling {provider}."
        )
    return value

# api-contract-v0.1.md §4.6 Tier B — adversarial framing is mandatory, not a
# style choice: ask the model to find reasons the claim is NOT supported,
# never "confirm this is fine". reason must quote the source verbatim so
# Trace/audit can check the model didn't just assert a verdict.
_VERIFY_SYSTEM_PROMPT = """Bạn là bộ kiểm chứng đối kháng. Nhiệm vụ: tìm lý do vì sao CLAIM KHÔNG được NGUỒN ủng hộ, không phải xác nhận nó đúng.
Chỉ trả SUPPORTED khi nguồn khẳng định/kéo theo claim một cách tường minh, không cần suy diễn thêm.
CONFLICTING nếu nguồn chứa dữ kiện kiểm chứng được (số/ngày/trạng thái/tên) khác với claim.
UNSUPPORTED là nhãn mặc định cho mọi trường hợp còn lại (nguồn im lặng, claim suy rộng hơn nguồn cho phép, bạn phân vân)."""

_VERIFY_RESPONSE_SCHEMA = {
    "type": "object",
    "properties": {
        "verdict": {"type": "string", "enum": ["SUPPORTED", "UNSUPPORTED", "CONFLICTING"]},
        "reason": {"type": "string"},
    },
    "required": ["verdict", "reason"],
    "additionalProperties": False,
}


class EmbeddingTaskType(str, Enum):
    QUERY = "RETRIEVAL_QUERY"
    DOCUMENT = "RETRIEVAL_DOCUMENT"


# --- Schema dialect conversion (Generator/Router/Verifier only) -------------
# Callers always write schemas in standard JSON Schema (lowercase types,
# `additionalProperties: false`, every property in `required` — the dialect
# OpenAI's Structured Outputs already requires natively). Converted to
# Gemini's dialect (uppercase type names, no `additionalProperties` concept)
# only here, once, regardless of which role ends up pointed at Gemini.


def _to_gemini_schema(schema: Any) -> Any:
    if not isinstance(schema, dict):
        return schema
    converted: dict[str, Any] = {}
    for key, value in schema.items():
        if key == "additionalProperties":
            continue  # no Gemini equivalent — silently dropped, not an error
        if key == "type" and isinstance(value, str):
            converted[key] = value.upper()
        elif key == "properties" and isinstance(value, dict):
            converted[key] = {k: _to_gemini_schema(v) for k, v in value.items()}
        elif key == "items":
            converted[key] = _to_gemini_schema(value)
        else:
            converted[key] = value
    return converted


async def _call_gemini(model: str, prompt: str, schema: dict[str, Any]) -> str:
    api_key = _require_api_key(settings.gemini_api_key, "GEMINI_API_KEY", "Gemini")
    body = {
        "contents": [{"parts": [{"text": prompt}]}],
        "generationConfig": {
            "responseMimeType": "application/json",
            "responseSchema": _to_gemini_schema(schema),
        },
    }
    url = f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent"
    response = await http_client.post(
        url, params={"key": api_key}, json=body, timeout=30
    )
    response.raise_for_status()
    return response.json()["candidates"][0]["content"]["parts"][0]["text"]


async def _call_openai(model: str, prompt: str, schema: dict[str, Any]) -> str:
    api_key = _require_api_key(settings.openai_api_key, "OPENAI_API_KEY", "OpenAI")
    body = {
        "model": model,
        "messages": [{"role": "user", "content": prompt}],
        "response_format": {
            "type": "json_schema",
            "json_schema": {"name": "response", "strict": True, "schema": schema},
        },
    }
    response = await http_client.post(
        "https://api.openai.com/v1/chat/completions",
        headers={"Authorization": f"Bearer {api_key}"},
        json=body,
        timeout=30,
    )
    response.raise_for_status()
    return response.json()["choices"][0]["message"]["content"]


async def _call_anthropic(model: str, prompt: str, schema: dict[str, Any]) -> str:
    raise NotImplementedError(
        "Anthropic not wired yet — no ANTHROPIC_API_KEY configured (Milestone.md "
        "1b: reserved/unused). To add it: implement this function (Anthropic's "
        "Messages API uses tool-use with input_schema for structured output, a "
        "different mechanism from Gemini/OpenAI's response-schema fields — not a "
        "drop-in), add it to _CALLERS, then point a ROLE_CONFIG entry at "
        "Provider.ANTHROPIC. No other file needs to change."
    )


_CALLERS = {
    Provider.GEMINI: _call_gemini,
    Provider.OPENAI: _call_openai,
    Provider.ANTHROPIC: _call_anthropic,
}


async def _structured_call(role: Role, prompt: str, schema: dict[str, Any]) -> str:
    provider, model = ROLE_CONFIG[role]
    return await _CALLERS[provider](model, prompt, schema)

async def _structured_call_with_fallback(role: Role, prompt: str, schema: dict[str, Any]) -> str:
    """
    Gọi structured call với cơ chế fallback tự động.

    Luồng hoạt động:
    1. Lấy danh sách fallback từ ROLE_FALLBACK_CONFIG[role]
    2. Với mỗi (provider, model), thử tối đa _MAX_RETRIES_PER_PROVIDER lần
    3. Nếu nhận 429/5xx -> sleep rồi retry, sau đó chuyển provider tiếp theo
    4. Nếu tất cả đều thất bại -> raise exception cuối cùng

    Lý do không thay _structured_call trực tiếp: Embedding và Reranker
    có shape request/response khác, không dùng _CALLERS dispatch table,
    nên giữ hai đường riêng biệt.
    """
    candidates = ROLE_FALLBACK_CONFIG.get(role, [(ROLE_CONFIG[role][0], ROLE_CONFIG[role][1])])
    last_exc: Exception | None = None

    for provider, model in candidates:
        caller = _CALLERS.get(provider)
        if caller is None:
            continue
        for attempt in range(_MAX_RETRIES_PER_PROVIDER):
            try:
                return await caller(model, prompt, schema)
            except httpx.HTTPStatusError as exc:
                if exc.response.status_code in _RETRIABLE_STATUS:
                    last_exc = exc
                    wait = _RETRY_DELAY_SECONDS * (2 ** attempt)  # exponential backoff
                    logger.warning(
                        "role=%s provider=%s status=%d attempt=%d, retrying in %.1fs",
                        role, provider, exc.response.status_code, attempt + 1, wait
                    )
                    await asyncio.sleep(wait)
                else:
                    raise  # 4xx không phải rate limit -> không retry
            except httpx.TimeoutException as exc:
                last_exc = exc
                logger.warning("role=%s provider=%s timeout attempt=%d", role, provider, attempt + 1)
        logger.warning("role=%s provider=%s exhausted retries, trying next", role, provider)

    raise last_exc or RuntimeError(f"All providers exhausted for role={role}")

async def generate_draft(prompt: str, response_schema: dict) -> str:
    """Structured-output call to whichever provider ROLE_CONFIG[GENERATOR]
    names. Returns raw JSON text — parsing into DraftSentence objects is the
    caller's job (app/pipeline/generation.py, task 3.5)."""
    return await _structured_call_with_fallback(Role.GENERATOR, prompt, response_schema)


async def route_call(prompt: str, response_schema: dict) -> str:
    """Structured-output call to whichever provider ROLE_CONFIG[ROUTER]
    names. Used by both route() and check_coverage() in
    app/pipeline/router.py (task 3.2) — same role, two decorrelated calls
    (§5.4), different prompt/schema each time."""
    return await _structured_call_with_fallback(Role.ROUTER, prompt, response_schema)


async def verify_claim(claim: str, source_text: str) -> str:
    """Structured-output call to whichever provider ROLE_CONFIG[VERIFIER]
    names, with the fixed adversarial prompt (api-contract-v0.1.md §4.6
    Tier B). Returns raw JSON text `{"verdict", "reason"}` — mapping to
    VerifierVerdict is the caller's job
    (app/pipeline/verification.py::verify_b, task 3.6)."""
    prompt = f"{_VERIFY_SYSTEM_PROMPT}\n\nCLAIM: {claim}\nNGUỒN: {source_text}"
    return await _structured_call_with_fallback(Role.VERIFIER, prompt, _VERIFY_RESPONSE_SCHEMA)


# --- Embedding ----------------------------------------------------------
# Not a "structured JSON output" call like the 3 above — genuinely different
# request/response shape per provider, so each provider gets its own
# function (same pattern as _call_gemini/_call_openai, but not sharing their
# dispatch table since the signatures differ: an embedder needs
# EmbeddingTaskType, a structured caller needs a JSON schema).


async def _embed_gemini(model: str, text: str, task_type: EmbeddingTaskType) -> list[float]:
    api_key = _require_api_key(settings.gemini_api_key, "GEMINI_API_KEY", "Gemini")
    body = {
        "content": {"parts": [{"text": text}]},
        "taskType": task_type.value,
        "outputDimensionality": EMBEDDING_DIM,
    }
    url = f"https://generativelanguage.googleapis.com/v1beta/models/{model}:embedContent"
    response = await http_client.post(
        url, params={"key": api_key}, json=body, timeout=20
    )
    response.raise_for_status()
    return response.json()["embedding"]["values"]


async def _embed_openai(model: str, text: str, task_type: EmbeddingTaskType) -> list[float]:
    raise NotImplementedError(
        "OpenAI embeddings not wired yet. Different endpoint/response shape from "
        "Gemini (POST /v1/embeddings, no task_type/asymmetric-retrieval concept, "
        "different default dimensionality) — not a drop-in. Implement here, add "
        "to _EMBEDDERS, then point ROLE_CONFIG[Role.EMBEDDING] at Provider.OPENAI. "
        "No other file needs to change."
    )


_EMBEDDERS = {
    Provider.GEMINI: _embed_gemini,
    Provider.OPENAI: _embed_openai,
}


async def embed_text(text: str, task_type: EmbeddingTaskType) -> list[float]:
    """Embedding call to whichever provider ROLE_CONFIG[EMBEDDING] names.
    Asymmetric retrieval model — query and document embeddings are NOT
    interchangeable; always pass the right EmbeddingTaskType."""
    provider, model = ROLE_CONFIG[Role.EMBEDDING]
    return await _EMBEDDERS[provider](model, text, task_type)


# --- Reranker -------------------------------------------------------------
# Also a distinct shape per provider (a rerank call, not JSON-schema
# generation) — merged in here from the former standalone app/clients/
# reranker.py (code-organization-refactor-v0.1.md D.2) so every provider
# assignment lives in the one ROLE_CONFIG table.


async def _rerank_cohere(model: str, query: str, documents: list[str]) -> list[float]:
    api_key = _require_api_key(settings.cohere_api_key, "COHERE_API_KEY", "Cohere")
    response = await http_client.post(
        "https://api.cohere.com/v2/rerank",
        headers={"Authorization": f"Bearer {api_key}"},
        json={"model": model, "query": query, "documents": documents},
        timeout=20,
    )
    response.raise_for_status()
    scores = [0.0] * len(documents)
    for result in response.json()["results"]:
        scores[result["index"]] = result["relevance_score"]
    return scores


_RERANKERS = {
    Provider.COHERE: _rerank_cohere,
}


async def score_pairs(query: str, documents: list[str]) -> list[float]:
    """One relevance score per document, same order as `documents`, from
    whichever provider ROLE_CONFIG[RERANKER] names. Scores are provider-
    defined (Cohere returns [0, 1]) — callers should only compare scores
    from the same call, not assume a fixed scale across providers."""
    if not documents:
        return []
    provider, model = ROLE_CONFIG[Role.RERANKER]
    return await _RERANKERS[provider](model, query, documents)
