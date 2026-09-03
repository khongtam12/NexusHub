# Epic 2 — Đồng bộ chỉ mục AI: phân tích + đề xuất (v0.1)

> Tài liệu con của [`knowledge-feature-plan-v0.1.md`](./knowledge-feature-plan-v0.1.md) §6/§8. Đã đọc trực tiếp code liên quan trước khi viết: `app/clients/redis_subscriber.py`, `app/main.py`, `app/config.py`, `app/clients/qdrant.py`, `app/clients/opensearch.py`, `app/ingestion/{chunker,seed}.py` (ai-service), và `taxonomy-service` (`RabbitMQConfig.java`, `AttributeDefinitionDeletedEventPublisher.java`) + `contact-service` (`AttributeDefinitionDeletedEventListener.java`) làm mẫu convention publish/subscribe RabbitMQ thật đang dùng trong hệ thống.

**Chưa code phần nào — đang chờ bạn review**, vì đụng vào codebase khác (`ai-service`, Python) và có quyết định kiến trúc thật (§1 dưới đây).

---

## 1. Quyết định đề xuất quan trọng nhất: KHÔNG thêm Postgres/DB quan hệ vào `ai-service` cho Epic 2

Bản kế hoạch gốc (`knowledge-schema-v0.1.md §5.4`) giả định `ai-service` cần 1 bảng `KBDocument` thật để lưu `source_ref` trỏ về `KnowledgeContent.id`. Sau khi đọc lại code, đề xuất **bỏ giả định đó** cho Epic 2:

- `ai-service` hiện **không có bất kỳ DB quan hệ nào** (Turn/Task/Citation chỉ sống trong RAM 1 lượt — Epic 0.1 riêng biệt, chưa làm). Thêm Postgres chỉ để lưu `KBDocument` là thêm cả một loại hạ tầng mới cho một nhu cầu rất nhỏ.
- `KBChunk` (đã có, sống trong Qdrant + OpenSearch) **đã mang đủ mọi field cần cho retrieval** (`document_id`, `tenant_id`, `visibility`, `effective_from/to`, `authority_level`). Không có gì trong pipeline đọc `KBDocument` như 1 bảng riêng — chỉ đọc `KBChunk`.
- Nếu `document_id`/`chunk_id` được sinh **tất định** từ `knowledge_content_id` (thay vì từ tên file như hiện tại — `seed.py::_document_id` đã làm đúng kiểu tất định này rồi, chỉ đổi input), thì upsert vào Qdrant/OpenSearch **tự thân đã idempotent**: xử lý lại cùng 1 event 2 lần cho ra đúng 1 kết quả, không cần bảng nào để biết "đã index chưa" — cứ upsert lại là an toàn.
- Việc còn thiếu duy nhất nếu không có DB là **quan sát được trạng thái đồng bộ** (`sync_status`, `last_synced_at` — vốn đã được chính `ai-service` ghi nhận là "câu hỏi mở, hoãn sang v0.2" ở `schema-v0.1.md §10.3` của nó, không phải việc Epic 2 tự nghĩ ra thêm). Giữ nguyên hoãn — không chặn Epic 2 chạy đúng.

**Kết luận:** Epic 2 chỉ cần thêm 1 RabbitMQ consumer + tái dùng nguyên xi `chunker.py`/`seed.py`-style logic, không cần schema/DB mới. Đây là điểm khác với đề xuất trước, nêu rõ để bạn xác nhận lại — nếu bạn vẫn muốn có bảng theo dõi đồng bộ ngay từ Epic 2 (vd để debug dễ hơn), nói lại, tôi thiết kế bảng đó riêng.

---

## 2. Hợp đồng sự kiện RabbitMQ

### Quyết định đề xuất: 1 queue, 1 loại event, phân biệt bằng field `action`

Thay vì 3 queue riêng (`Published`/`Unpublished`/`Deleted`) như phác thảo ban đầu — đơn giản hơn khi chỉ có 1 consumer (`ai-service`) cần biết cả 3 loại thay đổi để quyết định index-hay-xoá, không có consumer nào chỉ cần 1 loại riêng lẻ.

Theo đúng convention thật đang dùng (`taxonomy-service` → `contact-service`, mẫu ở trên):

