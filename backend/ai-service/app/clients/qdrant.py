"""Qdrant client — api-contract-v0.1.md §4.4, vector leg of hybrid retrieval.

Filtering by tenant_id/visibility/owner_id/effective_to must be a payload
pre-filter on the search call itself (§6.1) — never fetch-then-filter.
Embedding model choice is still open (Milestone.md, secondary decisions not
blocking Milestone 3 step 1) — search() left unimplemented until picked.
"""

from qdrant_client import AsyncQdrantClient

from app.config import settings

client = AsyncQdrantClient(url=settings.qdrant_url)


async def search(
    collection_name: str,
    query_vector: list[float],
    tenant_id: str,
    limit: int = 10,
) -> list[dict]:
    raise NotImplementedError
