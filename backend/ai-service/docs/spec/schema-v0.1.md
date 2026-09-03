# Data Contract v0.1 — Schema chi tiết (bước 2)

> Tài liệu con của [design-criteria.md](../reference/design-criteria.md) + [scope-v0.1.md](./scope-v0.1.md). Đây là bước 2: thiết kế logical schema cho đúng 8 use case đã chốt — không phải thiết kế trừu tượng, không phải DDL thật (chưa chọn DB engine).
>
> **Đã bổ sung sau khi nối Knowledge Hub (2026-08-26)** — phạm vi mới xem [scope-v0.2.md](./scope-v0.2.md). Các mục đã đổi so với bản 18/08: **§5.1** (`KBDocument` không còn là bảng của ai-service) · **§5.2** (thêm `fin_enabled`/`copilot_enabled`) · **§5.4** (mới — ánh xạ id với knowledge-service, quy tắc xoá-rồi-nạp-lại) · **§7.2** (MongoDB đã chốt thật; store quan hệ vẫn treo) · **§7.3** (mới — `HandoffRecord`/`CitationRecord`) · **§10.3** (KB ingestion lifecycle đã làm một phần). Mọi mục khác giữ nguyên và vẫn là nguồn đúng.

---

## 0. Nguyên tắc & quy ước

1. **Chỉ thiết kế entity hoàn toàn mới.** `Contact` (end-user), `Conversation`, `Message`, `TenantChannel` đã tồn tại ở service khác — ai-service **không tạo bảng trùng**, chỉ lưu ID tham chiếu (xem §2).
2. **Liên kết chéo service là soft-reference**, không FK cứng — mỗi service có DB riêng. Mọi cột kiểu `xxx_id` trỏ sang service khác được validate qua API lúc ghi, không phải qua ràng buộc DB.
3. **Kiểu dữ liệu logic**, không gắn DB engine cụ thể: `UUID`, `TEXT`, `JSON`, `TIMESTAMP`, `ENUM(...)`, `BOOLEAN`, `FLOAT`, `INT`.
4. **PK là UUID** cho mọi entity ai-service — khớp quy ước đã thấy ở `contact-service`.
5. **Ba mức "chưa dùng"**, phân biệt rõ để không lẫn lộn:
   - **Dormant** — field/giá trị enum tồn tại, v0.1 không sinh dữ liệu, nhưng thuộc thiết kế đã chốt ở `design-criteria.md`. Đánh dấu tại chỗ.
   - **Reserved** — bảng tồn tại, 0 hàng ở v0.1, chờ v0.2 (vd `ToolConnector`).
   - **Hoãn** — chưa thiết kế ở file này, có lộ trình rõ ở §10.
6. **Tham chiếu chéo tài liệu**: mọi `§x.y` không ghi rõ nguồn là trỏ tới `design-criteria.md`.

---

## 1. Sơ đồ tổng quan

```mermaid
erDiagram
    BOT_VERSION ||--o{ TOOL_DEFINITION : chứa
    BOT_VERSION ||--o{ ROUTER_EXAMPLE : chứa
    BOT_VERSION ||--o{ CONFIDENCE_THRESHOLD : chứa
    BOT_VERSION ||--o{ TURN : "chạy dưới"
    TOOL_DEFINITION ||--o{ ROUTER_EXAMPLE : "few-shot cho"
    TOOL_DEFINITION |o--o| TOOL_CONNECTOR : "trỏ tới (chỉ khi EXTERNAL)"
    TOOL_DEFINITION ||--o{ TASK : "được gọi bởi (track read/action)"

    TURN ||--o{ TASK : "sinh ra / cập nhật"
    TURN ||--o{ TRACE : "ghi lại (span turn-level)"
    TURN ||--o{ FEEDBACK_SIGNAL : "thu nhãn (shadow mode)"
    TASK ||--o{ TRACE : "ghi lại (span task-level)"
    TASK ||--o{ CITATION : "trích dẫn (track info)"
    TASK ||--o{ ACTION_AUDIT : "thực thi (track read/action)"

    KB_DOCUMENT ||--o{ KB_CHUNK : "được cắt thành"
    CITATION }o--|| KB_CHUNK : "tham chiếu"

    EXT_CONVERSATION ||--o{ TURN : "sở hữu (external, conversation-service)"
    EXT_CONTACT ||--o{ TURN : "là actor (external, contact-service)"
    EXT_MESSAGE ||--|| TURN : "inbound/outbound (external, message-service)"
```

---

## 2. Bảng tái sử dụng (external — chỉ lưu ID tham chiếu, không tạo entity)

| Khái niệm | Service sở hữu | Field tham chiếu trong ai-service | Cách lấy |
|---|---|---|---|
| End-user | `contact-service` (`Contact.id`) | `contact_id` | Đã resolve trước khi vào ai-service (Channel Gateway / widget guest-contact) |
| Hội thoại | `conversation-service` (`Conversation.id`) | `conversation_id` | Trigger từ Redis topic `conversation:last-message-topic` |
| Tin nhắn | `message-service` (Mongo, `Message.ID`) | `inbound_message_id`, `outbound_message_id` | Từ event + khi POST trả lời (`senderType=BOT`) |
| Kênh + config | `channel-service` (`TenantChannel.id`) | `channel_id` | Đọc `config` (jsonb) để biết cấu hình bot theo kênh |
| Tenant | `workspace-service` (Tenant/Workspace) | `tenant_id` | Có sẵn trong mọi request đã xác thực |
| Agent (nhân viên tenant) | `membership-service` / `identity-service` | `agent_id` | Chỉ dùng trong `FeedbackSignal` (§8) |

**Không bảng nào của ai-service lưu lại nội dung tin nhắn** — nội dung luôn lấy từ `message-service` qua `inbound_message_id`/`outbound_message_id`, tránh hai nguồn sự thật.

---

## 3. Config plane — Bot Version & cấu hình theo tenant

Neo bởi nguyên tắc §1.1/§1.2: mọi cấu hình dưới đây thuộc về một `BotVersion` bất biến, không phải "mới nhất".

### 3.1. `BotVersion`

