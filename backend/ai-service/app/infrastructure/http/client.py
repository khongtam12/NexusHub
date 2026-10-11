

from __future__ import annotations

import httpx

client = httpx.AsyncClient()


async def close() -> None:
    await client.aclose()