```
Queue: "knowledge.content.changed" (durable, có DLX/DLQ "knowledge.content.changed.dlx/.dlq")
Publisher: knowledge-service, dùng ApplicationEvent nội bộ + 
           @TransactionalEventListener(phase = AFTER_COMMIT) -> RabbitTemplate.convertAndSend
           (giống hệt AttributeDefinitionDeletedEventPublisher — không publish nếu
           transaction sau đó rollback)

Payload:
{
  "contentId": "...",
  "tenantId": "...",
  "action": "PUBLISHED" | "ARCHIVED" | "DELETED",
  "finEnabled": true | false   // trạng thái TẠI THỜI ĐIỂM action, ai-service dùng để quyết định index hay bỏ qua
}
```

### 3 nơi bắn event trong `knowledge-service` (đã có sẵn, chỉ thêm publish)

| Method (đã code) | `action` | Điều kiện bắn |
|---|---|---|
| `KnowledgeContentService.publishContent()` | `PUBLISHED` | Luôn bắn; `ai-service` tự lọc theo `finEnabled` trong payload — nếu `false` thì bỏ qua (không index), không phải logic riêng ở `knowledge-service` |
| `KnowledgeContentService.archiveContent()` | `ARCHIVED` | Luôn bắn — `ai-service` xoá chunk theo `document_id` bất kể trước đó có index hay không (xoá-nếu-có, không lỗi nếu không có gì để xoá) |
| `KnowledgeContentService.deleteContent()` | `DELETED` | Luôn bắn, cùng lý do trên |

**Giới hạn đã biết, cố ý ghi rõ chứ không lờ đi:** sửa `title`/`body` của 1 content **đang** `PUBLISHED` qua `PATCH /contents/{id}` (endpoint đã có ở Epic 1.2) **không** bắn lại event — bài đã index sẽ có nội dung cũ cho tới lần publish/archive kế tiếp. Đây là hành vi đã tồn tại từ Epic 1.2 (PATCH cho phép sửa nội dung đã publish mà không bắt buộc qua lại quy trình publish), không phải lỗi mới sinh ra ở Epic 2. Cách sửa (nếu cần): bắt `updateContent()` cũng bắn event khi content đang `PUBLISHED` — có thể làm ở Epic 2 luôn nếu bạn muốn, nêu ở đây làm điểm quyết định, không tự ý thêm.

---

## 3. Phía `ai-service` — việc cần làm

### 3.1. Consumer mới: `app/clients/rabbitmq_subscriber.py`