| Field | Kiểu | Nullable | Mô tả |
|---|---|---|---|
| `id` | UUID | No | PK |
| `tenant_id` | UUID | No | |
| `version_label` | TEXT | No | vd `"v0.1-2026.08"` |
| `status` | ENUM(`DRAFT, EVAL_PENDING, EVAL_FAILED, CANARY, PUBLISHED, ARCHIVED`) | No | **v0.1 chỉ dùng `DRAFT` → `PUBLISHED`.** Bốn giá trị còn lại **dormant** — chúng chỉ có nghĩa khi eval gate/canary tồn tại, mà cái đó hoãn sang v0.2 (§10). |
| `rollout_stage` | ENUM(`SHADOW, LIMITED, EXPANDED, FULL`) | No | Bốn nấc cold-start §10. Quyết định: bot có lộ ra end-user không, tier nào được bật. Xem §3.1.1. |
| `runtime_limits` | JSON | No | Giới hạn vòng lặp + rate limit — §4.3 ghi rõ đây là **cấu hình được**, không phải hằng số. Xem §3.1.2. |
| `policy_rules` | JSON (array) | No, default `[]` | Policy nội dung §7.2. **Là JSON, không phải bảng riêng** — xem lý do ở §3.5. |
| `parent_version_id` | UUID (self-ref) | Yes | **Dormant ở v0.1** — phục vụ diff/rollback khi có canary |
| `created_by` | TEXT | No | |
| `created_at` | TIMESTAMP | No | |
| `published_at` | TIMESTAMP | Yes | |

**Ghi chú:** runtime (`Turn`, `Task`, `Trace`) luôn ghim `bot_version_id`. Không thành phần nào đọc "cấu hình mới nhất" trực tiếp.

#### 3.1.1. `rollout_stage` — ánh xạ sang hành vi

| Stage | `Turn.visibility_mode` | Track/tier được bật | Tương ứng §10 |
|---|---|---|---|
| `SHADOW` | `SHADOW` | Tất cả (nhưng ACTION dừng ở đề xuất — §4.1.1) | Ngày 0 |
| `LIMITED` | `LIVE` | INFO + READ (tier 0) | Ngày ~7 "Hé cửa" |
| `EXPANDED` | `LIVE` | + ACTION tier 1 | Ngày ~30 "Nới" |
| `FULL` | `LIVE` | + tier 2 (ngoài phạm vi v0.1) | Ổn định |

Đây cũng là chỗ giải quyết vấn đề "nấc nào bật tier nào" — trước đây chỉ có `ToolDefinition.is_active` từng tool, thủ công và dễ sót.

#### 3.1.2. Hình dạng `runtime_limits`

Gộp cả giới hạn vòng lặp (§4.3) lẫn ngưỡng rate limit (§D checklist) vào một field, thay vì hai bảng:

```json
{
  "max_retrieval_reformulate": 2,
  "max_clarification_turns": 2,
  "confirm_ttl_seconds": 1800,
  "max_tool_retry": 3,
  "turn_timeout_seconds": 30,
  "rate_limit_per_enduser_hour": 60,
  "rate_limit_per_tenant_hour": 5000
}
```

**Bộ đếm** rate limit không nằm ở đây — đó là việc của Redis (TTL counter, đã có sẵn trong hạ tầng). Bảng này chỉ giữ **ngưỡng**.

### 3.2. `ToolDefinition` (Tool Registry)

| Field | Kiểu | Nullable | Mô tả |
|---|---|---|---|
| `id` | UUID | No | PK |
| `bot_version_id` | UUID → BotVersion | No | |
| `tool_code` | TEXT | No | vd `get_invoices` — cũng là "intent code" cho track read/action (§5.2: taxonomy đóng *chính là* Tool Registry, không tách bảng Intent riêng) |
| `track` | ENUM(`READ, ACTION`) | No | Track `INFO` không cần hàng ở bảng này (§5.2) |
| `tier` | INT (0–3) | No | |
| `description_for_llm` | TEXT | No | Prompt mô tả tool cho router |
| `param_schema` | JSON | No | Validate slot (§5.1) |
| `response_schema` | JSON | No | Render template fact số (§6.5) |
| `connector_kind` | ENUM(`MOCK, INTERNAL, EXTERNAL`) | No | **v0.1: luôn `MOCK`** (scope-v0.1.md §7) |
| `connector_ref` | TEXT | Yes | `MOCK`: null · `INTERNAL`: `capability_id` (allowlist cố định trong code) · `EXTERNAL`: FK sang `ToolConnector.id` |
| `idempotency_required` | BOOLEAN | No | True cho mọi track `ACTION` |
| `reversible` | BOOLEAN | No | Tier 1 phải `true` |
| `is_active` | BOOLEAN | No | |

