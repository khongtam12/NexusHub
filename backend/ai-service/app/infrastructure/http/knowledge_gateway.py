"""HTTP client gọi knowledge-service — Epic 2
(knowledge-epic2-ai-sync-plan-v0.1.md §3.2). Cùng pattern
`app/clients/external_services.py` (4 service ngoài đã có): timeout cố định,
không tự retry, không tự parse lỗi ngoài raise_for_status.
"""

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
    """knowledge-api-contract-v0.1.md -- GET /api/v1/knowledge/contents/{id}."""
    response = await client.get(
        f"{settings.knowledge_service_base_url}{KNOWLEDGE_CONTENT_BY_ID.format(content_id=content_id)}",
        headers={"X-Tenant-Id": tenant_id},
        timeout=_TIMEOUT,
    )
    response.raise_for_status()
    return response.json()


async def list_contents(tenant_id: str) -> list[dict]:
    """GET /api/v1/knowledge/contents (không folderId) -- toàn bộ content của
    tenant, không phân trang (khớp KnowledgeContentService.listContent phía
    Java). Dùng để dựng map document_id -> content ngược lại phía Epic 4
    analytics (document_id là hash 1 chiều từ content_id, xem
    app/ingestion/seed.py::content_document_id -- không có cách nào suy
    ngược, phải liệt kê toàn bộ rồi băm lại từng cái để so khớp)."""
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
    """POST .../internal/gap-suggestions. Impact do knowledge-service tự tính
    từ questionCount (docs/knowledge-completion-plan.md GĐ3)."""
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
    """POST .../internal/gap-suggestions/{id}/merge -- gộp cụm câu hỏi mới vào
    gợi ý NEW cùng chủ đề (409 nếu gợi ý không còn NEW)."""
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
