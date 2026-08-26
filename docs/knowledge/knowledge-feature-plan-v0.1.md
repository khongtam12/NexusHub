# Knowledge Hub — Kế hoạch tính năng & phân tích (v0.1)

> Tài liệu gốc. Bản cập nhật này chốt toàn bộ quyết định kiến trúc còn treo ở bản trước (bạn đã đồng ý theo đề xuất), mở rộng phạm vi để phủ **toàn bộ** danh sách tính năng Knowledge Hub của Intercom, và chia nhỏ thành các epic/ticket có thể code được. Bước tiếp theo sau file này là `knowledge-schema-v0.1.md` + `knowledge-api-contract-v0.1.md`, theo đúng quy trình đã dùng ở `ai-service`.

---

## 1. Mục tiêu

Xây một Knowledge Hub cho NexusHub **ngang tính năng với Intercom**: quản lý nội dung (Public/Internal Article, Snippet), tổ chức theo folder, tìm kiếm/lọc/bulk action, kiểm soát nội dung nào được AI dùng, phát hiện lỗ hổng tri thức tự động, phân tích hiệu suất nội dung, đa ngôn ngữ, phân quyền theo vai trò, và đồng bộ từ nguồn ngoài. Không giới hạn ở "đủ dùng cho RAG" như bản kế hoạch trước — làm đủ bộ.

---

## 2. Hiện trạng thật (không đổi so với bản trước, tóm tắt lại)

`ai-service` có RAG chạy được (Qdrant + OpenSearch, hybrid retrieval, verify 3 tầng) nhưng **không có lớp CMS**: KB chỉ là 3 file `.md` trong git, nạp tay bằng script; không `KBDocument` thật trong DB; `Turn`/`Task`/`Citation` chỉ sống trong RAM 1 lượt xử lý, không persist. Chi tiết đầy đủ → xem lại bảng ở lịch sử hội thoại/`git log` file này nếu cần; không lặp lại ở đây để tránh trùng.

---

## 3. Khám phá quan trọng: hạ tầng cho Knowledge **đã có sẵn một phần**

Trước khi chốt kiến trúc, đã rà toàn bộ `membership-service` + `api-gateway` (không đoán). Kết quả thay đổi hẳn cách tiếp cận:

1. **`membership-service` đã có module quyền `"knowledge"` sẵn** (`PermissionRegistry.java` dòng 100-113), gồm: `knowledge:manage_content`, `knowledge:draft_articles`, `knowledge:publish_articles` (quyền con, cần `draft_articles` trước), `knowledge:saved_views`. Đây gần như chép nguyên khối cấu trúc permission thật của Intercom — tức là **ai đó đã thiết kế trước cho đúng tính năng này**, chỉ chưa có service đứng sau nó.
2. **`api-gateway` đã map sẵn** `/api/v1/knowledge/**` → module `knowledge` trong `AuthorizationFilter.PATH_MODULE_MAP` (dòng 33) — nghĩa là tường lửa phân quyền đã chờ sẵn route này. Nhưng **route thật thì chưa có** trong `application.properties` (đã kiểm tra toàn bộ 15 route hiện tại — không route nào trỏ tới `knowledge-service`).
3. **Macro đã có chỗ trong permission model — nhưng thuộc module `inbox`, không thuộc `knowledge`** (`inbox:manage_shared_macros`, `inbox:create_macros/edit_macros/delete_macros`, `inbox:personal_macros`, dòng 200-206 `PermissionRegistry.java`). Xác nhận đúng trực giác kiến trúc ban đầu: Macro là vật phẩm của hộp thư trả lời (agent gõ `/tên-macro` khi trả lời), không phải RAG. **Không đưa Macro vào `knowledge-service`** — xem Epic 7.
4. Cơ chế check quyền: `AuthorizationService.hasPermission()` đọc `TenantMember.customPermissions` (JSON theo module), gateway cache kết quả ở Redis 30 phút (`AuthorizationFilter.fetchAndCachePermissions`). `knowledge-service` **không tự làm authz** — tin tưởng gateway đã chặn ở tầng ngoài (đúng mô hình `contact-service`/`conversation-service` đang dùng), chỉ cần đọc `X-Tenant-Id`/`X-User-Id` header gateway truyền xuống.

**Hệ quả:** quyết định kiến trúc "Phương án B" ở bản kế hoạch trước (service Java riêng) giờ không còn là 2 lựa chọn cân nhắc nữa — **đã chốt**, vì hạ tầng đã chờ sẵn đúng hình dạng đó.

---

## 4. Quyết định đã chốt (bạn đồng ý theo đề xuất — liệt kê lại để làm nguồn tham chiếu duy nhất)

