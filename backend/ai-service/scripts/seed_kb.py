"""Entrypoint to run app/ingestion/seed.py by hand during dev
(build-plan-v0.1.md task 2.4). Usage: `python scripts/seed_kb.py` from
`backend/ai-service/`, with QDRANT_URL/OPENSEARCH_URL/GEMINI_API_KEY set.
"""

import asyncio
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from app.clients import opensearch as osc  # noqa: E402
from app.clients import qdrant as qc  # noqa: E402
from app.ingestion.seed import seed_kb  # noqa: E402


async def main() -> None:
    try:
        total = await seed_kb()
        print(f"Seeded {total} chunks into Qdrant + OpenSearch (collection/index: kb_chunks)")
    finally:
        await osc.client.close()
        await qc.client.close()


if __name__ == "__main__":
    asyncio.run(main())
