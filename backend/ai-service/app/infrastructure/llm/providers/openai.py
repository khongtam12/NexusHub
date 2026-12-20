from app.config.settings import settings
from app.infrastructure.http.client import client
from app.infrastructure.llm.providers.shared import endpoint, require_api_key
from app.infrastructure.llm.types import (
    EmbeddingCallResult,
    EmbeddingTaskType,
    ModelRoute,
    StructuredCallResult,
)

async def structured_call(route: ModelRoute, prompt: str, schema: dict) -> StructuredCallResult:
    key = require_api_key(route.api_key, route.api_key_env, "OpenAI-compatible provider")
    response = await client.post(
        endpoint(route.base_url, "chat/completions"),
        headers={"Authorization": f"Bearer {key}"},
        json={"model": route.model, "messages": [{"role": "user", "content": prompt}],
              "response_format": {"type": "json_schema", "json_schema": {
                  "name": "response", "strict": True, "schema": schema}}}, timeout=30,
    )
    response.raise_for_status()
    body = response.json()
    usage = body.get("usage") or {}
    return StructuredCallResult(
        text=body["choices"][0]["message"]["content"],
        input_tokens=usage.get("prompt_tokens") or usage.get("input_tokens"),
        output_tokens=usage.get("completion_tokens") or usage.get("output_tokens"),
    )


async def embed(route: ModelRoute, text: str, task_type: EmbeddingTaskType) -> EmbeddingCallResult:
    key = require_api_key(route.api_key, route.api_key_env, "OpenAI-compatible provider")
    response = await client.post(
        endpoint(route.base_url, "embeddings"), headers={"Authorization": f"Bearer {key}"},
        json={"model": route.model, "input": text, "dimensions": settings.embedding_dimension},
        timeout=20,
    )
    response.raise_for_status()
    body = response.json()
    usage = body.get("usage") or {}
    prompt_tokens = usage.get("prompt_tokens") or usage.get("total_tokens")
    return EmbeddingCallResult(
        vector=body["data"][0]["embedding"],
        input_tokens=int(prompt_tokens) if prompt_tokens is not None else None,
    )
