# Knowledge Hub — Schema chi tiết (v0.1)

> Tài liệu con của [`knowledge-feature-plan-v0.1.md`](./knowledge-feature-plan-v0.1.md). Bước 2 (schema) sau khi §4/§9 của kế hoạch đã chốt. Quy ước Postgres/JPA lấy nguyên từ `taxonomy-service` (đã đọc code thật, không đoán): `id` kiểu `String` PK sinh bằng `GenerationType.UUID`, timestamp `LocalDateTime` set qua `@PrePersist`/`@PreUpdate`, không có base entity class chung — mỗi entity tự khai báo. `knowledge-service` implement bằng Java Spring Boot (đã xác nhận với người dùng, xem `knowledge-feature-plan-v0.1.md §4 mục 1`).

---

## 0. Quy ước

1. **PK** = `String` (UUID, `GenerationType.UUID`) — khớp `TagDefinition`, không dùng kiểu `UUID` Java thuần (taxonomy-service không dùng).
2. **Timestamp** = `LocalDateTime`, set qua `@PrePersist`/`@PreUpdate`, không dùng `@CreationTimestamp` của Hibernate (taxonomy-service tự tay set, giữ nhất quán).
3. **Enum** = `@Enumerated(EntityType.STRING)`, lưu tên hằng số, không lưu ordinal.
4. **Đa tenant**: mọi bảng có `tenant_id` (String, not null), index tổ hợp `(tenant_id, ...)` cho mọi truy vấn liệt kê.
5. **3 mức "chưa dùng"** kế thừa từ `ai-service/schema-v0.1.md §0.5`, dùng lại nguyên xi để nhất quán thuật ngữ toàn hệ thống:
   - **Dormant** — field tồn tại, ở P1 không thao tác qua UI, đã có chỗ trong schema.
   - **Reserved** — bảng tồn tại, 0 hàng tới khi epic tương ứng bắt đầu.
   - **Hoãn** — chưa thiết kế ở file này.
6. **Soft-reference chéo service**: `author_id`, `owner_id`, `created_by` trỏ `TenantMember.id` (membership-service) — không FK cứng, validate lúc ghi qua Feign (đúng nguyên tắc `ai-service/schema-v0.1.md §0.2`, tái áp dụng ở đây).

---

## 1. Sơ đồ tổng quan

```mermaid
erDiagram
    KNOWLEDGE_FOLDER ||--o{ KNOWLEDGE_FOLDER : "parent_id (con)"
    KNOWLEDGE_FOLDER ||--o{ KNOWLEDGE_CONTENT : "chứa"
    KNOWLEDGE_CONTENT ||--o{ KNOWLEDGE_CONTENT_VERSION : "snapshot"
    KNOWLEDGE_CONTENT }o--o{ KNOWLEDGE_CONTENT : "translation_group_id"
    KNOWLEDGE_CONTENT }o--o{ CONTENT_TAG_LINK : "gắn tag (tag thật ở taxonomy-service)"
    KNOWLEDGE_SOURCE ||--o{ KNOWLEDGE_CONTENT : "sinh ra (source_id)"
    CONTENT_GAP_SUGGESTION }o--o| KNOWLEDGE_CONTENT : "promoted_content_id"
    KNOWLEDGE_SAVED_VIEW }o--o| KNOWLEDGE_FOLDER : "scope_folder_id (nullable)"
```

---

## 2. Epic 1 — CMS lõi

### 2.1. `KnowledgeFolder`

| Field | Kiểu | Null | Ghi chú |
|---|---|---|---|
| `id` | String (UUID) | No | PK |
| `tenant_id` | String | No | Index `(tenant_id, parent_id)` |
| `parent_id` | String → self | Yes | Null = root |
| `name` | String | No | |
| `sort_order` | Integer | No, default 0 | Thứ tự hiển thị trong cùng cấp cha |
| `depth` | Integer | No | Tính tại thời điểm tạo (root=0). **Ràng buộc: `depth ≤ 10`** — validate ở service layer lúc tạo/di chuyển folder (§`knowledge-feature-plan-v0.1.md §5`: "Folder tối đa 10 sub-folder"), không phải CHECK constraint DB vì cần thông báo lỗi rõ ràng phía API, không phải lỗi SQL thô |
| `created_by` | String (TenantMember.id) | No | |
| `created_at`, `updated_at` | LocalDateTime | No | `@PrePersist`/`@PreUpdate` |

