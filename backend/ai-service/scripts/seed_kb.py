"""Entrypoint to run app/ingestion/seed.py by hand during dev
(build-plan-v0.1.md task 2.4). Usage: `python scripts/seed_kb.py` from
`backend/ai-service/`, with QDRANT_URL/OPENSEARCH_URL/GEMINI_API_KEY set.
"""

import asyncio
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from app.infrastructure.search import opensearch as osc
from app.infrastructure.vector_store import qdrant as qc
from app.application.knowledge.seed import seed_kb
from app.application.knowledge.indexer import SEARCH_INDEX_NAME, VECTOR_COLLECTION_NAME
from app.infrastructure.llm.routing import EMBEDDING_PROFILE


async def main() -> None:
    try:
        total = await seed_kb()
        print(
            f"Seeded {total} chunks with profile={EMBEDDING_PROFILE.profile_id} "
            f"into Qdrant collection={VECTOR_COLLECTION_NAME} "
            f"and OpenSearch index={SEARCH_INDEX_NAME}"
        )
    finally:
        await osc.client.close()
        await qc.client.close()


if __name__ == "__main__":
    asyncio.run(main())