**8 use case → 5 hàng** (use case info #1–3 không tạo hàng): `get_invoices` (tier 0), `get_subscription` (tier 0), `get_account_status` (tier 0), `update_notification_email` (tier 1), `send_password_reset_link` (tier 1).

### 3.3. `ToolConnector` — **reserved cho v0.2, 0 hàng ở v0.1**

| Field | Kiểu | Nullable | Mô tả |
|---|---|---|---|
| `id` | UUID | No | PK |
| `tenant_id` | UUID | No | |
| `name` | TEXT | No | |
| `base_url` | TEXT | No | Chỉ áp dụng `connector_kind = EXTERNAL` |
| `auth_type` | ENUM(`API_KEY, BASIC_AUTH, BEARER_STATIC, OAUTH2_CLIENT_CREDENTIALS, OAUTH2_AUTHORIZATION_CODE`) | No | §7.4 |
| `secret_ref` | TEXT | No | Con trỏ tới secret đã mã hoá — **không bao giờ lưu giá trị thô** |
| `mapping_config` | JSON | No | Gộp ánh xạ tham số **và** kết quả. Bảng còn 0 dữ liệu tới v0.2 — chi tiết hoá sớm thành nhiều cột dễ sai hình dạng rồi phải sửa lại. Chatwoot dùng đúng cách này (`auth_config` jsonb). |
| `status` | ENUM(`ACTIVE, BROKEN, UNVERIFIED`) | No | Phát hiện hỏng chủ động thay vì lỗi im lặng từng request |
| `last_verified_at` | TIMESTAMP | Yes | |
| `last_error` | TEXT | Yes | |

### 3.4. `RouterExample` (few-shot / neo ngữ nghĩa — §5.1)

| Field | Kiểu | Nullable | Mô tả |
|---|---|---|---|
| `id` | UUID | No | PK |
| `bot_version_id` | UUID → BotVersion | No | |
| `tool_code` | TEXT → ToolDefinition.tool_code | No | Track `INFO` không cần bảng này — retrieval tự do (§5.2) |
| `example_text` | TEXT | No | |
| `source` | ENUM(`SEEDED, AGENT_CURATED`) | No | `SEEDED` cho tenant demo ở v0.1 (§10 cold-start) |
| `created_at` | TIMESTAMP | No | |

### 3.5. Policy nội dung — JSON, không phải bảng

`PolicyRule` **không còn là bảng riêng**; nó là field `BotVersion.policy_rules`.

**Lý do:** v0.1 dự kiến 0 quy tắc (SaaS demo chưa có chủ đề cấm). Chatwoot làm việc tương đương bằng field `guardrails` (jsonb) ngay trên `captain_assistants`, không tách bảng. §7.2 chỉ yêu cầu policy **tách khỏi tier** — không yêu cầu hình dạng lưu trữ.

Hình dạng mỗi phần tử:

```json
{ "rule_code": "no_refund_amount", "description": "Không nêu số tiền hoàn cụ thể",
  "scope_tool_code": null, "action": "BLOCK" }
```

`action` ∈ `BLOCK | FORCE_HANDOFF | REDACT`. **Khi nào tách thành bảng thật:** khi cần truy vấn/lọc theo `scope_tool_code`, hoặc khi tenant cần bật/tắt từng quy tắc độc lập với việc publish version. Xem §10.

### 3.6. `ConfidenceThreshold` (§6.7)

| Field | Kiểu | Nullable | Mô tả |
|---|---|---|---|
| `id` | UUID | No | PK |
| `bot_version_id` | UUID → BotVersion | No | |
| `signal_scope` | ENUM(`ROUTER, ANSWERABILITY, GROUNDING`) | No | |
| `threshold_value` | FLOAT | No | |
| `source` | ENUM(`DEFAULT_CONSERVATIVE, CALIBRATED`) | No | **v0.1: luôn `DEFAULT_CONSERVATIVE`** — chưa đủ dữ liệu gán nhãn |
| `calibrated_at` | TIMESTAMP | Yes | |
| `sample_size` | INT | Yes | |

Giữ là bảng (không gộp JSON như policy) vì `calibrated_at`/`sample_size` là bản ghi lịch sử hiệu chuẩn per-signal, sẽ được truy vấn khi đánh giá chất lượng calibration.

---

## 4. Runtime plane — xử lý trong lượt

### 4.1. `Turn`

Một chu kỳ *tin nhắn vào → xử lý → trả lời*. Chứa phần state machine trong-lượt của §4.3 (bỏ `IDLE`/`HUMAN_OWNED` — đó là trạng thái *cấp conversation*, đã có sẵn ở `ConversationStatus` của conversation-service).

| Field | Kiểu | Nullable | Mô tả |
|---|---|---|---|
| `id` | UUID | No | PK |
| `conversation_id` | UUID (external) | No | |
| `contact_id` | UUID (external) | No | Denormalized |
| `tenant_id` | UUID | No | |
| `bot_version_id` | UUID → BotVersion | No | Ghim tại thời điểm xử lý |
| `visibility_mode` | ENUM(`SHADOW, LIVE`) | No | **Bản ghi** lượt này thực tế chạy chế độ nào (`rollout_stage` là *chính sách*). Bắt buộc denormalize xuống đây: khi phân tích trace về sau, không biết lượt đó có lộ ra end-user không thì mọi outcome đều bị diễn giải sai. |
| `inbound_message_id` | TEXT (external) | No | |
| `outbound_message_id` | TEXT (external) | Yes | Message bot **sinh ra** — không nhất thiết đã gửi cho khách. Ở `SHADOW` nó trỏ tới message `Direction=INTERNAL`. |
| `status` | ENUM(`PROCESSING, AWAITING_INFO, AWAITING_CONFIRM, EXECUTING, DONE, HANDOFF_PENDING`) | No | **Suy ra** từ trạng thái các Task — xem quy tắc bên dưới |
| `coverage_status` | ENUM(`COMPLETE, PARTIAL`) | No | Coverage check (§5.4) |
| `uncovered_spans` | JSON | Yes | |
| `sentiment` | FLOAT | Yes | |
| `urgency` | ENUM(`LOW, MEDIUM, HIGH`) | Yes | |
| `started_at` | TIMESTAMP | No | |
| `ended_at` | TIMESTAMP | Yes | |

**Quy tắc tổng hợp `status`** (một hướng suy ra, không đồng bộ hai chiều thủ công):
- Còn Task `RUNNING` → `EXECUTING`
- Không còn `RUNNING`, có `NEEDS_INFO` → `AWAITING_INFO`
- Không còn `RUNNING`, có `NEEDS_CONFIRM` → `AWAITING_CONFIRM` (dormant ở v0.1)
- Có `ESCALATED`/`FAILED`, không còn task mở → `HANDOFF_PENDING`
- Mọi Task `DONE`/`CANCELLED` → `DONE`

#### 4.1.1. Quy tắc hành vi riêng của `SHADOW` (không phải field, nhưng bắt buộc)

Ba quy tắc dưới đây nếu bỏ sót sẽ gây lỗi khó thấy:

1. **Không chuyển trạng thái conversation.** Ở `LIVE`, `Turn.status → HANDOFF_PENDING` kích hoạt gọi conversation-service chuyển `PENDING_AGENT`. Ở `SHADOW`, agent **vốn đã** sở hữu hội thoại — gọi chuyển trạng thái sẽ làm hỏng inbox của họ. Phải chặn.
2. **Điều kiện kích hoạt bot đảo ngược.** Ở `LIVE` bot chạy trên conversation `BOT_HANDLED`. Ở `SHADOW` hội thoại nằm ở `AGENT_HANDLED` — bot vẫn phải chạy, ngược với logic thường.
3. **Track ACTION dừng ở đề xuất.** Chạy đủ gate + validate tham số (phần rủi ro thật), nhưng **không gọi tool, không ghi `ActionAudit`**. Task kết thúc `DONE` với `result` chứa lời gọi được đề xuất.

**Giới hạn đã biết của shadow mode** (không phải thiếu sót — cần test bằng cách khác):
- **Không test được task sống xuyên lượt** (§5.5, Case 11). Bot đề xuất "email mới của bạn là gì?" nhưng câu đó không được gửi → không bao giờ có câu trả lời quay lại. Toàn bộ nhánh `NEEDS_INFO → user trả lời → nối lại` không chạy.
- **Không test được đường thực thi action** (idempotency, audit, reversal) — chỉ test được router chọn đúng tool + trích đúng tham số.

### 4.2. `Task`

Vòng đời đầy đủ theo §5.5 — implement nguyên trạng, dù v0.1 chỉ đi qua một phần nhánh.

| Field | Kiểu | Nullable | Mô tả |
|---|---|---|---|
| `id` | UUID | No | PK |
| `origin_turn_id` | UUID → Turn | No | Turn tạo ra task |
| `last_touched_turn_id` | UUID → Turn | No | Turn gần nhất chạm vào — cho phép task sống xuyên lượt (§5.5) |
| `conversation_id` | UUID (external) | No | Denormalized |
| `tenant_id` | UUID | No | |
| `bot_version_id` | UUID → BotVersion | No | |
| `track` | ENUM(`INFO, READ, ACTION`) | No | |
| `tool_code` | TEXT → ToolDefinition.tool_code | Yes | Null khi `track = INFO` |
| `tier` | INT (0–3) | Yes | Copy tại thời điểm chạy (immutable dù registry đổi sau) |
| `status` | ENUM(`DRAFT, READY, RUNNING, NEEDS_INFO, NEEDS_CONFIRM, BLOCKED_ON_DEP, DONE, FAILED, CANCELLED, ESCALATED`) | No | |
| `params` | JSON | No | Sau validate schema (§5.1) |
| `depends_on` | JSON (array task_id) | No, default `[]` | **Dormant ở v0.1** — scope loại DAG phụ thuộc; field tồn tại vì thuộc thiết kế lõi §5/§7.3 |
| `confidence_raw` | JSON | Yes | Tín hiệu thô: khoảng cách retrieval, đồng thuận ensemble, độ đầy đủ slot |
| `confidence_calibrated` | FLOAT | Yes | Null khi chưa có ngưỡng `CALIBRATED` |
| `result` | JSON | Yes | Dữ liệu đã render (template §6.5) |
| `needs_info_prompt` | TEXT | Yes | Câu hỏi lại khi `NEEDS_INFO` |
| `confirm_expires_at` | TIMESTAMP | Yes | **Dormant ở v0.1** — TTL Tier 2 |
| `created_at` / `updated_at` / `resolved_at` | TIMESTAMP | resolved_at Yes | |

**Không có bảng lịch sử chuyển trạng thái riêng** — mỗi lần đổi trạng thái ghi một `Trace` span (§7), không log trùng ở hai nơi.

---

## 5. Tri thức & Grounding

### 5.1. `KBDocument` — nguồn

Tách khỏi `KBChunk` (trước đây gộp một bảng). **Lý do bắt buộc tách:**

- Một policy doc sinh ra N chunk. Chính sách hết hiệu lực → nếu `effective_to` nằm trên chunk thì phải `UPDATE` N dòng; sót một dòng là **§6.3 bị vi phạm im lặng**, chunk cũ vẫn retrievable. Đúng kịch bản Case 10 mà tài liệu cảnh báo.
- `authority_level` (§6.3: "chính sách chính thức > tài liệu sản phẩm > FAQ") bản chất là thuộc tính của **nguồn**, không phải của một mẩu văn bản.
- Re-ingest tài liệu đã sửa cần xoá chunk cũ — không có FK cha-con thì không cascade được.
- Chatwoot dùng đúng mô hình này trong production: `captain_documents` → `captain_assistant_responses`.

| Field | Kiểu | Nullable | Mô tả |
|---|---|---|---|
| `id` | UUID | No | PK |
| `tenant_id` | UUID | No | |
| `title` | TEXT | No | |
| `source_ref` | TEXT | Yes | Trỏ tài liệu gốc (vd qua `storage-service`) |
| `visibility` | ENUM(`PUBLIC, INTERNAL, AGENT_ONLY`) | No | ACL lớp 1 (§6.1) — chỉ `PUBLIC` lộ ra end-user |
| `owner_id` | UUID | Yes | ACL lớp 2 (§6.1 "sở hữu bản ghi"). **v0.1 luôn null** — cả 3 use case info đều tenant-level public. Cột nullable gần như miễn phí và §6.1 gọi tên tường minh. |
| `authority_level` | ENUM(`OFFICIAL_POLICY, PRODUCT_DOC, FAQ, AGENT_TRANSCRIPT, EXTERNAL_CONTRIBUTED`) | No | Thứ bậc thẩm quyền (§6.3) |
| `effective_from` | TIMESTAMP | No | |
| `effective_to` | TIMESTAMP | Yes | Null = còn hiệu lực |
| `status` | ENUM(`ACTIVE, ARCHIVED`) | No | |
| `ingested_from` | ENUM(`MANUAL, AGENT_ANSWER_PROMOTED, IMPORT`) | No | `AGENT_ANSWER_PROMOTED` = hiện vật flywheel (§9.2) |
| `created_at` / `updated_at` | TIMESTAMP | No | |

**Không gắn `bot_version_id`.** KB cập nhật liên tục theo thời gian thực, không đóng băng theo version như taxonomy/tool/policy. Bộ eval "tri thức" (§9.3) re-run khi KB đổi.

> **⚠️ Cập nhật 2026-08-26 — `KBDocument` không còn là bảng của ai-service.** Từ Epic 2 (`scope-v0.2.md §2`), nguồn tri thức thật là `KnowledgeContent` do **knowledge-service sở hữu**; ai-service không tạo bảng trùng (đúng nguyên tắc §0.1). Bảng ở trên vẫn giữ nguyên trong tài liệu vì nó mô tả đúng **hình dạng logic** mà mọi chunk phải mang theo, và vì 3 tài liệu demo (`seed_data/kb/*.md`) vẫn dùng đúng hình dạng đó. Ánh xạ giữa hai bên ở **§5.4**.
>
> Hệ quả với "quy tắc đồng bộ" ở §5.2: không còn transaction cha-con nào để dựa vào (không có bảng cha trong DB của ai-service). Thay bằng **xoá-rồi-nạp-lại theo `document_id`** mỗi lần nhận event — xem §5.4.

### 5.2. `KBChunk` — đơn vị truy xuất

| Field | Kiểu | Nullable | Mô tả |
|---|---|---|---|
| `id` | UUID | No | PK |
| `document_id` | UUID → KBDocument | No | |
| `tenant_id` | UUID | No | Denormalized — tenant isolation phải cứng ngay tại tầng index |
| `chunk_index` | INT | No | Thứ tự trong tài liệu |
| `content` | TEXT | No | |
| `embedding_ref` | TEXT (opaque) | Yes | **Chưa chọn vector store** — placeholder |
| `visibility` | ENUM(...) | No | **Denormalize từ document** — xem quy tắc bên dưới |
| `owner_id` | UUID | Yes | Denormalize từ document |
| `effective_from` / `effective_to` | TIMESTAMP | effective_to Yes | Denormalize từ document |
| `authority_level` | ENUM(`OFFICIAL_POLICY, PRODUCT_DOC, FAQ, AGENT_TRANSCRIPT, EXTERNAL_CONTRIBUTED`) | No | Denormalize từ document — **thiếu ở bản đầu §5.2, bổ sung khi nối `app/pipeline/retrieval.py` (build-plan task 2.9, 2026-08-18)**: `api-contract-v0.1.md §4.4`/`§4.4b` (`RetrievedChunk`/`SafeChunk`) đều bắt buộc field này trên từng chunk cho §6.3 (thứ bậc thẩm quyền) — retrieval không join ngược về `KBDocument` được, nên phải denormalize giống 4 field kia |
| `created_at` | TIMESTAMP | No | |
| `fin_enabled` | BOOLEAN | No (default `false`) | **Thêm 2026-08-21 (B0.5).** Nội dung này có được dùng để trả lời **khách hàng** không. Denormalize từ `KnowledgeContent.finEnabled`, cùng lý do với `visibility`: cờ kênh phải nằm trên chính chunk thì pre-filter tại tầng index mới hoạt động (`qdrant.py`/`opensearch.py::search(channel=...)`) |
| `copilot_enabled` | BOOLEAN | No (default `false`) | **Thêm 2026-08-21 (B0.5).** Nội dung này có được dùng để gợi ý cho **agent** không. Trước B0.5, field này tồn tại ở knowledge-service nhưng **không có mặt ở chunk payload** — hệ quả: bật riêng Copilot (tắt Fin) thì nội dung không bao giờ được index, một lỗi im lặng hoàn toàn |

**Vì sao mặc định `false` chứ không `true`:** chỉ áp dụng cho caller cũ chưa truyền cờ. Hai caller thật (`ingestion/seed.py::seed_document`, `ingestion/knowledge_sync.py`) đều truyền tường minh. Mặc định "không index cho kênh nào" là hướng an toàn — sót nội dung thì thấy ngay khi bot không trả lời được, còn lộ nội dung sang kênh sai thì im lặng.

**Ràng buộc chéo service cần nhớ khi sửa:** `_chunk_payload()` (`ingestion/seed.py`) là điểm mà mọi thay đổi field ở `KnowledgeContentService::updateContent()`'s `touchesIndex` (knowledge-service, Java) phải đối chiếu lại — field nào chunk payload **không** mang thì sửa field đó bên knowledge-service không cần đồng bộ lại chỉ mục. Hai bên lệch nhau là lỗi im lặng: hoặc index cũ không được cập nhật, hoặc re-index thừa mỗi lần sửa tiêu đề.

**Quy tắc đồng bộ (quan trọng):** `KBDocument` là **nguồn sự thật** cho ACL + hiệu lực thời gian. `KBChunk` giữ **bản sao** của 4 field đó vì §6.1 đòi **pre-filter tại tầng index** (không phải post-filter) — vector store lọc theo metadata của chunk, không join được sang bảng cha. Mọi thay đổi ACL/hiệu lực trên document **phải cập nhật toàn bộ chunk con trong cùng một transaction**. Đây là đánh đổi có ý thức: chấp nhận denormalize để giữ được yêu cầu pre-filter.

### 5.3. `Citation`

| Field | Kiểu | Nullable | Mô tả |
|---|---|---|---|
| `id` | UUID | No | PK |
| `task_id` | UUID → Task | No | Chỉ áp dụng `track = INFO` |
| `chunk_id` | UUID → KBChunk | No | |
| `quoted_span` | TEXT | No | Cho phép check tất định "ID có thật không" (§6.4 Tầng A) |
| `rerank_score` | FLOAT | Yes | |
| `verifier_verdict` | ENUM(`SUPPORTED, UNSUPPORTED, CONFLICTING, NOT_CHECKED`) | No | `CONFLICTING` nuôi `source_conflict_rate` (§6.3, §11) |
| `created_at` | TIMESTAMP | No | |

> **Trạng thái thật:** bảng `Citation` như mô tả ở trên **chưa tồn tại** (chưa có persistence quan hệ). Dữ liệu trích dẫn hiện được ghi dưới dạng `CitationRecord` trong MongoDB — hình dạng khác, mục đích khác (phục vụ analytics Knowledge Hub, không phải truy vết một Task). Xem **§7.3**.

### 5.4. Ánh xạ knowledge-service → KB của ai-service

**Thêm 2026-08-26**, ghi lại thiết kế đã chạy từ Epic 2 (`knowledge-epic2-ai-sync-plan-v0.1.md`). Đây là chỗ duy nhất mô tả cách hai hệ thống khớp id với nhau — không lặp lại ở `api-contract-v0.1.md` (file đó mô tả *lời gọi*, file này mô tả *định danh*).

**Nguyên tắc: không thêm DB quan hệ nào ở ai-service.** Mọi định danh sinh **tất định** bằng `uuid5` từ dữ liệu bên kia, nên xử lý lại cùng một event nhiều lần cho ra đúng cùng bộ id — idempotent mà không cần bảng trạng thái "đã index chưa".

| Khái niệm | Công thức | Ở đâu |
|---|---|---|
| Namespace | `uuid5(NAMESPACE_URL, "nexushub-ai-service:flowdesk-demo")` | `ingestion/seed.py::_NAMESPACE` |
| `document_id` từ nội dung Knowledge Hub | `uuid5(NS, "knowledge-content:{content_id}")` | `content_document_id()` |
| `document_id` từ file demo | `uuid5(NS, "document:{filename}")` | `_document_id()` |
| `chunk_id` | `uuid5(NS, "chunk:{document_id}:{chunk_index}")` | `chunk_id()` |

**Hệ quả bắt buộc biết — hash một chiều.** Không suy ngược được `content_id` từ `document_id`. Bất kỳ tính năng nào cần map ngược (vd Epic 4 hiển thị tiêu đề tài liệu trong bảng thống kê) phải **liệt kê toàn bộ content của tenant rồi băm lại từng cái** để dựng bảng tra. Chấp nhận được ở quy mô hiện tại; sẽ phải xem lại nếu một tenant có hàng nghìn bài.

**Quy tắc ghi index: xoá-rồi-nạp-lại, không phải upsert thuần.**

| Sự kiện | Hành vi |
|---|---|
| `PUBLISHED`, có ít nhất 1 kênh bật | Xoá mọi chunk theo `document_id` ở **cả Qdrant lẫn OpenSearch**, rồi nạp lại từ đầu |
| `PUBLISHED`, cả 2 kênh đều tắt | Chỉ xoá |
| `ARCHIVED` / `DELETED` | Chỉ xoá |

**Vì sao không upsert:** nếu bản publish mới có **ít đoạn hơn** bản trước (nội dung bị rút ngắn), upsert thuần để sót chunk thừa của bản cũ — vẫn retrievable, vẫn được trích dẫn, và không có tín hiệu nào báo. Đây đúng là lớp bug mà §5.1 đã cảnh báo ("re-ingest tài liệu đã sửa cần xoá chunk cũ"), chỉ khác là không có FK để cascade nên phải xoá tường minh. Bước xoá luôn chạy **trước**, kể cả khi tài liệu chưa từng được index (no-op, không lỗi).

**Timezone:** knowledge-service (Java `LocalDateTime`) serialize **không kèm timezone**, khác frontmatter markdown (luôn có hậu tố `Z`). `knowledge_sync.py::_parse_java_ts()` gán UTC tường minh. Trộn chuỗi ISO naive/aware trong `DatetimeRange` filter của Qdrant là nguồn lỗi so sánh im lặng — không phải suy diễn, cố ý parse tách riêng.

---

## 6. Hành động

### 6.1. `ActionAudit`

Log **quyết định thực thi** của ai-service (tier gate, authz, idempotency) — khác log nghiệp vụ của hệ thống đích.

| Field | Kiểu | Nullable | Mô tả |
|---|---|---|---|
| `id` | UUID | No | PK |
| `task_id` | UUID → Task | No | |
| `tenant_id` | UUID | No | |
| `tool_code` | TEXT | No | |
| `tier` | INT | No | |
| `contact_id` | UUID (external) | No | Actor — end-user yêu cầu hành động |
| `idempotency_key` | TEXT | No | Bắt buộc mọi hành động (§7.1) |
| `request_params` | JSON | No | PII redact trước khi ghi (§G) |
| `result_status` | ENUM(`SUCCESS, DENIED_AUTHZ, DENIED_POLICY, FAILED_TOOL, REVERSED`) | No | **Tách `DENIED_*` khỏi `FAILED_TOOL`** — với một audit log bảo mật, "bị từ chối quyền" và "tool lỗi mạng" là hai sự kiện khác hẳn nhau, gộp chung thành `FAILED` là mất thông tin |
| `result_summary` | TEXT | Yes | |
| `executed_at` | TIMESTAMP | No | |
| `reversed_at` | TIMESTAMP | Yes | |
| `reversal_reason` | TEXT | Yes | |

**Ở `SHADOW` không ghi hàng nào** — không có gì được thực thi (§4.1.1 quy tắc 3).

---

## 7. Observability

### 7.1. `Trace`

| Field | Kiểu | Nullable | Mô tả |
|---|---|---|---|
| `id` | UUID | No | PK |
| `turn_id` | UUID → Turn | No | |
| `task_id` | UUID → Task | Yes | Null cho span cấp turn |
| `tenant_id` | UUID | No | |
| `bot_version_id` | UUID → BotVersion | No | |
| `span_type` | ENUM(`GUARDRAIL_PRE, ROUTER, COVERAGE_CHECK, RETRIEVAL, RERANK, GUARDRAIL_MID, GENERATE, ANSWERABILITY, VERIFY_A, VERIFY_B, POLICY_CHECK, ASSEMBLER, TOOL_CALL, RENDER`) | No | **Thêm `GUARDRAIL_PRE`/`GUARDRAIL_MID`** — §G checklist đòi ba lớp guardrail (pre/mid/post) nhưng enum cũ chỉ phủ post (`VERIFY_A/B`). Case 9 (injection từ nội dung retrieve) không ghi trace được nếu thiếu `GUARDRAIL_MID`. **Thêm `GENERATE` (2026-08-09)** — bước LLM sinh `draft_sentences` (nguồn của `Citation.quoted_span`) trước đó không có span riêng, dù là bước tốn token nhiều nhất trong cả lượt. |
| `input_summary` | JSON | Yes | Cap kích thước |
| `output_summary` | JSON | Yes | |
| `confidence_signals` | JSON | Yes | |
| `model_used` | TEXT | Yes | |
| `input_tokens` | INT | Yes | **Mới** — xem lý do bên dưới |
| `output_tokens` | INT | Yes | **Mới** |
| `cost_estimate` | FLOAT | Yes | **Mới** — chốt tại thời điểm gọi, vì đơn giá có thể đổi về sau |
| `latency_ms` | INT | No | |
| `started_at` | TIMESTAMP | No | |

**Vì sao bắt buộc có token/cost:** §11 Metrics nhóm Vận hành yêu cầu `cost/tenant`, và §4.2 đặt "trần chi phí theo tenant; vượt → hạ cấp model". Với 10–20 lời gọi model mỗi lượt (§4.2), không có token count thì **không tính được cả hai**, và cũng không ước lượng lại được về sau.

### 7.2. Lưu trữ & retention — khuyến nghị (chưa chốt vì chưa chọn công nghệ)

`Trace` là đường ghi đặc thù, khác hẳn các bảng còn lại: **~13 span mỗi lượt**, append-only, không update, ba field JSON tự do, và §G đòi "chính sách retention cho trace".

Khuyến nghị: để `Trace` ở **MongoDB** (đã có sẵn trong hạ tầng NexusHub — `message-service` dùng), với TTL index cho retention; các bảng còn lại ở store quan hệ. Lý do: khối lượng lớn, schema linh hoạt, truy vấn chủ yếu theo `turn_id`/thời gian chứ không join phức tạp.

**Đây là chỗ thiết kế vượt xa tham chiếu** — Chatwoot không có bảng trace nào cả, nên không có tiền lệ để mượn. Quyết định cuối cùng chờ bước chọn công nghệ.

> **✅ Đã chốt và đang chạy (2026-08-18, mở rộng 2026-08-20).** MongoDB Atlas, database `ai_service_trace_db` (biến `MONGO_URI_AI_SERVICE`), dùng lại chính user Atlas của `MONGO_URI_MESSAGE`. Hiện có **3 collection**: `traces` (§7.1) + `handoffs`/`citations` (§7.3). **TTL index cho retention vẫn chưa tạo** — §G đòi "chính sách retention cho trace" và hiện chưa có; ghi nhận là nợ, không phải đã xong.
>
> **Vế còn lại vẫn chưa chốt:** store quan hệ cho `Turn`/`Task`/`Citation`/`BotVersion`/`ToolDefinition`/`ActionAudit`/`FeedbackSignal`. Đó là "quyết định 4.0" đã hoãn có chủ đích ở `phase4-orchestrator-plan-v0.1.md §1` (hướng b) và đến nay vẫn treo. Chừng nào chưa chốt, mọi entity ở §3/§4/§6/§8 chỉ là hình dạng Pydantic trong bộ nhớ, không phải hàng trong DB.

**Handoff không có bảng riêng** *(hết hiệu lực 2026-08-20 — xem §7.3)*. Thiết kế gốc: gói bàn giao (§8.3) **suy ra** từ `Task` + `Trace` tại thời điểm `HANDOFF_PENDING`, đóng gói thành message `Direction=INTERNAL` gửi qua `message-service`. Việc gửi message vẫn đúng y nguyên; nhưng Epic 3 cần đọc lại các lượt handoff **sau đó, theo lô, offline**, và suy ra từ `Trace` thì vừa đắt vừa phụ thuộc retention của trace — nên có thêm một bản ghi nghiệp vụ riêng.

### 7.3. `HandoffRecord` + `CitationRecord` — MongoDB, append-only

**Thêm 2026-08-20 (Epic 3/4, `knowledge-epic34-ai-persistence-plan-v0.1.md §2`).** Hai collection này **không phải** persistence đầy đủ cho `Turn`/`Task` (đó vẫn là việc đang treo, xem §7.2) — chỉ là hai đường ghi tối thiểu, mỗi lần một dòng, dùng chung MongoDB đã kết nối sẵn cho Trace. Nguyên tắc áp dụng: không thêm hạ tầng mới cho một nhu cầu nhỏ.

**Vì sao tách khỏi `traces` dù cùng một database:** Trace là dữ liệu **quan sát** (có retention, có thể xoá, hình dạng tự do); hai collection này là dữ liệu **nghiệp vụ** của Knowledge Hub (job đọc lại để ra quyết định tạo nội dung). Trộn chung nghĩa là chính sách retention của trace sẽ âm thầm xoá mất đầu vào của flywheel.

#### `HandoffRecord` — collection `handoffs`

| Field | Kiểu | Nullable | Mô tả |
|---|---|---|---|
| `id` | UUID | No | PK |
| `turn_id` | UUID | No | Lượt đã escalate |
| `conversation_id` | TEXT (external) | No | Để job tra ngược tin nhắn agent trả lời sau đó |
| `tenant_id` | UUID | No | |
| `query` | TEXT | No | Nguyên văn câu khách hỏi (`turn_raw_text`) |
| `reason` | TEXT | No | Lý do cạn thang leo — vd `unanswerable`, `no_chunks_retrieved`, `tier_a_failed`, `all_tasks_escalated`, `unexpected_error` |
| `handoff_message_id` | TEXT | Yes | Id của message `INTERNAL` vừa gửi |
| `created_at` | TIMESTAMP | No | |
| `processed` | BOOLEAN | No (default `false`) | Job Gap Detection đánh dấu `true` sau khi xử lý, **dù có sinh gợi ý hay không** — tránh xử lý lại cùng một handoff mỗi lần chạy |

**Điểm ghi duy nhất:** `orchestrator.py::_handoff()`. Mọi nhánh escalate đều đi qua đó, nên không có đường nào bàn giao mà không để lại dấu.

#### `CitationRecord` — collection `citations`

| Field | Kiểu | Nullable | Mô tả |
|---|---|---|---|
| `id` | UUID | No | PK |
| `turn_id` / `task_id` | UUID | No | |
| `tenant_id` | UUID | No | |
| `query` | TEXT | No | |
| `chunk_id` / `document_id` | UUID | No | `document_id` là khoá gộp của truy vấn thống kê bên dưới |
| `verifier_verdict` | TEXT | No | `SUPPORTED` / `UNSUPPORTED` / `CONFLICTING` / `NOT_CHECKED` |
| `task_status` | TEXT | No | `DONE` / `ESCALATED` |
| `created_at` | TIMESTAMP | No | |

**Ghi một dòng cho mỗi cặp (chunk, verdict) thật sự đã verify — kể cả khi task cuối cùng ESCALATED.** Đây là điểm khác biệt quan trọng so với `Citation` ở §5.3: §5.3 ghi lại *trích dẫn trong câu trả lời đã gửi*, còn collection này ghi lại *tài liệu nào đã được dùng thử và kết quả kiểm chứng ra sao*. Epic 4 cần đúng vế thứ hai — một tài liệu liên tục bị `UNSUPPORTED` là tín hiệu nội dung có vấn đề, và tín hiệu đó chỉ xuất hiện ở các lượt **không** trả lời được.

**Truy vấn phục vụ Epic 4:** gộp theo `document_id`, đếm theo verdict, tính trực tiếp lúc gọi bằng aggregation pipeline — không cache, không đồng bộ ngược sang knowledge-service. Hợp đồng HTTP: `api-contract-v0.1.md §2.2.2`.

**Chưa có index nào được tạo tường minh** cho cả 2 collection. Truy vấn hiện dùng: `{tenant_id, processed}` (handoffs), `{tenant_id}` (citations aggregate), `{id}` (mark processed). Ở khối lượng demo thì không sao; cần index trước khi có traffic thật.

---

## 8. Thu tín hiệu (kéo vào v0.1 vì shadow mode)

### 8.1. `FeedbackSignal`

**Vì sao không còn hoãn được:** toàn bộ mục đích của shadow mode là sinh nhãn ("mỗi lần agent sửa/bỏ gợi ý là một nhãn" — §10). Không có chỗ chứa nhãn thì shadow mode vô nghĩa. Đây cũng là nguyên liệu cho §6.7 (cần 300–500 lượt gán nhãn để hiệu chuẩn) và là "dữ liệu vàng" của §F.

| Field | Kiểu | Nullable | Mô tả |
|---|---|---|---|
| `id` | UUID | No | PK |
| `turn_id` | UUID → Turn | No | |
| `tenant_id` | UUID | No | |
| `signal_type` | ENUM(`SHADOW_AGENT_OUTCOME, THUMBS, CSAT, IMPLICIT_REASK`) | No | **v0.1 chỉ dùng `SHADOW_AGENT_OUTCOME`**; ba giá trị kia dormant — có sẵn để §F mở rộng mà không cần bảng mới |
| `agent_action` | ENUM(`ACCEPTED_AS_IS, EDITED, REJECTED, IGNORED`) | Yes | Chỉ có nghĩa với `SHADOW_AGENT_OUTCOME` |
| `agent_final_text` | TEXT | Yes | Câu agent thật sự gửi — **"lời giải vàng"** của §F |
| `agent_id` | TEXT (external) | Yes | |
| `derived_automatically` | BOOLEAN | No | Xem quy tắc suy ra bên dưới |
| `created_at` | TIMESTAMP | No | |

**Suy ra tự động, không bắt agent bấm nút:** so message `INTERNAL` (gợi ý của bot) với message `OUTBOUND` mà agent gửi sau đó trong cùng conversation — giống hệt → `ACCEPTED_AS_IS`, gần giống → `EDITED`, khác hẳn → `REJECTED`, không có gì trong cửa sổ thời gian → `IGNORED`.

> Đối chiếu: Chatwoot có đúng **một boolean** `captain_assistant_responses.edited` cho việc này — bản nghèo nàn của cùng ý tưởng. Giữ `agent_final_text` là điểm khác biệt quan trọng nhất, vì đó mới là thứ dùng được cho flywheel.

---

## 9. Ánh xạ ngược 8 use case → entity (traceability)

| # | Use case | track/tier | `tool_code` | Entity chạm tới |
|---|---|---|---|---|
| 1 | Hỏi giá gói / so sánh gói | INFO | — | KBDocument, KBChunk, Citation, Trace |
| 2 | Hướng dẫn dùng tính năng | INFO | — | KBDocument, KBChunk, Citation, Trace |
| 3 | Hỏi chính sách chung | INFO | — | + kiểm `authority_level`/`effective_to` |
| 4 | Tra hoá đơn | READ / 0 | `get_invoices` | ToolDefinition, Task, Trace |
| 5 | Tra gói + ngày gia hạn | READ / 0 | `get_subscription` | ToolDefinition, Task, Trace |
| 6 | Tra trạng thái tài khoản | READ / 0 | `get_account_status` | ToolDefinition, Task, Trace |
| 7 | Đổi email nhận thông báo | ACTION / 1 | `update_notification_email` | + ActionAudit |
| 8 | Gửi lại link reset mật khẩu | ACTION / 1 | `send_password_reset_link` | + ActionAudit |
| — | *Mọi use case ở `rollout_stage = SHADOW`* | — | — | + FeedbackSignal |

Mọi entity đều được ít nhất một use case chạm tới; không có bảng "để phòng xa" ngoài các mục reserved/dormant đã đánh dấu tường minh.

---

## 10. Lộ trình — cái gì hoãn, vì sao, khi nào

### 10.1. Dormant trong v0.1 (đã có chỗ trong schema, chưa sinh dữ liệu)

| Mục | Ở đâu | Kích hoạt khi |
|---|---|---|
| `BotVersion.status`: `EVAL_PENDING/EVAL_FAILED/CANARY/ARCHIVED` | §3.1 | Có eval gate + canary (v0.2) |
| `BotVersion.parent_version_id` | §3.1 | Có rollback/diff (v0.2) |
| `Task.depends_on` | §4.2 | Bật DAG phụ thuộc (v0.2) |
| `Task.confirm_expires_at`, `status: NEEDS_CONFIRM` | §4.2 | Bật Tier 2 (v0.2) |
| `KBDocument.owner_id` | §5.1 | Index dữ liệu thuộc sở hữu end-user |
| `FeedbackSignal.signal_type`: `THUMBS/CSAT/IMPLICIT_REASK` | §8.1 | Mở rộng thu tín hiệu (§F) |
| `ToolDefinition.connector_kind`: `INTERNAL/EXTERNAL` | §3.2 | v0.2 — bật connector thật |

### 10.2. Reserved (bảng có, 0 hàng)

| Mục | Kích hoạt khi |
|---|---|
| `ToolConnector` (§3.3) | v0.2 — gọi API thật của tenant hoặc capability nội bộ |

### 10.3. Chưa thiết kế — có lộ trình

| Mục | Vì sao hoãn | Dự kiến |
|---|---|---|
| `RootCauseLabel` (phân loại nguyên nhân gốc, oracle test §9.2) | Thuộc vòng ngoài; cần có `FeedbackSignal` chạy thật trước | v0.2 |
| `EvalCase` / `EvalRun` / `EvalResult` (§9.3: bộ năng lực/tri thức/bảo mật) | Cần golden set, mà golden set đến từ shadow mode ở v0.1 | v0.2 — **là điều kiện tiên quyết của `BotVersion.status` dormant** |
| Memory / summary layer (§6.6) | v0.1 dựng buffer trực tiếp từ `message-service` mỗi lần cần | v0.2+ (§13 còn là câu hỏi mở) |
| **KB ingestion lifecycle** — `sync_status`, `last_synced_at`, chunking/reindex | ~~§13 liệt kê "chunking & ingestion" là câu hỏi mở. v0.1 KB nạp thủ công cho 1 tenant demo.~~ **Đã làm một phần (2026-08-20, Epic 2 — xem §5.4):** vòng đời publish/archive/delete chạy qua RabbitMQ, xoá-rồi-nạp-lại, idempotent bằng id tất định. **Còn thiếu đúng phần Chatwoot đã học:** không có `sync_status`/`last_synced_at` — nếu một event thất bại, nó vào DLQ và **không nơi nào trong ai-service biết tài liệu đó đang lệch chỉ mục**. Công cụ chữa cháy duy nhất là `knowledge-resync` chạy tay | Trạng thái sync: chưa xếp lịch |
| Trạng thái duyệt cho KB (`review_status`) | Cần khi `AGENT_ANSWER_PROMOTED` chạy thật (§9.1 "duyệt một-cú-bấm") | v0.2 cùng flywheel |
| Tách `policy_rules` JSON → bảng thật | Khi cần lọc theo `scope_tool_code` hoặc bật/tắt độc lập version | Khi có tenant thật đặt yêu cầu tuân thủ |
| Nhiều bot / một tenant | *Ghi nhận từ Chatwoot: `captain_inboxes` cho phép nhiều assistant, mỗi cái gắn inbox riêng.* Thiết kế hiện tại giả định 1 bot/tenant — khớp §1 và scope v0.1 (1 kênh) | Chưa xếp lịch |

---

*Bước tiếp theo (bước 3): thiết kế hợp đồng API giữa các module nội bộ ai-service (Orchestrator ↔ Router ↔ Retrieval ↔ Verifier ↔ Assembler) và giữa ai-service ↔ 4 service ngoài (contact/conversation/message/channel) — request/response cụ thể, dựa trên đúng các entity vừa chốt ở đây.*