**Quy tắc di chuyển folder (Epic 1.7 bulk move):** khi đổi `parent_id`, phải tính lại `depth` của chính nó **và toàn bộ cây con** (đệ quy) — nếu phép move làm bất kỳ nhánh con nào vượt `depth=10`, từ chối cả thao tác (không move một phần).

### 2.2. `KnowledgeContent`

| Field | Kiểu | Null | Ghi chú |
|---|---|---|---|
| `id` | String (UUID) | No | PK — **đây chính là `source_ref` mà `KBDocument.source_ref` bên ai-service sẽ trỏ tới** (xem `knowledge-feature-plan-v0.1.md §8`) |
| `tenant_id` | String | No | |
| `folder_id` | String → KnowledgeFolder | Yes | Null = chưa phân loại |
| `type` | Enum `PUBLIC_ARTICLE \| INTERNAL_ARTICLE \| SNIPPET` | No | Quyết định #7 |
| `title` | String | No | |
| `body` | Text (Markdown) | No | Quyết định #2 |
| `status` | Enum `DRAFT \| PUBLISHED \| ARCHIVED` | No | |
| `visibility` | Enum `PUBLIC \| INTERNAL \| AGENT_ONLY` | No | Map 1-1 `KBDocument.visibility` (ai-service) |
| `authority_level` | Enum `OFFICIAL_POLICY \| PRODUCT_DOC \| FAQ \| AGENT_TRANSCRIPT \| EXTERNAL_CONTRIBUTED` | No | Map 1-1 `KBDocument.authority_level` |
| `fin_enabled` | Boolean | No, default false | **Chỉ cờ có tác dụng thật ở P1** — bật thì Epic 2 mới đồng bộ sang ai-service |
| `copilot_enabled` | Boolean | No, default false | **Dormant tới Epic 5.1** |
| `helpcenter_enabled` | Boolean | No, default false | **Dormant tới Epic 5.2/5.3** |
| `locale` | String (BCP-47, vd `vi`, `en`) | No, default `vi` | Epic 1.9 |
| `translation_group_id` | String (UUID) | Yes | Cùng group_id = bản dịch của nhau. Null = chưa có bản dịch khác. Tự sinh = `id` của bản gốc khi tạo bản dịch đầu tiên |
| `review_status` | Enum `NONE \| PENDING_REVIEW \| APPROVED` | No, default `NONE` | Dùng khi `source = AGENT_ANSWER_PROMOTED` (Epic 3.4) |
| `source` | Enum `MANUAL \| AGENT_ANSWER_PROMOTED \| IMPORT` | No, default `MANUAL` | Map 1-1 `KBDocument.ingested_from` |
| `source_id` | String → KnowledgeSource | Yes | Chỉ set khi `source = IMPORT` (Epic 6) |
| `owner_id` | String (TenantMember.id) | Yes | Map 1-1 `KBDocument.owner_id` — v0.1 luôn null (đúng lý do đã nêu ở ai-service: chưa có nội dung sở hữu-theo-end-user) |
| `effective_from` | LocalDateTime | No | |
| `effective_to` | LocalDateTime | Yes | Null = còn hiệu lực |
| `author_id` | String (TenantMember.id) | No | |
| `created_at`, `updated_at`, `published_at` | LocalDateTime | published_at Yes | |

**Unique constraint:** không có ràng buộc unique cứng trên `(tenant_id, title)` — Intercom cho phép trùng tiêu đề giữa các folder khác nhau, không nên chặn ở DB.

**Index bắt buộc:** `(tenant_id, status)`, `(tenant_id, folder_id)`, `(tenant_id, type, status)` — phục vụ Epic 1.6 (search/filter) và Epic 1.7 (bulk theo trạng thái).

