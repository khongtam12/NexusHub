"""Số liệu trang Knowledge › Analytics (docs/knowledge-completion-plan.md GĐ5)."""

from __future__ import annotations

from datetime import datetime, timedelta, timezone
from uuid import UUID

from app.application.knowledge.seed import content_document_id
from app.infrastructure.http import knowledge_gateway
from app.infrastructure.persistence import analytics_store


def since_for(days: int | None, now: datetime | None = None) -> datetime | None:
    if days is None:
        return None
    return (now or datetime.now(timezone.utc)) - timedelta(days=days)


def _by_document_id(contents: list[dict]) -> dict[str, dict]:
    return {str(content_document_id(content["id"])): content for content in contents}


async def content_citations(tenant_id: UUID, days: int | None) -> list[dict]:
    rows = await analytics_store.aggregate_citations_by_document(tenant_id, since_for(days))
    contents = _by_document_id(await knowledge_gateway.list_contents(str(tenant_id)))
    for row in rows:
        matched = contents.get(str(row["documentId"]))
        row["contentId"] = matched["id"] if matched else None
        row["title"] = matched["title"] if matched else None
    return rows


async def uncited_contents(tenant_id: UUID, days: int | None) -> list[dict]:
    """Bài PUBLISHED đang bật cho Fin hoặc Copilot mà không được trích dẫn lần
    nào trong khoảng thời gian — ứng viên lỗi thời, trùng lặp hoặc khó tìm."""
    rows = await analytics_store.aggregate_citations_by_document(tenant_id, since_for(days))
    cited = {str(row["documentId"]) for row in rows}
    contents = await knowledge_gateway.list_contents(str(tenant_id))
    result = []
    for content in contents:
        if content.get("status") != "PUBLISHED":
            continue
        if not (content.get("finEnabled") or content.get("copilotEnabled")):
            continue
        if str(content_document_id(content["id"])) in cited:
            continue
        result.append({
            "contentId": content["id"],
            "title": content.get("title"),
            "finEnabled": bool(content.get("finEnabled")),
            "copilotEnabled": bool(content.get("copilotEnabled")),
            "publishedAt": content.get("publishedAt"),
            "updatedAt": content.get("updatedAt"),
        })
    result.sort(key=lambda row: row["publishedAt"] or "")
    return result


async def overview(tenant_id: UUID, days: int | None) -> dict:
    since = since_for(days)
    answered = await analytics_store.count_fin_answered_turns(tenant_id, since)
    handoffs = await analytics_store.count_handoffs(tenant_id, since)
    total = answered + handoffs
    return {
        "finAnsweredTurns": answered,
        "handoffs": handoffs,
        "handoffRate": (handoffs / total) if total else None,
        "copilotSuggestions": await analytics_store.count_copilot_suggestions(tenant_id, since),
        "newGapSuggestions": await knowledge_gateway.count_gap_suggestions(str(tenant_id), "NEW"),
    }