| # | Quyết định | Chốt | Lý do ngắn |
|---|---|---|---|
| 1 | Kiến trúc + stack | **Service Java Spring Boot mới `knowledge-service`**, port `8092`, Postgres riêng, RabbitMQ, theo đúng khung `taxonomy-service` — **đã xác nhận tường minh với bạn (2026-08-20)**, cân nhắc cả phương án NestJS+Prisma và bạn chọn giữ Java để đồng bộ với 9 service hiện có | §3 — hạ tầng permission/gateway đã chờ sẵn; đồng bộ pattern Feign/AMQP/JPA đã dùng khắp hệ thống |
| 2 | Định dạng `body` | **Markdown** (không phải block-based rich text kiểu Notion) | Khớp thẳng `chunker.py` hiện tại (tách đoạn theo dòng trống); ảnh/video nhúng qua URL từ `storage-service`. Nâng cấp rich-block editor để sau, không chặn MVP |
| 3 | Multi-tenant | `knowledge-service` **multi-tenant thật ngay từ đầu** (tenant_id mọi bảng, đọc từ `X-Tenant-Id`) | Đây là service mới, không có nợ kỹ thuật để kế thừa — làm đúng ngay từ đầu rẻ hơn sửa sau. **Lưu ý:** `ai-service` phía tiêu thụ vẫn hardcode 1 tenant demo — đồng bộ real-time (Epic 2) chỉ có tác dụng đầy đủ với tenant đó cho tới khi `ai-service` tự nâng cấp đa tenant (nằm ngoài phạm vi tài liệu này, ghi nhận là phụ thuộc ngoài) |
| 4 | `KnowledgeContentVersion` | **Có ngay ở P1**, dạng snapshot append-only mỗi lần publish (không cần diff/merge UI) | Bạn muốn làm đủ bộ; chi phí thêm 1 bảng snapshot rất thấp so với lợi ích audit/rollback |
| 5 | Cơ chế đồng bộ ai-service | **RabbitMQ** (event `KnowledgeContentPublished/Unpublished/Deleted`), không phải cron batch | Khớp hạ tầng sẵn có (`taxonomy-service`/`conversation-service` đều dùng `spring-boot-starter-amqp`); Intercom cũng quảng cáo "gần như tức thời" |
| 6 | Xoá chunk khi unpublish/archive | **Event tường minh riêng** (`Unpublished`/`Deleted`), không suy diễn từ diff trạng thái | Tránh chunk "mồ côi" vẫn retrievable — đúng rủi ro đã cảnh báo ở `schema-v0.1.md §5.1` của ai-service |
| 7 | Loại nội dung | **`PUBLIC_ARTICLE`, `INTERNAL_ARTICLE`, `SNIPPET` ngay từ đầu** (không gộp Snippet vào Article rồi tách sau) | Bạn muốn đủ bộ; tách ngay rẻ hơn migrate sau |
| 8 (mới) | Cờ hiển thị theo kênh tiêu thụ | **3 cờ riêng**: `fin_enabled`, `copilot_enabled`, `helpcenter_enabled` (không gộp 1 cờ `ai_enabled` như bản trước) | Đúng mô hình Intercom; `copilot_enabled`/`helpcenter_enabled` là **dormant** (tồn tại, chưa có kênh tiêu thụ thật) cho tới Epic 5 — cùng quy ước "dormant" mà `ai-service` đã dùng xuyên suốt spec của nó |
| 9 (mới) | Macro | **Không thuộc `knowledge-service`** | §3 mục 3 — đã có permission module `inbox` riêng cho nó |

---

## 5. Đối chiếu tính năng Intercom → phạm vi NexusHub (đầy đủ, không cắt bớt)

| Tính năng Intercom | Epic phụ trách | Ghi chú phạm vi |
|---|---|---|
| Public/Internal Article, Snippet | Epic 1 | Macro → Epic 7 (ngoài `knowledge-service`) |
| Folder tối đa 10 sub-folder | Epic 1.1 | Giới hạn kiểm tra ở service layer, không phải DB constraint cứng |
| Tìm kiếm toàn cục + lọc loại/tác giả/ngày/trạng thái AI | Epic 1.6 | Postgres full-text (`tsvector`) đủ cho quy mô hiện tại — không cần Elasticsearch riêng ở P1 |
| Bulk actions (đổi trạng thái/di chuyển/xoá) | Epic 1.7 | |
| Saved views | Epic 1.8 | Khớp permission key có sẵn `knowledge:saved_views` |
| Đa ngôn ngữ 45 thứ tiếng + bulk edit | Epic 1.9 | `locale` + `translation_group_id`; UI bulk-edit theo group |
| Content Gap Detection, xếp hạng theo impact | Epic 3 | Dùng oracle test đã thiết kế sẵn ở `design-criteria.md §9.2` của ai-service — **phụ thuộc cứng vào Epic 0.1** |
| Kiểm soát nội dung theo Fin/Copilot/Help Center | Epic 1.3 (schema) + Epic 5 (kênh tiêu thụ thật) | 2/3 cờ dormant cho tới khi Copilot/Help Center tồn tại |
| Phân tích hiệu suất nội dung | Epic 4 | **Phụ thuộc cứng vào Epic 0.1** (cần `Citation` persist) |
| Đồng bộ nguồn ngoài (Confluence/Notion/Guru/Zendesk/PDF/website) | Epic 6 | PDF/website trước (không cần OAuth), connector OAuth để sau |
| Phân quyền (xem được hết, chỉ người được cấp mới tạo/sửa) | Epic 0.3 | Tái dùng `membership-service`, chỉ cần **thêm** permission key còn thiếu, không xây hệ phân quyền mới |

