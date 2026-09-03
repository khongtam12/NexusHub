"""Epic 2 — đồng bộ nội dung từ knowledge-service vào Qdrant + OpenSearch
(knowledge-epic2-ai-sync-plan-v0.1.md §3.3/§3.5).

Không thêm DB quan hệ nào ở ai-service (§1 tài liệu trên) — document_id/
chunk_id tất định từ `knowledge_content_id` (app/ingestion/seed.py::
content_document_id/chunk_id) khiến việc xử lý lại cùng 1 event nhiều lần an
toàn (idempotent), không cần bảng nào để biết "đã index chưa".

Luôn xoá-rồi-nạp-lại (không phải upsert thuần) khi index: nếu bản publish
mới có ÍT đoạn hơn bản trước (nội dung bị rút ngắn), upsert thuần sẽ để sót
chunk thừa từ bản cũ vẫn retrievable được — xoá sạch theo document_id trước,
đúng bug lớp đã cảnh báo ở schema-v0.1.md §5.1 của chính ai-service
("re-ingest tài liệu đã sửa cần xoá chunk cũ").
"""

from __future__ import annotations

from datetime import datetime, timezone
from uuid import UUID

from app.clients import knowledge_service
from app.clients import opensearch as osc
from app.clients import qdrant as qc
from app.clients.rabbitmq_subscriber import ContentChangedEvent
from app.ingestion.chunker import build_chunks
from app.ingestion.seed import COLLECTION_NAME, chunk_id, content_document_id, ingest_chunks
from app.schemas.entities import AuthorityLevel, Visibility
import re

def _parse_java_ts(raw: str) -> datetime:
    """knowledge-service (Java `LocalDateTime`) serializes KHÔNG kèm
    timezone -- khác `app.pipeline._shared.parse_ts` (dùng cho frontmatter
    markdown, luôn có hậu tố "Z"). Giả định UTC tường minh (đúng thực tế:
    không service nào trong hệ thống quy đổi timezone) để nhất quán với
    now_ts luôn aware (orchestrator.py::_now() = datetime.now(timezone.utc))
    khi so sánh ở tầng filter Qdrant/OpenSearch -- trộn naive/aware ISO string
    trong DatetimeRange filter là nguồn lỗi so sánh im lặng, không phải suy
    diễn, cố ý parse tường minh ở đây."""
    return datetime.fromisoformat(raw).replace(tzinfo=timezone.utc)




async def handle_content_changed(event: ContentChangedEvent) -> None:
    document_id = content_document_id(event.content_id)

    # Xoá trước, luôn luôn -- an toàn kể cả chưa từng được index (no-op).
    await qc.delete_by_document(COLLECTION_NAME, str(document_id))
    await osc.delete_by_document(COLLECTION_NAME, str(document_id))

    # B0.5 -- trước B0 chỉ xét fin_enabled; copilot_enabled tồn tại ở DB
    # nhưng không có nhánh nào đọc, nên bật riêng Copilot (tắt Fin) không
    # bao giờ được index. Giờ nạp khi ÍT NHẤT 1 kênh bật; kênh nào thật sự
    # thấy được chunk do điều kiện lọc ở qdrant.py/opensearch.py::search
    # (tham số channel) quyết định, không phải ở đây.
    if event.action != "PUBLISHED" or not (event.fin_enabled or event.copilot_enabled):
        # ARCHIVED/DELETED, hoặc PUBLISHED nhưng cả 2 kênh đều tắt -> chỉ
        # xoá, không nạp lại (khớp knowledge-epic2-ai-sync-plan-v0.1.md §2).
        return

    data = await knowledge_service.get_content(event.content_id, event.tenant_id)

    # KBChunk (schema-v0.1.md §5.2 của ai-service) khai tenant_id/owner_id
    # kiểu UUID -- knowledge-service gửi String, phải parse tường minh ở biên
    # (tenant_id thật trong hệ thống luôn là UUID sinh bởi workspace-service,
    # GenerationType.UUID cùng quy ước mọi service Java khác).
    chunks = build_chunks(
        document_id=document_id,
        tenant_id=UUID(event.tenant_id),
        text=_clean_html(data["body"]),
        visibility=Visibility[data["visibility"]],
        owner_id=UUID(data["ownerId"]) if data.get("ownerId") else None,
        effective_from=_parse_java_ts(data["effectiveFrom"]),
        effective_to=_parse_java_ts(data["effectiveTo"]) if data.get("effectiveTo") else None,
        authority_level=AuthorityLevel[data["authorityLevel"]],
        fin_enabled=event.fin_enabled,
        copilot_enabled=event.copilot_enabled,
        title=data["title"],
        # Giai đoạn D8 -- content viết tay không có externalRef, dùng .get()
        # thay vì [] để không vỡ với bản ghi cũ/bài viết tay.
        external_ref=data.get("externalRef"),
    )
    for chunk in chunks:
        chunk.id = chunk_id(document_id, chunk.chunk_index)

    await ingest_chunks(chunks)


# B0.5c (knowledge-b0-index-sync-fix-plan-v0.1.md §4) -- công cụ re-sync toàn
# bộ, cần cho 2 việc: (1) nạp lại chunk cũ đã thiếu fin_enabled/
# copilot_enabled sau khi đổi payload ở B0.5a (§5.4b: xoá sạch rồi nạp lại,
# không viết luật tương thích ngược cho chunk thiếu field); (2) công cụ chữa
# cháy thủ công cho B0-F (event mất khi RabbitMQ chết giữa lúc publish).
#
# Tái dùng đúng handle_content_changed() cho từng content thay vì viết đường
# nạp riêng -- 1 event giả PUBLISHED cho mỗi content PUBLISHED của tenant,
# đi qua cùng logic xoá-rồi-nạp-lại đã idempotent sẵn.
async def resync_tenant(tenant_id: str) -> dict:
    contents = await knowledge_service.list_contents(tenant_id)
    resynced = 0
    skipped = 0
    failed: list[str] = []
    for content in contents:
        if content.get("status") != "PUBLISHED":
            skipped += 1
            continue
        event = ContentChangedEvent(
            content_id=content["id"],
            tenant_id=tenant_id,
            action="PUBLISHED",
            fin_enabled=bool(content.get("finEnabled", False)),
            copilot_enabled=bool(content.get("copilotEnabled", False)),
        )
        try:
            await handle_content_changed(event)
            resynced += 1
        except Exception as exc:  # noqa: BLE001 -- best-effort per content, ghi lại lỗi thay vì dừng cả job
            failed.append(f"{content['id']}: {exc}")
    return {"resynced": resynced, "skipped": skipped, "failed": failed}


def _clean_html(html: str) -> str:
    if not html:
        return ""
    text = html
    text = re.sub(r'</?li[^>]*>', ' ', text)
    text = re.sub(r'</?(p|div|h[1-6]|br|tr|ol|ul|table|thead|tbody|tfoot|td|th)[^>]*>', '\n', text)
    text = re.sub(r'<[^>]+>', '', text)
    text = text.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
    text = re.sub(r'\n\s*\n', '\n\n', text)
    return text.strip()

