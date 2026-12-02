

from __future__ import annotations

from app.infrastructure.http.client import client
from app.infrastructure.http.contracts import (
    KNOWLEDGE_CONTENT_BY_ID,
    KNOWLEDGE_CONTENTS,
    KNOWLEDGE_GAP_SUGGESTIONS,
    KNOWLEDGE_GAP_SUGGESTION_LIST,
)
from app.config.settings import settings

_TIMEOUT = 10.0


async def get_content(content_id: str, tenant_id: str) -> dict:
   
    response = await client.get(
        f"{settings.knowledge_service_base_url}{KNOWLEDGE_CONTENT_BY_ID.format(content_id=content_id)}",
        headers={"X-Tenant-Id": tenant_id},
        timeout=_TIMEOUT,
    )
    response.raise_for_status()
    return response.json()


async def list_contents(tenant_id: str) -> list[dict]:
  
    response = await client.get(
        f"{settings.knowledge_service_base_url}{KNOWLEDGE_CONTENTS}",
        headers={"X-Tenant-Id": tenant_id},
        timeout=_TIMEOUT,
    )
    response.raise_for_status()
    return response.json()


async def create_gap_suggestion(
    tenant_id: str,
    suggested_topic: str,
    sample_queries: list[str],
    question_count: int,
    conversation_ids: list[str],
) -> dict:
    response = await client.post(
        f"{settings.knowledge_service_base_url}{KNOWLEDGE_GAP_SUGGESTIONS}",
        headers={"X-Tenant-Id": tenant_id},
        json={
            "suggestedTopic": suggested_topic,
            "sampleQueries": sample_queries,
            "questionCount": question_count,
            "conversationIds": conversation_ids,
        },
        timeout=_TIMEOUT,
    )
    response.raise_for_status()
    return response.json()


async def merge_gap_suggestion(
    tenant_id: str,
    suggestion_id: str,
    sample_queries: list[str],
    question_count: int,
    conversation_ids: list[str],
) -> dict:
    response = await client.post(
        f"{settings.knowledge_service_base_url}{KNOWLEDGE_GAP_SUGGESTIONS}/{suggestion_id}/merge",
        headers={"X-Tenant-Id": tenant_id},
        json={
            "sampleQueries": sample_queries,
            "questionCount": question_count,
            "conversationIds": conversation_ids,
        },
        timeout=_TIMEOUT,
    )
    response.raise_for_status()
    return response.json()


async def count_gap_suggestions(tenant_id: str, status: str) -> int:
    response = await client.get(
        f"{settings.knowledge_service_base_url}{KNOWLEDGE_GAP_SUGGESTION_LIST}/count",
        headers={"X-Tenant-Id": tenant_id},
        params={"status": status},
        timeout=_TIMEOUT,
    )
    response.raise_for_status()
    return int(response.json()["count"])


async def list_gap_suggestions(tenant_id: str, status: str) -> list[dict]:
    response = await client.get(
        f"{settings.knowledge_service_base_url}{KNOWLEDGE_GAP_SUGGESTION_LIST}",
        headers={"X-Tenant-Id": tenant_id},
        params={"status": status},
        timeout=_TIMEOUT,
    )
    response.raise_for_status()
    return response.json()