---

## 6. Kiến trúc tổng thể

```mermaid
flowchart LR
    subgraph FE["Frontend"]
        CRM["CRM app<br/>(quản trị Knowledge)"]
        HC["Help Center<br/>(Epic 5, public)"]
    end

    GW["api-gateway<br/>(đã map /api/v1/knowledge → module knowledge)"]

    subgraph KS["knowledge-service (MỚI, :8092)"]
        K1["Folder / Content / Version"]
        K2["Search / Bulk / Saved Views"]
        K3["Gap Suggestions"]
        K4["Analytics view"]
        K5["Source sync (Epic 6)"]
    end

    MS["membership-service<br/>(permission có sẵn: module knowledge)"]
    TS["taxonomy-service<br/>(tag, tái dùng)"]
    STS["storage-service<br/>(ảnh/PDF đính kèm)"]

    subgraph AI["ai-service (mở rộng)"]
        A1["Consumer RabbitMQ mới (Epic 2)"]
        A2["chunker.py / seed.py (KHÔNG đổi)"]
        A3["Turn/Task/Citation persist (Epic 0.1, MỞ RỘNG)"]
        A4["Copilot suggest API (Epic 5.1, MỚI)"]
    end

    Q["Qdrant + OpenSearch"]

    CRM -->|CRUD, JWT| GW --> KS
    HC -->|đọc public, không auth| GW
    KS -->|Feign, check quyền| MS
    KS -->|Feign, tag| TS
    KS -->|upload ảnh/PDF| STS
    KS -->|RabbitMQ: Published/Unpublished/Deleted| A1
    A1 --> A2 --> Q
    KS -.->|GET nội dung mới nhất| A1
    AI -->|copilot suggest| CRM
    A3 -.->|nguồn dữ liệu| K3
    A3 -.->|nguồn dữ liệu| K4
```

---

## 7. Mô hình dữ liệu (mức khái niệm đầy đủ — schema chi tiết ở file kế tiếp)

```mermaid
erDiagram
    KNOWLEDGE_FOLDER ||--o{ KNOWLEDGE_FOLDER : "con (tối đa 10/cấp)"
    KNOWLEDGE_FOLDER ||--o{ KNOWLEDGE_CONTENT : "chứa"
    KNOWLEDGE_CONTENT ||--o{ KNOWLEDGE_CONTENT_VERSION : "snapshot mỗi lần publish"
    KNOWLEDGE_CONTENT }o--|| KNOWLEDGE_CONTENT : "translation_group_id (bản dịch)"
    KNOWLEDGE_CONTENT ||--o{ CONTENT_GAP_SUGGESTION : "được tạo từ gợi ý"
    KNOWLEDGE_SOURCE ||--o{ KNOWLEDGE_CONTENT : "sinh ra (Epic 6, import)"
    KNOWLEDGE_SAVED_VIEW }o--|| KNOWLEDGE_FOLDER : "bộ lọc lưu sẵn"
```

### 7.1. `KnowledgeFolder`
`id, tenant_id, parent_id, name, order, depth (≤10), created_by, created_at`

### 7.2. `KnowledgeContent`

| Field | Ghi chú |
|---|---|
| `id`, `tenant_id`, `folder_id` (nullable) | |
| `type` | `PUBLIC_ARTICLE \| INTERNAL_ARTICLE \| SNIPPET` |
| `title`, `body` (Markdown) | |
| `status` | `DRAFT \| PUBLISHED \| ARCHIVED` |
| `visibility` | `PUBLIC \| INTERNAL \| AGENT_ONLY` — map 1-1 `KBDocument.visibility` (ai-service) |
| `authority_level` | `OFFICIAL_POLICY \| PRODUCT_DOC \| FAQ \| AGENT_TRANSCRIPT \| EXTERNAL_CONTRIBUTED` — map 1-1 `KBDocument.authority_level` |
| `fin_enabled`, `copilot_enabled`, `helpcenter_enabled` | booleans độc lập — quyết định §4 mục 8. Chỉ `fin_enabled` có tác dụng thật ở P1 |
| `locale`, `translation_group_id` | Epic 1.9 |
| `review_status` | `NONE \| PENDING_REVIEW \| APPROVED` — dùng khi tạo từ gợi ý flywheel |
| `source` | `MANUAL \| AGENT_ANSWER_PROMOTED \| IMPORT` — map 1-1 `KBDocument.ingested_from` |
| `source_id` | nullable → `KnowledgeSource.id` khi `source=IMPORT` |
| `effective_from`, `effective_to`, `owner_id` | map 1-1 `KBDocument` |
| `author_id`, `created_at`, `updated_at`, `published_at` | |

