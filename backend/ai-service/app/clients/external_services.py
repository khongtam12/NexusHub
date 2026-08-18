"""HTTP clients for the 4 external services — api-contract-v0.1.md §3.

No service-to-service auth exists between these services (§0.2) — callers of
get_contact() must verify the returned tenantId matches the tenant of the
conversation being processed before using any other field (§3.1); this
client does not do that check itself.
"""

import httpx

from app.config import settings


async def get_contact(contact_id: str) -> dict:
    """api-contract-v0.1.md §3.1 — GET /api/v1/contacts/{id}."""
    async with httpx.AsyncClient(base_url=settings.contact_service_base_url) as client:
        response = await client.get(f"/api/v1/contacts/{contact_id}")
        response.raise_for_status()
        return response.json()


async def get_conversation(conversation_id: str) -> dict:
    """api-contract-v0.1.md §3.2 — GET /api/v1/conversations/{id}."""
    async with httpx.AsyncClient(base_url=settings.conversation_service_base_url) as client:
        response = await client.get(f"/api/v1/conversations/{conversation_id}")
        response.raise_for_status()
        return response.json()


async def send_message(payload: dict) -> dict:
    """api-contract-v0.1.md §3.5 — POST /api/v1/messages."""
    async with httpx.AsyncClient(base_url=settings.message_service_base_url) as client:
        response = await client.post("/api/v1/messages", json=payload)
        response.raise_for_status()
        return response.json()


async def update_conversation_status(conversation_id: str, payload: dict) -> dict:
    """api-contract-v0.1.md §3.3 — [GAP] PATCH .../status, endpoint not built
    yet on conversation-service as of 2026-08-09 (docs/spec/api-contract-v0.1.md §6 #2)."""
    async with httpx.AsyncClient(base_url=settings.conversation_service_base_url) as client:
        response = await client.patch(
            f"/api/v1/conversations/{conversation_id}/status", json=payload
        )
        response.raise_for_status()
        return response.json()
