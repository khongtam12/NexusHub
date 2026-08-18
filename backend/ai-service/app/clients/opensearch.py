"""OpenSearch client — api-contract-v0.1.md §4.4, BM25 leg of hybrid
retrieval. Same pre-filter rule as Qdrant applies here (§6.1). Vietnamese
tokenization strategy is still open (Milestone.md 1b noted this as unbudgeted
effort) — search() left unimplemented until picked.
"""

from opensearchpy import AsyncOpenSearch

from app.config import settings

client = AsyncOpenSearch(hosts=[settings.opensearch_url])


async def search(index: str, query: str, tenant_id: str, limit: int = 10) -> list[dict]:
    raise NotImplementedError