**Full-text search (Epic 1.6):** thêm cột `search_vector tsvector` (generated, `to_tsvector('simple', title || ' ' || body)`), GIN index. Dùng `'simple'` config chứ không `'vietnamese'` — Postgres không có dictionary tiếng Việt built-in; nếu cần search tiếng Việt có dấu chính xác hơn, đó là nợ kỹ thuật ghi nhận cho sau (không chặn P1, ai-service cũng đang dùng `underthesea` pre-tokenize cho OpenSearch — có thể tham khảo cách tương tự nếu search tiếng Việt trở thành vấn đề thật).

### 2.3. `KnowledgeContentVersion`

| Field | Kiểu | Null | Ghi chú |
|---|---|---|---|
| `id` | String (UUID) | No | PK |
| `content_id` | String → KnowledgeContent | No | Index |
| `title_snapshot` | String | No | |
| `body_snapshot` | Text | No | |
| `status_snapshot` | Enum (giống `KnowledgeContent.status`) | No | |
| `edited_by` | String (TenantMember.id) | No | |
| `created_at` | LocalDateTime | No | Ghi 1 dòng **mỗi lần trạng thái chuyển sang `PUBLISHED`** — không ghi mỗi lần lưu draft (tránh phình bảng vô ích, đúng tinh thần quyết định #4: "snapshot append-only mỗi lần publish, không phải mỗi keystroke") |

### 2.4. `KnowledgeSavedView` (Epic 1.8)

| Field | Kiểu | Null | Ghi chú |
|---|---|---|---|
| `id` | String (UUID) | No | PK |
| `tenant_id` | String | No | |
| `owner_id` | String (TenantMember.id) | No | Người tạo view |
| `name` | String | No | |
| `filter_json` | Text (JSON) | No | `{type?, status?, folderId?, authorId?, dateFrom?, dateTo?, aiEnabled?}` — shape tối giản khớp đúng bộ lọc Epic 1.6, không thiết kế query DSL tổng quát |
| `is_shared` | Boolean | No, default false | false = chỉ `owner_id` thấy; true = cả tenant thấy (khớp permission `knowledge:saved_views`) |
| `created_at` | LocalDateTime | No | |

### 2.5. Tag — không tạo bảng riêng

Gắn tag qua **API của `taxonomy-service`** (`TagAssignment`, đã tồn tại — xem `taxonomy-service/model/TagAssignment.java`), truyền `entityType="KNOWLEDGE_CONTENT"`, `entityId=<KnowledgeContent.id>`. `knowledge-service` không lưu bản sao liên kết tag nào — tránh 2 nguồn sự thật, đúng nguyên tắc đã dùng xuyên suốt hệ thống này.

**Điều kiện cần xác nhận trước khi code Epic 1.5:** `taxonomy-service` hiện có `EntityType` enum cố định (`model/EntityType.java`) — cần đọc file đó và **thêm giá trị `KNOWLEDGE_CONTENT`** nếu chưa có, đây là 1 dòng sửa ở `taxonomy-service`, không phải việc tự chế phía `knowledge-service`.

---

## 3. Epic 3 — Content Gap Detection (Reserved tới khi Epic 0.1 xong)

### 3.1. `ContentGapSuggestion`

| Field | Kiểu | Null | Ghi chú |
|---|---|---|---|
| `id` | String (UUID) | No | PK |
| `tenant_id` | String | No | |
| `suggested_topic` | String | No | Tóm tắt chủ đề bị thiếu, sinh bởi job offline (Epic 3.1) |
| `sample_queries` | Text (JSON array of string) | No | Vài câu hỏi thật đại diện cho cụm này |
| `impact_score` | Integer | No | Đếm số lượt hỏi trượt thuộc cùng cụm — job offline tính, không phải người nhập tay |
| `status` | Enum `NEW \| DISMISSED \| PROMOTED` | No, default `NEW` | |
| `promoted_content_id` | String → KnowledgeContent | Yes | Set khi bấm "Tạo bài từ gợi ý" (Epic 3.4) |
| `detected_at` | LocalDateTime | No | |

**Nguồn dữ liệu đầu vào (không phải field ở đây, ghi rõ để không quên):** job Epic 3.1 đọc từ `ai-service` — cụ thể là `Turn`/`Task`/`Citation` đã persist (Epic 0.1) cộng transcript câu trả lời thật của agent sau handoff (hiện nằm trong nội dung message `INTERNAL` gửi qua `message-service`, xem `api-contract-v0.1.md §4.8` của ai-service). Đây là ranh giới rõ: `ContentGapSuggestion` là bảng của `knowledge-service`, nhưng **được ghi bởi 1 job/service khác** (có thể là job trong `ai-service` gọi `POST` sang `knowledge-service`, hoặc job riêng — quyết định khi viết api-contract, không chốt ở đây).

---

## 4. Epic 6 — Đồng bộ nguồn ngoài (Reserved tới khi Epic 1 xong)

### 4.1. `KnowledgeSource`

| Field | Kiểu | Null | Ghi chú |
|---|---|---|---|
| `id` | String (UUID) | No | PK |
| `tenant_id` | String | No | |
| `connector_kind` | Enum `PDF_UPLOAD \| WEBSITE_CRAWL \| CONFLUENCE \| NOTION \| GURU \| ZENDESK` | No | |
| `name` | String | No | Tên hiển thị nguồn |
| `config` | Text (JSON) | No | Gộp cấu hình theo connector (URL, auth token đã mã hoá, mapping...) — **cố ý không chi tiết hoá thành cột riêng**, cùng lý do `ai-service` đã áp dụng cho `ToolConnector.mapping_config` (`schema-v0.1.md §3.3`: "0 dữ liệu tới v0.2 — chi tiết hoá sớm dễ sai hình dạng") |
| `sync_status` | Enum `ACTIVE \| BROKEN \| UNVERIFIED` | No, default `UNVERIFIED` | |
| `last_synced_at` | LocalDateTime | Yes | |
| `last_error` | String | Yes | |
| `created_at` | LocalDateTime | No | |

**Secret không bao giờ lưu thô** trong `config` — nếu connector cần token (Confluence/Notion/Zendesk OAuth), lưu `secret_ref` trỏ tới nơi mã hoá (chi tiết cơ chế mã hoá để khi code Epic 6.4, không chốt ở đây vì P1 chỉ cần `PDF_UPLOAD`/`WEBSITE_CRAWL` — không cần OAuth).

---

## 5. Bảng tổng hợp Enum (tham chiếu nhanh)

| Enum | Giá trị | Dùng ở |
|---|---|---|
| `ContentType` | `PUBLIC_ARTICLE, INTERNAL_ARTICLE, SNIPPET` | `KnowledgeContent.type` |
| `ContentStatus` | `DRAFT, PUBLISHED, ARCHIVED` | `KnowledgeContent.status`, `KnowledgeContentVersion.status_snapshot` |
| `Visibility` | `PUBLIC, INTERNAL, AGENT_ONLY` | `KnowledgeContent.visibility` — **trùng tên enum với `ai-service`, giá trị giống hệt, cố ý để map 1-1 không cần bảng chuyển đổi** |
| `AuthorityLevel` | `OFFICIAL_POLICY, PRODUCT_DOC, FAQ, AGENT_TRANSCRIPT, EXTERNAL_CONTRIBUTED` | `KnowledgeContent.authority_level` — trùng `ai-service` |
| `ReviewStatus` | `NONE, PENDING_REVIEW, APPROVED` | `KnowledgeContent.review_status` |
| `ContentSource` | `MANUAL, AGENT_ANSWER_PROMOTED, IMPORT` | `KnowledgeContent.source` — trùng `ai-service.KBDocument.ingested_from` |
| `GapSuggestionStatus` | `NEW, DISMISSED, PROMOTED` | `ContentGapSuggestion.status` |
| `ConnectorKind` | `PDF_UPLOAD, WEBSITE_CRAWL, CONFLUENCE, NOTION, GURU, ZENDESK` | `KnowledgeSource.connector_kind` |
| `SourceSyncStatus` | `ACTIVE, BROKEN, UNVERIFIED` | `KnowledgeSource.sync_status` — trùng cấu trúc `ai-service.ToolConnector.status` |

---

## 6. Ánh xạ ngược Epic → bảng (traceability)

| Epic | Bảng chạm tới |
|---|---|
| 1.1 | `KnowledgeFolder` |
| 1.2, 1.3, 1.9 | `KnowledgeContent` |
| 1.4 | `KnowledgeContentVersion` |
| 1.5 | *(không tạo bảng — gọi `taxonomy-service`)* |
| 1.6 | `KnowledgeContent.search_vector` |
| 1.7 | `KnowledgeContent`, `KnowledgeFolder` (thao tác hàng loạt, không bảng mới) |
| 1.8 | `KnowledgeSavedView` |
| 3.x | `ContentGapSuggestion` |
| 6.x | `KnowledgeSource`, `KnowledgeContent.source_id` |

Không có bảng "phòng xa" ngoài 2 mục Reserved đã đánh dấu tường minh (§3, §4) — khớp nguyên tắc đã dùng ở `ai-service`.

---

## 6b. Bài học vận hành thật (phát hiện lúc code + test Epic 1, 2026-08-20)

Hai lỗi này **sẽ tái diễn** ở mọi epic sau nếu không biết trước — ghi lại để không debug lại từ đầu:

1. **Không dùng `@Lob` trên field `String` trong JPA/Hibernate 7 + Postgres.** `@Lob` map sang kiểu `oid` (Postgres Large Object), bắt buộc đọc qua LOB streaming API, chỉ hoạt động trong transaction thật (auto-commit → lỗi `Large Objects may not be used in auto-commit mode`). Mọi field `TEXT` dài (body, config, filter_json, sample_queries...) phải khai báo `@Column(columnDefinition = "TEXT")`, **không** `@Lob`. Áp dụng cho mọi entity mới ở Epic 3/6 (`ContentGapSuggestion.sampleQueries`, `KnowledgeSource.config` — **đã sửa đúng ngay từ đầu**, nhưng nhắc lại vì đây là lỗi dễ tái phạm khi copy-paste sang service khác).
2. **Hibernate 7 tự sinh CHECK constraint cho cột enum `@Enumerated(STRING)`** (vd `knowledge_contents_type_check`) tại thời điểm bảng được tạo. `spring.jpa.hibernate.ddl-auto=update` **không tự cập nhật constraint này** khi thêm giá trị enum mới vào code Java — insert giá trị mới sẽ bị Postgres từ chối ở tầng DB dù code Java hoàn toàn hợp lệ. Gặp thật khi thêm `EntityType.KNOWLEDGE_CONTENT` vào `taxonomy-service` (bảng `tag_definitions`/`tag_assignments` đã tồn tại từ trước). **Cách sửa mỗi lần thêm giá trị enum vào một cột đã tồn tại dữ liệu:** `ALTER TABLE ... DROP CONSTRAINT ..._check; ALTER TABLE ... ADD CONSTRAINT ..._check CHECK (col IN (...danh sách mới...));` chạy tay qua `psql` — không có cách nào để Hibernate tự làm việc này với `ddl-auto=update`. Áp dụng cho **mọi** cột enum ở `knowledge-service` khi mở rộng giá trị (vd thêm `ContentType`/`ConnectorKind` mới ở Epic 6).

---

## 7. Việc cần xác nhận trước khi viết API contract

| # | Việc | Ai làm |
|---|---|---|
| 1 | Thêm `KNOWLEDGE_CONTENT` vào `EntityType` enum của `taxonomy-service` (§2.5) | `taxonomy-service`, 1 dòng |
| 2 | Job Epic 3.1 (oracle test) đặt ở `ai-service` hay ở `knowledge-service`? (§3.1 chưa chốt ai gọi ai) | Chốt lúc viết `knowledge-api-contract-v0.1.md` |
| 3 | Cơ chế mã hoá `secret_ref` cho connector OAuth (Epic 6.4) | Hoãn tới khi bắt đầu Epic 6.4, không chặn P1 |

---

*Bước tiếp theo: `knowledge-api-contract-v0.1.md` — REST CRUD cho `knowledge-service` (Epic 0-1 trước), hợp đồng event RabbitMQ với `ai-service` (Epic 2), API mới ở `ai-service` cho Copilot (Epic 5.1). Viết theo đúng thứ tự Epic ở `knowledge-feature-plan-v0.1.md §10`.*
