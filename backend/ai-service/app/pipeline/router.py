"""api-contract-v0.1.md §4.2 — Router (+ Coverage Check).

route() and check_coverage() are two separate model calls, decorrelated:
coverage check only sees redacted_text + tasks, never the router's reasoning.
"""

from app.schemas.pipeline_io import RouterInput, RouterOutput


async def route(data: RouterInput) -> RouterOutput:
    raise NotImplementedError


async def check_coverage(redacted_text: str, tasks: list) -> dict:
    raise NotImplementedError
