from app.config.settings import settings
from app.infrastructure.http.client import client
from app.infrastructure.llm.providers.shared import require_api_key
from app.infrastructure.llm.types import EmbeddingTaskType

async def structured_call(model: str, prompt: str, schema: dict) -> str:
    key = require_api_key(settings.openai_api_key, "OPENAI_API_KEY", "OpenAI")
    response = await client.post(
        "https://api.openai.com/v1/chat/completions",
        headers={"Authorization": f"Bearer {key}"},
        json={"model": model, "messages": [{"role": "user", "content": prompt}],
              "response_format": {"type": "json_schema", "json_schema": {
                  "name": "response", "strict": True, "schema": schema}}}, timeout=30,
    )
    response.raise_for_status()
    return response.json()["choices"][0]["message"]["content"]


async def embed(model: str, text: str, task_type: EmbeddingTaskType) -> list[float]:
    key = require_api_key(settings.openai_api_key, "OPENAI_API_KEY", "OpenAI")
    response = await client.post(
        "https://api.openai.com/v1/embeddings", headers={"Authorization": f"Bearer {key}"},
        json={"model": model, "input": text, "dimensions": settings.embedding_dimension}, timeout=20,
    )
    response.raise_for_status()
    return response.json()["data"][0]["embedding"]
