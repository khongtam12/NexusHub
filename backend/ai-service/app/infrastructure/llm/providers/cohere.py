from app.infrastructure.http.client import client
from app.infrastructure.llm.providers.shared import endpoint, require_api_key
from app.infrastructure.llm.types import ModelRoute


async def rerank(route: ModelRoute, query: str, documents: list[str]) -> list[float]:
    key = require_api_key(route.api_key, route.api_key_env, "Cohere-compatible provider")
    response = await client.post(
        endpoint(route.base_url, "rerank"), headers={"Authorization": f"Bearer {key}"},
        json={"model": route.model, "query": query, "documents": documents}, timeout=20,
    )
    response.raise_for_status()
    scores = [0.0] * len(documents)
    for result in response.json()["results"]:
        scores[result["index"]] = result["relevance_score"]
    return scores
