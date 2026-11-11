

from __future__ import annotations

from app.infrastructure.http.client import client
from app.config.settings import settings
from app.infrastructure.http.contracts import (
    CONTACT_BY_ID,
    CONVERSATION_BY_ID,
    CONVERSATION_STATUS,
    MESSAGES,
    MESSAGES_BY_CONVERSATION,
)






_TIMEOUT = 10.0


async def get_contact(contact_id: str, tenant_id: str) -> dict:
    response = await client.get(
        f"{settings.contact_service_base_url}{CONTACT_BY_ID.format(contact_id=contact_id)}",
        headers={"X-Tenant-Id": tenant_id},
        timeout=_TIMEOUT,
    )
    response.raise_for_status()
    return response.json()


async def get_conversation(conversation_id: str, tenant_id: str) -> dict:
   
    response = await client.get(
        f"{settings.conversation_service_base_url}{CONVERSATION_BY_ID.format(conversation_id=conversation_id)}",
        timeout=_TIMEOUT,
    )
    response.raise_for_status()
    return response.json()


async def send_message(payload: dict) -> dict:
    response = await client.post(
        f"{settings.message_service_base_url}{MESSAGES}", json=payload, timeout=_TIMEOUT
    )
    response.raise_for_status()
    return response.json()


async def update_conversation_status(conversation_id: str, payload: dict) -> dict:
 
    response = await client.patch(
        f"{settings.conversation_service_base_url}{CONVERSATION_STATUS.format(conversation_id=conversation_id)}",
        json=payload,
        timeout=_TIMEOUT,
    )
    response.raise_for_status()
    return response.json()


async def list_recent_messages(conversation_id: str, limit: int = 30) -> list[dict]:

    response = await client.get(
        f"{settings.message_service_base_url}{MESSAGES_BY_CONVERSATION.format(conversation_id=conversation_id)}",
        params={"limit": limit},
        timeout=_TIMEOUT,
    )
    response.raise_for_status()
    body = response.json()
    return (body.get("data") or {}).get("data") or []
