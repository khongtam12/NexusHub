from app.config.settings import settings
from app.infrastructure.http.client import client
from app.infrastructure.llm.providers.shared import require_api_key


async def rerank(model: str, query: str, documents: list[str]) -> list[float]:
    key = require_api_key(settings.cohere_api_key, "COHERE_API_KEY", "Cohere")
    response = await client.post(
        "https://api.cohere.com/v2/rerank", headers={"Authorization": f"Bearer {key}"},
        json={"model": model, "query": query, "documents": documents}, timeout=20,
    )
    response.raise_for_status()
    scores = [0.0] * len(documents)
    for result in response.json()["results"]:
        scores[result["index"]] = result["relevance_score"]
    return scores