### 7.3. `KnowledgeContentVersion`
`id, content_id, snapshot(title+body+status JSON), edited_by, created_at` — ghi 1 dòng mỗi lần publish, không phải mỗi keystroke.

### 7.4. `ContentGapSuggestion` (Epic 3)
`id, tenant_id, suggested_topic, sample_queries (JSON array), impact_score (int, đếm số lượt hỏi trượt cùng cụm), status (NEW\|DISMISSED\|PROMOTED), promoted_content_id (nullable), detected_at`

### 7.5. `KnowledgeSource` (Epic 6)
`id, tenant_id, connector_kind (PDF_UPLOAD\|WEBSITE_CRAWL\|CONFLUENCE\|NOTION\|GURU\|ZENDESK), config (JSON), sync_status (ACTIVE\|BROKEN\|UNVERIFIED), last_synced_at, last_error` — cố ý cùng hình dạng với `ToolConnector` đã có ở `ai-service/schema-v0.1.md §3.3` (JSON `config` gộp thay vì chi tiết hoá sớm, đúng lý do họ đã nêu: "0 dữ liệu tới khi cần, chi tiết hoá sớm dễ sai hình dạng").

### 7.6. `KnowledgeSavedView` (Epic 1.8)
`id, tenant_id, owner_id, name, filter_json, is_shared, created_at`

---

## 8. Luồng đồng bộ nội dung → chỉ mục AI (Epic 2)

```mermaid
sequenceDiagram
    participant Admin as Agent/Admin (CRM)
    participant KS as knowledge-service
    participant MQ as RabbitMQ
    participant AI as ai-service (consumer mới)
    participant Q as Qdrant + OpenSearch

    Admin->>KS: Publish (fin_enabled=true)
    KS->>KS: status=PUBLISHED, tạo KnowledgeContentVersion
    KS-->>MQ: KnowledgeContentPublished{content_id, tenant_id}
    MQ-->>AI: consume
    AI->>KS: GET /internal/knowledge-content/{id}
    AI->>AI: build_chunks() — chunker.py, KHÔNG đổi
    AI->>Q: upsert — seed.py logic, KHÔNG đổi
    Note over Admin,Q: Unpublish/Archive/Delete → event riêng<br/>KnowledgeContentUnpublished/Deleted → AI xoá toàn bộ chunk theo document_id
```

Việc mới ở `ai-service`: 1 consumer RabbitMQ (tiền lệ: `redis_subscriber.py`), 1 HTTP client gọi `knowledge-service` (tiền lệ: `external_services.py`), 1 bảng `KBDocument` thật trong Postgres (trước đây chỉ là UUID5 suy từ tên file — giờ suy từ `knowledge_content_id` thật, persist thật). **Không đổi** `chunker.py`/`seed.py`/`retrieval.py`.

---

## 9. WBS — chia nhỏ để code (thứ tự khuyến nghị)

### Epic 0 — Nền tảng bắt buộc trước (chặn nhiều epic sau)

| # | Ticket | Chặn ai | Trạng thái |
|---|---|---|---|
| 0.1 | **Persist `Turn`/`Task`/`Citation` ở ai-service (Postgres)** | Epic 3, Epic 4 | ⬜ Chưa làm — vẫn chỉ sống trong RAM 1 lượt (`orchestrator.py`) |
| 0.2 | Route gateway `knowledge-service` | Mọi epic | ✅ Xong (2026-08-20) — `spring.cloud.gateway.routes[15]`, `Path=/api/v1/knowledge/**` |
| 0.3 | Permission key còn thiếu trong `PermissionRegistry.knowledge` | Epic 1.7, 3, 4, 6 | ✅ Xong (2026-08-20) — đã thêm `knowledge:delete_content`, `knowledge:manage_folders`, `knowledge:manage_sources`, `knowledge:view_analytics` |
| 0.4 | Scaffold `knowledge-service` | Mọi epic | ✅ Xong (2026-08-20) — Spring Boot, port `8092`, Postgres riêng (`knowledge-service` DB đã tạo), `spring-boot-starter-amqp` sẵn trong pom (chưa dùng, để Epic 2). Build Docker + chạy thật đã xác nhận |

### Epic 1 — CMS lõi

