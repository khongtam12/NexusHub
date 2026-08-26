"""HTTP clients for the 4 external services — api-contract-v0.1.md §3.

No service-to-service auth exists between these services (§0.2) — callers of
get_contact() must verify the returned tenantId matches the tenant of the
conversation being processed before using any other field (§3.1); this
client does not do that check itself.

**Gap found wiring Orchestrator (phase4-orchestrator-plan-v0.1.md, 2026-08-18,
not documented in api-contract-v0.1.md — that doc predates this):**
`GET /contacts/{id}` and `GET /conversations/{id}` now both require a
mandatory `X-Tenant-Id` request header (added by unrelated multi-tenant auth
work on `dev`, merged into this branch — see AuthorizationFilter.java /
ContactController.java / ConversationController.java, not decorative, a
missing header 400s). This breaks the contract's designed order (call
conversation first *to learn* the tenant via contact) — chicken-and-egg.
v0.1 has exactly one demo tenant (scope-v0.1.md §5), so both calls here take
`tenant_id` and send it as `X-Tenant-Id` up front instead of discovering it
mid-chain; the response-tenantId cross-check (§0.2) still runs on top as a
second layer, now checking "does the server agree" rather than "what is the
tenant". **Not a real fix for multi-tenant v0.2** — at that point either
these endpoints need a trusted service-to-service auth path that doesn't
require the caller to already know the tenant, or the Redis event payload
needs to carry tenant context directly.
"""

from __future__ import annotations

from app.clients.http import client
from app.config import settings

# code-organization-refactor-v0.1.md A.3 (2026-08-18): these calls previously
# had no timeout at all — could hang indefinitely if the target service
# never responds. 10s per call, well under schema-v0.1.md §3.1.2's
# turn_timeout_seconds=30 default (a turn may make several of these calls),
# leaving room for the rest of the turn's work.
_TIMEOUT = 10.0


async def get_contact(contact_id: str, tenant_id: str) -> dict:
    """api-contract-v0.1.md §3.1 — GET /api/v1/contacts/{id}."""
    response = await client.get(
        f"{settings.contact_service_base_url}/api/v1/contacts/{contact_id}",
        headers={"X-Tenant-Id": tenant_id},
        timeout=_TIMEOUT,
    )
    response.raise_for_status()
    return response.json()


async def get_conversation(conversation_id: str, tenant_id: str) -> dict:
    """api-contract-v0.1.md §3.2 — GET /api/v1/conversations/{id}.

    Không gửi X-Tenant-Id vì ai-service chưa biết tenant thật của conversation
    tại thời điểm gọi (event Redis không mang tenant context). conversation-service
    sẽ fallback tìm theo conversationId đơn thuần và trả tenantId thật trong body.
    """
    response = await client.get(
        f"{settings.conversation_service_base_url}/api/v1/conversations/{conversation_id}",
        timeout=_TIMEOUT,
    )
    response.raise_for_status()
    return response.json()


async def send_message(payload: dict) -> dict:
    """api-contract-v0.1.md §3.5 — POST /api/v1/messages."""
    response = await client.post(
        f"{settings.message_service_base_url}/api/v1/messages", json=payload, timeout=_TIMEOUT
    )
    response.raise_for_status()
    return response.json()


async def update_conversation_status(conversation_id: str, payload: dict) -> dict:
    """api-contract-v0.1.md §3.3 — PATCH .../status (gap closed — endpoint
    now live on conversation-service, ConversationController.java)."""
    response = await client.patch(
        f"{settings.conversation_service_base_url}/api/v1/conversations/{conversation_id}/status",
        json=payload,
        timeout=_TIMEOUT,
    )
    response.raise_for_status()
    return response.json()


async def list_recent_messages(conversation_id: str, limit: int = 30) -> list[dict]:
    """api-contract-v0.1.md §3.6 — GET /api/v1/messages/conversation/{id},
    không before_id -> trang gần nhất, sắp XẾP MỚI NHẤT TRƯỚC (xác nhận từ
    message_repository.go: `SetSort(bson.D{{Key: "created_at", Value: -1}})`).
    Dùng bởi Epic 3 (knowledge-epic34-ai-persistence-plan-v0.1.md §3) để tìm
    lời giải thật của agent sau 1 lượt handoff — KHÔNG phải hợp đồng chính
    của ai-service (đó vẫn là §3.5 send_message), chỉ dùng cho job offline."""
    response = await client.get(
        f"{settings.message_service_base_url}/api/v1/messages/conversation/{conversation_id}",
        params={"limit": limit},
        timeout=_TIMEOUT,
    )
    response.raise_for_status()
    body = response.json()
    return (body.get("data") or {}).get("data") or []
