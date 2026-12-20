from app.infrastructure.http.client import client
from app.infrastructure.llm.providers.shared import endpoint, require_api_key
from app.infrastructure.llm.types import ModelRoute, RerankCallResult


async def rerank(route: ModelRoute, query: str, documents: list[str]) -> RerankCallResult:
    key = require_api_key(route.api_key, route.api_key_env, "Cohere-compatible provider")
    response = await client.post(
        endpoint(route.base_url, "rerank"), headers={"Authorization": f"Bearer {key}"},
        json={"model": route.model, "query": query, "documents": documents}, timeout=20,
    )
    response.raise_for_status()
    body = response.json()
    scores = [0.0] * len(documents)
    for result in body["results"]:
        scores[result["index"]] = result["relevance_score"]
    billed_raw = ((body.get("meta") or {}).get("billed_units") or {}).get("search_units")
    billed_units = int(billed_raw) if billed_raw is not None else None
    return RerankCallResult(scores=scores, billed_units=billed_units)