| # | Ticket | Phụ thuộc | Trạng thái |
|---|---|---|---|
| 1.1 | `KnowledgeFolder` CRUD, giới hạn 10 cấp con (nesting depth, không phải số con trực tiếp) | 0.4 | ✅ Xong (2026-08-20) — create/list/get/update/move/delete, đã test thật qua curl (kể cả 2 đường lỗi: xoá folder chưa rỗng → 409, move vào chính nó → 400) |
| 1.2 | `KnowledgeContent` CRUD, 3 loại, workflow Draft→Published→Archived | 0.4 | ✅ Xong (2026-08-20) — create/list/get/update/publish/archive/delete, đã test thật qua curl |
| 1.3 | 3 cờ `fin/copilot/helpcenter_enabled` (schema đã có, copilot/helpcenter dormant) | 1.2 | ✅ Xong (schema + update API) |
| 1.4 | `KnowledgeContentVersion` snapshot mỗi lần publish | 1.2 | ✅ Xong (2026-08-20) — xác nhận thật: publish tạo đúng 1 dòng version trong DB |
| 1.5 | Gắn tag — gọi API `taxonomy-service` (Feign) | 0.4 | ✅ Xong (2026-08-20) — assign/unassign/list tag cho content, đã test thật gọi chéo service (tạo tag ở taxonomy-service → gắn vào content ở knowledge-service) |
| 1.6 | Global search + filter (loại/tác giả/ngày/trạng thái AI) | 1.2 | ✅ Xong (2026-08-20) — `GET /contents/search`, LIKE trên title/body (không tsvector — lý do → `knowledge-api-contract-v0.1.md §1`), whitelist sort field, đã test thật kèm case lỗi (sort field không hợp lệ → 400) |
| 1.7 | Bulk actions (đổi trạng thái/di chuyển/xoá) | 1.2, 0.3 | ✅ Xong (2026-08-20) — best-effort per-id qua bean riêng `KnowledgeContentBulkService` (tránh bug self-invocation AOP), đã test thật: publish 2/3 id thành công + 1 id lỗi không chặn 2 id kia, validate MOVE thiếu `targetFolderId` → 400 |
| 1.8 | Saved Views | — | ✅ Xong (2026-08-20) — create/list (own + shared)/delete, đã test thật |
| 1.9 | Đa ngôn ngữ: `locale` + `translation_group_id` + bulk-edit UI | 1.2 | ✅ Xong một phần (2026-08-20) — tạo bản dịch (`POST .../translations`) + liệt kê nhóm bản dịch (`GET .../translations`), mỗi bản dịch publish độc lập, đã test thật. **Chưa làm:** endpoint sửa đồng thời nhiều bản dịch cùng lúc (đã nêu là câu hỏi mở ở `knowledge-api-contract-v0.1.md §3`, chưa cần tới khi có nhu cầu thật) |

**Ghi chú thực hiện:** `ContentGapSuggestion` (Epic 3) và `KnowledgeSource` (Epic 6) đã có entity + repository JPA thật trong `knowledge-service` (bảng đã tạo trong DB), đúng trạng thái "Reserved" — chưa có controller/service, đợi tới lượt epic tương ứng.

**2 lỗi vận hành thật đã gặp và sửa khi làm 1.1/1.2/1.4/1.5/1.8** (chi tiết → `knowledge-schema-v0.1.md §6b`, cần biết trước khi làm 1.6/1.7/1.9 vì cùng dạng lỗi sẽ tái diễn): (a) `@Lob` trên field `String` gây lỗi đọc ngoài transaction — đã đổi toàn bộ sang `@Column(columnDefinition="TEXT")`; (b) Hibernate tự sinh CHECK constraint cho cột enum, `ddl-auto=update` không tự cập nhật khi thêm giá trị enum mới — phải `ALTER TABLE ... DROP/ADD CONSTRAINT` tay mỗi lần mở rộng enum có dữ liệu.

### Epic 2 — Đồng bộ chỉ mục AI — ✅ Xong (2026-08-20), test thật end-to-end

Thiết kế cuối khác đáng kể so với dự thảo ban đầu — xem `knowledge-epic2-ai-sync-plan-v0.1.md` (đã duyệt): **không thêm Postgres vào ai-service**, dùng id tất định (uuid5 từ `knowledge_content_id`) + xoá-rồi-nạp-lại (idempotent) thay cho bảng `KBDocument` quan hệ.

| # | Việc | Trạng thái |
|---|---|---|
| Event `ContentChangedEvent` (1 queue `knowledge.content.changed`, phân biệt bằng `action`) | `knowledge-service`: `event/ContentChangedEvent(Publisher)`, bắn ở `publishContent`/`archiveContent`/`deleteContent` qua `@TransactionalEventListener(AFTER_COMMIT)` | ✅ Test thật: message đúng payload đã thấy trong queue qua RabbitMQ management API |
| Consumer `ai-service` | `app/clients/rabbitmq_subscriber.py` (aio-pika, `passive=True` — không tự khai báo lại topology của knowledge-service) + `app/ingestion/knowledge_sync.py` (tái dùng `chunker.py`/`seed.py::ingest_chunks`, không đổi logic cắt đoạn/embed) | ✅ Test thật: publish → chunk xuất hiện đúng nội dung trong cả Qdrant lẫn OpenSearch; archive → chunk bị xoá sạch khỏi cả hai |
| Xoá chunk cũ khi re-publish nội dung ngắn hơn | Luôn xoá-theo-`document_id` trước khi nạp lại (không phải upsert thuần) — `qdrant.py`/`opensearch.py::delete_by_document` (hàm mới) | ✅ |
| `/health` báo `degraded` nếu consumer chết | `app/main.py` — mở rộng check đã có cho Redis subscriber sang cả RabbitMQ subscriber | ✅ |

