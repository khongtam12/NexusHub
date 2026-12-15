

from __future__ import annotations

from urllib.parse import quote
import httpx

from app.infrastructure.http.client import client
from app.config.settings import settings
from app.infrastructure.http.contracts import (
    CONTACT_BY_ID,
    CONVERSATION_BY_ID,
    CONVERSATION_STATUS,
    INTERNAL_AI_HANDOFF,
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
        headers={"X-Tenant-Id": tenant_id},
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


async def request_ai_handoff(conversation_id: str, tenant_id: str, reason: str) -> bool:
    response = await client.post(
        f"{settings.conversation_service_base_url}{INTERNAL_AI_HANDOFF.format(conversation_id=quote(conversation_id, safe=''))}",
        headers={"X-Tenant-Id": tenant_id},
        json={"reason": reason},
        timeout=_TIMEOUT,
    )
    response.raise_for_status()
    return response.json().get("accepted") is True


async def list_recent_messages(conversation_id: str, limit: int = 30) -> list[dict]:

    response = await client.get(
        f"{settings.message_service_base_url}{MESSAGES_BY_CONVERSATION.format(conversation_id=conversation_id)}",
        params={"limit": limit},
        timeout=_TIMEOUT,
    )
    response.raise_for_status()
    body = response.json()
    return (body.get("data") or {}).get("data") or []


async def get_copilot_conversation_context(tenant_id: str, user_id: str, conversation_id: str) -> httpx.Response:
    return await client.get(
        f"{settings.conversation_service_base_url}/internal/copilot/conversations/{quote(conversation_id, safe='')}/context",
        headers={"X-Tenant-Id": tenant_id, "X-User-Id": user_id},
        timeout=_TIMEOUT,
    )


async def list_copilot_recent_messages(tenant_id: str, user_id: str, conversation_id: str) -> httpx.Response:
    return await client.get(
        f"{settings.message_service_base_url}{MESSAGES_BY_CONVERSATION.format(conversation_id=quote(conversation_id, safe=''))}",
        headers={"X-Tenant-Id": tenant_id, "X-User-Id": user_id},
        params={"limit": 30},
        timeout=_TIMEOUT,
    )


async def list_messages_page(
    conversation_id: str, limit: int, before_id: str | None = None
) -> tuple[list[dict], bool]:
    params: dict = {"limit": limit}
    if before_id:
        params["before_id"] = before_id
    response = await client.get(
        f"{settings.message_service_base_url}{MESSAGES_BY_CONVERSATION.format(conversation_id=conversation_id)}",
        params=params,
        timeout=_TIMEOUT,
    )
    response.raise_for_status()
    page = response.json().get("data") or {}
    return page.get("data") or [], bool(page.get("has_more"))


async def list_copilot_my_assigned_tickets(tenant_id: str, user_id: str) -> httpx.Response:
    return await client.get(
        f"{settings.conversation_service_base_url}/api/v1/conversations/copilot/my-assigned-tickets",
        headers={"X-Tenant-Id": tenant_id, "X-User-Id": user_id},
        timeout=_TIMEOUT,
    )


async def get_copilot_conversation_ticket_details(
    tenant_id: str, user_id: str, conversation_id: str
) -> httpx.Response:
    encoded_conversation = quote(conversation_id, safe="")
    return await client.get(
        f"{settings.conversation_service_base_url}/api/v1/conversations/{encoded_conversation}/copilot/ticket-details",
        headers={"X-Tenant-Id": tenant_id, "X-User-Id": user_id},
        timeout=_TIMEOUT,
    )
