"""api-contract-v0.1.md §4.4 — Retrieval / RAG (track = info).

ACL/effective_to filtering is pre-filter at the index layer (Qdrant/OpenSearch
payload filter) — never fetch-then-filter in Python (§6.1).
"""

from app.schemas.pipeline_io import RetrievalInput, RetrievalOutput


async def run(data: RetrievalInput) -> RetrievalOutput:
    raise NotImplementedError