**2 lỗi vận hành thật gặp và sửa lúc code Epic 2** (bài học cho Epic 3/5/6 sau này, cùng tinh thần `knowledge-schema-v0.1.md §6b`):
1. Task nền asyncio chết vì exception (không phải bị cancel) không tự log gì — chỉ phát hiện được qua `/health` báo `degraded`, `docker logs` sạch trơn. Đã thêm log tường minh bọc toàn bộ `rabbitmq_subscriber.run()`.
2. Khai báo lại 1 queue đã tồn tại (`channel.declare_queue(..., durable=True)`) mà không khớp chính xác argument gốc (ở đây là `x-dead-letter-exchange`) bị RabbitMQ từ chối thẳng (`PRECONDITION_FAILED`), đóng channel — sửa bằng `passive=True` (chỉ kiểm tra tồn tại, không khai báo lại), đúng nguyên tắc "không phải owner thì không tự khai báo topology" đã ghi trong code nhưng ban đầu implement sai.

### Epic 3 — Content Gap Detection — ✅ Backend xong (2026-08-20), test thật end-to-end

Persistence tối thiểu (thay "Epic 0.1" cũ) → xem `knowledge-epic34-ai-persistence-plan-v0.1.md` (đã duyệt): MongoDB tái dùng kết nối Trace, 2 collection `handoffs`/`citations`, KHÔNG đụng `open_tasks`/multi-turn continuity (đó là M3.2 riêng của `ai-service`).

