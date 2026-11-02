from typing import Any

from app.infrastructure.http.client import client
from app.config.settings import settings
from app.infrastructure.llm.providers.shared import endpoint, require_api_key
from app.infrastructure.llm.types import EmbeddingTaskType, ModelRoute, StructuredCallResult

def to_schema(schema: Any) -> Any:
    if not isinstance(schema, dict):
        return schema
    converted = {}
    for key, value in schema.items():
        if key == "additionalProperties":
            continue
        if key == "type" and isinstance(value, str):
            converted[key] = value.upper()
        elif key == "properties" and isinstance(value, dict):
            converted[key] = {name: to_schema(item) for name, item in value.items()}
        elif key == "items":
            converted[key] = to_schema(value)
        else:
            converted[key] = value
    return converted


async def structured_call(route: ModelRoute, prompt: str, schema: dict) -> StructuredCallResult:
    key = require_api_key(route.api_key, route.api_key_env, "Gemini-compatible provider")
    response = await client.post(
        endpoint(route.base_url, f"models/{route.model}:generateContent"),
        headers={"x-goog-api-key": key},
        json={"contents": [{"parts": [{"text": prompt}]}], "generationConfig": {
            "responseMimeType": "application/json", "responseSchema": to_schema(schema)}},
        timeout=30,
    )
    response.raise_for_status()
    body = response.json()
    usage = body.get("usageMetadata") or {}
    return StructuredCallResult(
        text=body["candidates"][0]["content"]["parts"][0]["text"],
        input_tokens=usage.get("promptTokenCount"),
        output_tokens=usage.get("candidatesTokenCount"),
    )


async def embed(route: ModelRoute, text: str, task_type: EmbeddingTaskType) -> list[float]:
    key = require_api_key(route.api_key, route.api_key_env, "Gemini-compatible provider")
    response = await client.post(
        endpoint(route.base_url, f"models/{route.model}:embedContent"),
        headers={"x-goog-api-key": key},
        json={"content": {"parts": [{"text": text}]}, "taskType": task_type.value,
              "outputDimensionality": settings.embedding_dimension}, timeout=20,
    )
    response.raise_for_status()
    return response.json()["embedding"]["values"]