Cùng cấu trúc với `redis_subscriber.py` đã có (task chạy nền, sở hữu bởi `app.main`'s lifespan, cancel + await lúc shutdown) — **không debounce** (khác `redis_subscriber`, mỗi event xử lý độc lập ngay, không cần gộp).

Thư viện: **`aio-pika`** (asyncio-native, cùng triết lý với `redis.asyncio` đã dùng) — **chưa có trong `requirements.txt`, cần thêm**.

```python
async def run(on_message: Callable[[ContentChangedEvent], Awaitable[None]]) -> None:
    connection = await aio_pika.connect_robust(settings.rabbitmq_url)
    channel = await connection.channel()
    queue = await channel.declare_queue("knowledge.content.changed", durable=True)
    async with queue.iterator() as it:
        async for message in it:
            async with message.process():
                event = _parse_event(message.body)
                if event:
                    await on_message(event)
```

`connect_robust` (không phải `connect`) — tự động reconnect nếu RabbitMQ rớt kết nối, quan trọng vì đây chạy như background task dài hạn giống subscriber Redis.

### 3.2. Client mới: `app/clients/knowledge_service.py`

Cùng pattern `external_services.py` (httpx client gọi 4 service ngoài đã có) — 1 hàm `get_content(content_id, tenant_id) -> dict`.

### 3.3. Hàm ingest tái dùng logic có sẵn

`app/ingestion/seed.py::seed_document()` hiện đọc file `.md` + frontmatter. Thêm hàm song song `ingest_from_knowledge_service()`:

```python
async def ingest_content(content_id: str, tenant_id: str) -> list[KBChunk]:
    data = await knowledge_service.get_content(content_id, tenant_id)
    document_id = uuid.uuid5(_NAMESPACE, f"knowledge-content:{content_id}")  # tất định, thay _document_id(filename)
    chunks = build_chunks(                      # KHÔNG đổi — chunker.py nguyên xi
        document_id=document_id, tenant_id=UUID(tenant_id), text=data["body"],
        visibility=Visibility[data["visibility"]], authority_level=AuthorityLevel[data["authorityLevel"]],
        effective_from=parse_ts(data["effectiveFrom"]), effective_to=parse_ts(data["effectiveTo"]),
        owner_id=data.get("ownerId"),
    )
    for chunk in chunks:
        chunk.id = uuid.uuid5(_NAMESPACE, f"chunk:{document_id}:{chunk.chunk_index}")
    # phần embed + upsert Qdrant/OpenSearch: COPY nguyên khối từ seed_document(),
    # không viết lại logic
    ...
```

### 3.4. Hàm xoá mới — **chưa có trong `qdrant.py`/`opensearch.py`, cần thêm**

Đã đọc 2 file này — hiện chỉ có `upsert_chunks`/`index_chunk`, không có hàm xoá theo `document_id`. Cần thêm:

```python
# qdrant.py
async def delete_by_document(collection_name: str, document_id: str) -> None:
    await client.delete(collection_name, points_selector=Filter(must=[
        FieldCondition(key="document_id", match=MatchValue(value=document_id))
    ]))

# opensearch.py
async def delete_by_document(index: str, document_id: str) -> None:
    await client.delete_by_query(index=index, body={"query": {"term": {"document_id": document_id}}})
```

### 3.5. Handler + wiring vào `app/main.py`

```python
async def _on_content_changed(event: ContentChangedEvent) -> None:
    document_id = uuid.uuid5(_NAMESPACE, f"knowledge-content:{event.content_id}")
    if event.action == "PUBLISHED" and event.fin_enabled:
        await ingest_content(event.content_id, event.tenant_id)
    else:  # ARCHIVED, DELETED, hoặc PUBLISHED nhưng fin_enabled=false
        await qc.delete_by_document(COLLECTION_NAME, str(document_id))
        await osc.delete_by_document(COLLECTION_NAME, str(document_id))
```

Thêm 1 task nền thứ 2 trong `lifespan()` (song song task Redis đã có, không thay thế):

```python
rabbitmq_task = asyncio.create_task(rabbitmq_subscriber.run(_on_content_changed))
app.state.rabbitmq_task = rabbitmq_task
# ... cancel + await ở finally, cùng cấu trúc task Redis đã có
```

### 3.6. Config + hạ tầng cần thêm

- `app/config.py`: thêm `rabbitmq_url: str` (hoặc host/port/username/password riêng, ghép URL) + `knowledge_service_base_url: str`
- `requirements.txt`: thêm `aio-pika`
- `docker-compose.yml`, block `ai-service`: thêm `RABBITMQ_HOST/PORT/USERNAME/PASSWORD` (đã có sẵn giá trị dùng chung toàn hệ thống, chỉ chưa truyền cho `ai-service`) + `KNOWLEDGE_SERVICE_BASE_URL`

---

## 4. Phía `knowledge-service` — việc cần làm

- `config/RabbitMQConfig.java` — mới, đúng khuôn `taxonomy-service` (queue `knowledge.content.changed` + DLX/DLQ, `JacksonJsonMessageConverter`, declare topology lúc `ApplicationReadyEvent`)
- `event/ContentChangedEvent.java` (nội bộ, Spring `ApplicationEvent`) + `event/ContentChangedEventPublisher.java` (`@TransactionalEventListener(AFTER_COMMIT)`)
- Trong `KnowledgeContentService`: `publishContent()`/`archiveContent()`/`deleteContent()` — mỗi hàm thêm 1 dòng `applicationEventPublisher.publishEvent(new ContentChangedEvent(...))` trước khi return (transaction đã đang mở sẵn ở các hàm này, `AFTER_COMMIT` tự động đợi đúng lúc commit xong)

---

## 5. Câu hỏi cần bạn xác nhận trước khi code

| # | Câu hỏi | Đề xuất mặc định nếu bạn không có ý kiến khác |
|---|---|---|
| 1 | Đồng ý bỏ hẳn ý tưởng bảng `KBDocument` quan hệ ở Epic 2 (§1)? | Có — dùng id tất định + upsert/xoá idempotent |
| 2 | `PATCH` nội dung đã `PUBLISHED` có nên bắn lại event luôn ở Epic 2, hay để nguyên giới hạn đã biết? | Để nguyên giới hạn — sửa sau nếu thực tế cần (tránh mở rộng phạm vi Epic 2 chỉ vì tiện tay) |
| 3 | 1 queue `knowledge.content.changed` phân biệt bằng `action`, hay 3 queue riêng như phác thảo cũ? | 1 queue — đơn giản hơn, đúng 1 consumer duy nhất hiện tại |

Sau khi bạn xác nhận, tôi code cả 2 phía (`knowledge-service` + `ai-service`) theo đúng hợp đồng ở đây.