| # | Việc | Trạng thái |
|---|---|---|
| Ghi `HandoffRecord` tại `orchestrator.py::_handoff()` | ✅ | Test thật: seed handoff giả → job đọc đúng |
| Ghi `CitationRecord` tại `orchestrator.py::_process_info_task()` (cả DONE + ESCALATED, 5 điểm return) | ✅ | Test thật qua endpoint analytics (mục dưới) |
| Job oracle test (`app/analytics/gap_detection.py`) — trigger tay `POST /internal/jobs/gap-detection?tenantId=` (quyết định #3: không lập lịch tự động ở P1) | ✅ | **Test thật full path**: gửi tin nhắn AGENT/OUTBOUND thật qua `message-service` → seed handoff → chạy job → job tự tìm đúng tin nhắn agent, chạy lại `retrieval.run()` (bỏ ACL, đúng oracle test §9.2), so đúng ngưỡng `ANSWERABILITY=0.65` hệ thống đã có sẵn → tạo `ContentGapSuggestion` khi không tìm thấy (đã xác nhận cả 2 nhánh: câu hỏi liên quan KB → không tạo gợi ý; câu hỏi ngoài phạm vi → tạo đúng 1 gợi ý) |
| `POST /api/v1/knowledge/internal/gap-suggestions` (nội bộ, ai-service gọi) + `GET .../gap-suggestions` + `POST .../dismiss` | ✅ | `knowledge-service`, test thật: create/list/dismiss đều đúng, `sampleQueries` JSON round-trip đúng |
| 3.3 UI danh sách gợi ý | ⬜ | Ngoài phạm vi backend |
| 3.4 Nút "Tạo bài từ gợi ý" | ⬜ | Cần UI trước |

### Epic 4 — Content Performance Analytics — ✅ Backend xong (2026-08-20), test thật

| # | Việc | Trạng thái |
|---|---|---|
| `CitationRecord` persist (chung với Epic 3) | ✅ | |
| Aggregation MongoDB (group theo `document_id`, đếm verdict) — `GET /internal/analytics/content-citations?tenantId=` | ✅ | Test thật: seed 4 citation giả (2 SUPPORTED/1 UNSUPPORTED/1 CONFLICTING) → endpoint trả đúng `supportedRatio=0.5` |
| Đọc trực tiếp lúc mở UI, không đồng bộ ngược (quyết định #4) | ✅ | |
| 4.3 UI bảng hiệu suất | ⬜ | Ngoài phạm vi backend |

### Epic 5 — Mở khoá kênh tiêu thụ (Copilot / Help Center) — ✅ Backend xong (2026-08-20), test thật

| # | Ticket | Trạng thái |
|---|---|---|
| 5.1 | `ai-service`: `POST /copilot/suggest` — module mới `app/copilot/suggest.py`, tái dùng nguyên xi `retrieval.py`+`guardrail_mid.py`+`generation.py`+`verification.py` (verify_a/b/c) qua cùng luật chấp nhận như track INFO khách hàng (không nới lỏng — gợi ý có thể bị agent copy thẳng gửi khách). Khác track khách hàng: `visibility_allowed=["PUBLIC","INTERNAL"]` (agent thấy cả tài liệu nội bộ), không guardrail_pre/escalation ladder/gửi message (API đồng bộ, không có "leo thang"). | ✅ Test thật qua LLM/verify thật: câu hỏi trong phạm vi KB → trả lời đúng, trích dẫn đúng 4 chunk nguồn; câu hỏi ngoài phạm vi → `confident:false`, không bịa |
| 5.2 | `knowledge-service`: `GET /api/v1/knowledge/public/{tenantId}/contents(/{id})` — không cần JWT (đúng cơ chế `/api/v1/public/widget/**` của `channel-service`), lọc đủ 4 điều kiện `PUBLIC_ARTICLE`+`PUBLISHED`+`helpcenterEnabled`. Tách hẳn `KnowledgePublicContentService`/`PublicContentResponse` riêng khỏi service/DTO nội bộ — không có đường nào lỡ rò draft/internal content ra ngoài. | ✅ Test thật: list/get đúng bài đủ điều kiện; get bài không đủ điều kiện → 404, không rò |
| 5.3 | Frontend Help Center tối giản (danh sách + chi tiết bài viết, đọc API 5.2) | ⬜ Ngoài phạm vi backend — làm sau (đã thống nhất với người dùng: phần UI làm sau) |

### Epic 6 — Đồng bộ nguồn ngoài — ✅ Backend xong (2026-08-20), test thật với PDF/URL công khai thật

Phân tích + quyết định → `knowledge-epic6-external-sync-plan-v0.1.md`. Điểm khác so với dự thảo ban đầu: PDF không upload trực tiếp qua `knowledge-service` — client tự upload qua `storage-service` (luồng có sẵn), gửi `fileUrl` sang; `knowledge-service` tự tải về parse bằng Apache PDFBox. Website dùng Jsoup, chỉ 1 trang, không crawl đệ quy.

**Vá bảo mật thật phát hiện lúc review chất lượng (2026-08-20, sau khi báo cáo lỗ hổng cho người dùng):** cả 2 connector nhận URL từ người dùng rồi server tự tải về — **SSRF chưa được chặn ở bản đầu**. Đã thêm `SsrfGuard.assertPublicHttpUrl()` (chặn scheme khác http/https, chặn IP loopback/site-local RFC1918/link-local sau khi resolve DNS) gọi trước mọi lần tải ở cả `PDF_UPLOAD`/`WEBSITE_CRAWL`. Test thật: trỏ vào chính `knowledge-service` nội bộ và `localhost` → 400, URL công khai thật (`example.com`) vẫn hoạt động bình thường (không hồi quy). Giới hạn còn lại, cố ý chưa giải quyết: DNS rebinding (ghi rõ trong code, rủi ro thấp ở quy mô hiện tại).

**Vòng 2 — audit toàn bộ code vs tài liệu (2026-08-20, fork riêng đọc lại ~70 file), 4 vấn đề thật tìm thấy và đã sửa, có test xác nhận:**
1. **SSRF bypass qua HTTP redirect (nghiêm trọng nhất — cùng lớp lỗi vừa vá nhưng chưa đóng triệt để)**: `SsrfGuard` chỉ kiểm tra URL gốc, nhưng `Jsoup.connect().get()` mặc định tự follow redirect (3xx) — không re-check. Sửa: bỏ hẳn cơ chế follow-redirect của Jsoup, tự viết `fetchBytesSafely()` follow redirect thủ công (tối đa 5 hop), validate `SsrfGuard` ở **từng hop**, dùng chung cho cả `PDF_UPLOAD`/`WEBSITE_CRAWL`. Test thật bằng redirect server tự dựng trong mạng nội bộ (không phụ thuộc dịch vụ ngoài không ổn định): redirect trỏ vào `knowledge-service` nội bộ → 400 đúng; URL hợp lệ không redirect vẫn hoạt động (không hồi quy).
2. **`SourceResponse` thiếu field `contentType`** (MapStruct âm thầm bỏ qua, không lỗi biên dịch) — đã thêm field, test thật xác nhận trả về đúng.
3. **`KnowledgeTagService.assignTag/unassignTag` gắn nhầm `@Transactional(readOnly = true)`** (đều là thao tác ghi thật) — sửa thành `@Transactional`, test thật assign/unassign vẫn đúng.
4. **`archiveContent()` thiếu guard chặn archive lại content đã `ARCHIVED`** (không nhất quán với `publishContent()`) — thêm guard, test thật: archive lần 2 → 409 đúng.

**Xác nhận qua pipeline khách hàng sống (2026-08-20), không phải suy luận từ code:** dựng đủ luồng thật (contact-service tạo guest contact → conversation-service tạo conversation, set `BOT_HANDLED` → message-service nhận tin CUSTOMER thật → publish Redis → `ai-service` debounce → `handle_turn` → `_run_pipeline`) để xác nhận 2 điểm sửa vào `orchestrator.py` cho Epic 3/4 (đổi chữ ký `_handoff()`, thêm `_record_citations()` ở 5 điểm return) **hoạt động đúng trong pipeline thật, không phá gì đang chạy**:
- Câu hỏi ngoài phạm vi KB → escalate đúng (`reason=unanswerable`) → `HandoffRecord` thật được ghi vào MongoDB với `turn_id`/`tenant_id`/`handoff_message_id` khớp đúng message thật gửi qua `message-service`.
- Câu hỏi bị verifier gắn cờ `CONFLICTING` → escalate đúng (`reason=conflicting_claim`) → 7 `CitationRecord` thật được ghi, đúng `verifier_verdict`/`task_status=ESCALATED` cho từng câu/chunk.
- Bot vẫn gửi đúng tin nhắn bàn giao qua `message-service`, conversation vẫn chuyển đúng `PENDING_AGENT` — hành vi cũ không bị phá.

| # | Ticket | Trạng thái |
|---|---|---|
| 6.1 | `KnowledgeSource` CRUD (`POST/GET/DELETE .../sources`) | ✅ |
| 6.2 | Connector `PDF_UPLOAD` — tải `fileUrl`, PDFBox trích text | ✅ Test thật với PDF công khai thật (orimi.com/pdf-test.pdf) — trích đúng nội dung |
| 6.3 | Connector `WEBSITE_CRAWL` — Jsoup, 1 trang | ✅ Test thật với example.com — trích đúng title + body |
| Nội dung import luôn `DRAFT`+`review_status=PENDING_REVIEW`, `authority_level=EXTERNAL_CONTRIBUTED` — không tự publish | ✅ | |
| Re-sync: cập nhật nếu còn `DRAFT`, bỏ qua nếu đã `PUBLISHED`/`ARCHIVED` (không ghi đè quyết định con người) | ✅ | Test thật cả 2 nhánh (`UPDATED` khi còn draft, `SKIPPED_ALREADY_PUBLISHED` sau khi publish) |
| Lỗi tải/parse → `source.syncStatus=BROKEN` + `lastError`, không crash | ✅ | Test thật (URL 403/404) |
| 6.4 | Connector OAuth (`CONFLUENCE/NOTION/GURU/ZENDESK`) | ⬜ Hoãn tới khi có tenant thật cần — đã chốt từ trước, không đổi |

### Epic 7 — Macro (ghi chú, KHÔNG thuộc phạm vi `knowledge-service`)

Thuộc domain `conversation-service`/inbox — đã có sẵn permission key (`inbox:manage_shared_macros` v.v., xem §3 mục 3). Không lên kế hoạch chi tiết ở đây; ghi lại để khi làm xong Knowledge Hub không quên đây là mảnh còn thiếu nếu muốn phủ 100% danh sách Intercom.

---

## 10. Thứ tự build khuyến nghị (gộp epic lại thành lộ trình 1 luồng)

```
Epic 0 (nền tảng) → Epic 1 (CMS lõi) → Epic 2 (đồng bộ AI)
                                              │
                    ┌─────────────────────────┼─────────────────────────┐
                    ▼                         ▼                         ▼
              Epic 3 (Gap Detection)   Epic 4 (Analytics)        Epic 5 (Copilot/Help Center)
                    │                         │
                    └──────────── không phụ thuộc lẫn nhau, làm song song được ──────────┘

Epic 6 (nguồn ngoài) — làm bất kỳ lúc nào sau Epic 1, độc lập với 2/3/4/5
Epic 7 (Macro) — sáng kiến riêng, ngoài phạm vi file này
```

**Điểm nghẽn thật sự duy nhất:** Epic 0.1 (persist Turn/Task/Citation ở ai-service). Không làm cái này thì Epic 3 và Epic 4 — 2 tính năng "thông minh" nhất trong toàn bộ Knowledge Hub — không thể bắt đầu.

---

## 11. Bước tiếp theo

1. Xác nhận WBS ở §9 (đặc biệt thứ tự Epic 0 → 1 → 2 trước khi rẽ nhánh).
2. Viết `docs/knowledge/knowledge-schema-v0.1.md` — DDL logic đầy đủ cho 6 entity ở §7 (không phải mức khái niệm nữa).
3. Viết `docs/knowledge/knowledge-api-contract-v0.1.md` — REST CRUD `knowledge-service` + hợp đồng event RabbitMQ (§8) + API mới ở `ai-service` (Epic 5.1).
4. Bắt đầu code từ Epic 0, không code Epic 1 trước khi 0.2-0.4 xong (route/permission/scaffold).
