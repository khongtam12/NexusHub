# API Contract v0.1 — Hợp đồng nội bộ & liên service (bước 3)

> Tài liệu con của [design-criteria.md](../reference/design-criteria.md) + [scope-v0.1.md](./scope-v0.1.md) + [schema-v0.1.md](./schema-v0.1.md). Đây là bước 3 (= `Milestone.md` mục 1a): request/response cụ thể giữa các module nội bộ ai-service, và giữa ai-service ↔ 4 service ngoài. Không thiết kế lại entity — mọi field ở đây **phải** trỏ về field đã chốt ở `schema-v0.1.md`; nếu một lời gọi cần dữ liệu không có entity nào chứa, đó là lỗi ở bước 2, không phải việc tự bịa thêm ở bước 3.

---

## 0. Nguyên tắc & quy ước

1. **1b đã chốt ở mức "Python, một service duy nhất"** (chi tiết framework/DB để bước 1b xử lý). Hệ quả trực tiếp cho tài liệu này: **hợp đồng nội bộ** (Orchestrator ↔ Router ↔ Retrieval ↔ Verifier ↔ Assembler ↔ Action ↔ Policy ↔ Memory) là **ranh giới hàm/class trong cùng process** — mô tả bằng input/output object (kiểu Pydantic), **không phải** network API. Nếu sau này một module tách thành service riêng (vd Retrieval để scale embedding), đúng shape input/output ở đây vẫn tái dùng được cho HTTP/gRPC — chỉ đổi phương tiện truyền, không đổi hợp đồng.
2. **Hợp đồng ra ngoài** là network thật — đã khảo sát mã nguồn thật của 4 service, không đoán. Điểm quan trọng nhất rút ra từ khảo sát: **không service Java/Go nào trong 4 service này validate JWT hay tenant ở tầng nhận request** (không `SecurityConfig` nào ở contact/channel/conversation-service, message-service không có middleware auth). `api-gateway` cũng không có route nào cho `contact-service`. Quy ước thực tế hiện có giữa các service Java là **gọi thẳng vào `host:port` nội bộ của nhau** qua property kiểu `xxx.service.base-url` — ai-service theo đúng quy ước này, không qua gateway.
3. **Vì không có tầng xác thực service-to-service, ai-service tự chịu trách nhiệm không trộn tenant.** Cụ thể nhất: `GET /api/v1/contacts/{id}` không lọc theo tenant (any UUID hợp lệ trả về bất kỳ contact nào) — ai-service **bắt buộc** đối chiếu `tenantId` trong response khớp tenant đang xử lý trước khi dùng, không tin endpoint tự lọc hộ.
4. **Định dạng mỗi hợp đồng dưới đây cố định 6 trường**: Hướng · Trigger · Request · Response · Lỗi/giới hạn · Entity chạm (trỏ `schema-v0.1.md`). Hợp đồng nào dựa trên API **chưa tồn tại** được đánh dấu **[GAP]** tường minh — không âm thầm giả định nó đã có.
5. Ba mức "chưa dùng" kế thừa nguyên xi từ `schema-v0.1.md §0.5` (Dormant/Reserved/Hoãn) — dùng lại, không định nghĩa lại.

---

## 1. Sơ đồ tổng quan một lượt (nội bộ + ra ngoài)

```mermaid
sequenceDiagram
    participant MS as message-service (Go)
    participant Redis as Redis (conversation:last-message-topic)
    participant AI as ai-service (Orchestrator)
    participant CS as contact-service
    participant CVS as conversation-service
    participant CHS as channel-service

    MS->>Redis: publish MessageCreateEvent (MỌI senderType)
    Redis-->>AI: §2.1 subscribe
    AI->>AI: lọc senderType != CUSTOMER → drop
    AI->>CVS: §3.2 GET /conversations/{id}
    CVS-->>AI: contactId, status, channelType
    AI->>CS: §3.1 GET /contacts/{contactId}
    CS-->>AI: tenantId, contact info
    AI->>AI: §4 nội bộ: Guardrail→Router→Coverage→(per task) Retrieval/Read/Action→Verify→Policy→Assembler→Render
    alt track = ACTION và visibility_mode = LIVE
        AI->>CHS: §3.4 (dormant v0.1)
    end
    AI->>MS: §3.5 POST /messages (BOT, direction theo visibility_mode)
    MS-->>Redis: publish MessageCreateEvent (senderType=BOT) — AI phải tự lọc, xem §2.1
    opt cạn thang leo, visibility_mode = LIVE
        AI->>CVS: §3.3 [GAP] chuyển status → PENDING_AGENT
    end
```

**Đọc sơ đồ:** nhánh nội bộ (`AI->>AI`) là hợp đồng module Python thuần, xem §4. Mọi mũi tên khác là network thật, xem §3.

---

## 2. Hợp đồng inbound (trigger)

### 2.1. Redis subscribe — `conversation:last-message-topic`

| Trường | Giá trị |
|---|---|
| Hướng | message-service (Go) → ai-service (subscriber mới, thêm cạnh `RedisMessageSubscriber` của conversation-service, không thay nó) |
| Trigger | Mọi lần `POST /api/v1/messages` thành công ở message-service — **không lọc theo `senderType`, bắn cho CUSTOMER/AGENT/BOT/SYSTEM như nhau** (`message_service.go` xác nhận không có guard) |
| Payload thật (đã xác nhận từ `internal/dto/message_event.go`) | `{ "conversationId": string, "content": string, "senderType": string, "sentAt": ISO8601, "reply"?: {...} }` |
| Entity chạm | Khởi tạo `Turn` (schema §4.1) |

**Hai quy tắc bắt buộc, không tuỳ chọn:**

1. **Lọc `senderType == "CUSTOMER"` trước khi làm gì khác.** Publish bắn vô điều kiện cho mọi loại sender — khi ai-service tự POST message trả lời (`senderType: BOT`, §3.5), event đó cũng quay lại đúng topic này. Không lọc = bot tự kích hoạt lại chính nó trên câu trả lời của nó. Đây không phải giả thuyết — đã xác nhận trực tiếp trong `message_service.go` rằng publish không có điều kiện theo `senderType`.
2. **Debounce/coalesce theo `conversationId`**, cửa sổ vài giây (§5.6 `design-criteria.md`) — nhiều tin liên tiếp thường là một ý bị gõ rời, không phải nhiều turn độc lập. Đây là hành vi xử lý, không phải field, nhưng bắt buộc phải có ở tầng subscriber.

**[GAP — chặn]: payload không có id của message vừa tạo.** `MessageCreateEvent` chỉ có `conversationId/content/senderType/sentAt/reply` — không có `id`/`messageId`. Nhưng `schema-v0.1.md §4.1` bắt buộc `Turn.inbound_message_id` (No, not nullable). Hai lựa chọn, không cái nào tự ai-service quyết được một mình:
- (a) Xin bổ sung field `id` vào `MessageCreateEvent` ở message-service (sửa nhỏ, 1 dòng ở publisher) — khuyến nghị, vì đây là cách sạch nhất.
- (b) Workaround không sửa message-service: sau khi nhận event, gọi `GET /api/v1/messages/conversation/{conversationId}?limit=1` (§3.6) lấy message mới nhất, đối chiếu `content`/`sentAt` để suy ra id — **không chắc chắn 100%** nếu có hai tin đến cùng lúc (race), chỉ nên dùng tạm.

### 2.2. Không có inbound HTTP nào khác ở v0.1

Không có webhook, không có endpoint quản trị (CRUD `BotVersion`/`ToolDefinition`/`KBDocument`) lộ ra ngoài. Khớp `Milestone.md` mục 2: dữ liệu demo (KB, tool mock, few-shot, ngưỡng) được nạp bằng seed trực tiếp vào DB của ai-service, không qua API. Nếu sau này cần màn hình cấu hình cho tenant, đó là hợp đồng mới ở v0.2 — không thiết kế trước khi có nhu cầu thật (đúng tinh thần §3.3/§3.5 `schema-v0.1.md`).

---

## 3. Hợp đồng ra ngoài (network thật)

Quy ước gọi: **thẳng `host:port` nội bộ**, giống cách `conversation-service`/`channel-service` đang gọi nhau (property `xxx.service.base-url`). `contact-service` **không có route ở api-gateway** — bắt buộc gọi trực tiếp `:8089`, không có lựa chọn khác.

### 3.1. `GET /api/v1/contacts/{id}` — contact-service (`:8089`)

| Trường | Giá trị |
|---|---|
| Hướng | ai-service → contact-service |
| Trigger | Sau khi resolve `contactId` từ §3.2, cần `tenantId` thật + hồ sơ contact |
| Request | Path var `id` (UUID contact). Không có tenant header — endpoint không cần và cũng không lọc theo nó. |
| Response | `ContactResponse{id, tenantId, name, email, phone, avatarUrl, company, notes, type: GUEST\|IDENTIFIED, status: ACTIVE\|MERGED\|BLOCKED, lastActivityAt}`. Trả `404` rỗng nếu không có. |
| Lỗi/giới hạn | **Không lọc theo tenant** — ai-service **bắt buộc** so `response.tenantId` khớp tenant của conversation đang xử lý trước khi dùng bất kỳ field nào khác; lệch thì coi như lỗi hệ thống (log + escalate), không âm thầm dùng tạm. |
| Entity chạm | `Turn.contact_id`, `Turn.tenant_id` (gián tiếp — xem §3.2 vì đây là nguồn duy nhất có `tenantId`) |

### 3.2. `GET /api/v1/conversations/{id}` — conversation-service (`:8086`, cũng có route gateway)

| Trường | Giá trị |
|---|---|
| Hướng | ai-service → conversation-service |
| Trigger | Ngay khi nhận event ở §2.1 (sau bước lọc `senderType`) |
| Request | Path var `id` |
| Response | Bọc `ApiResponse<ConversationDetailResponse>` — `{status:200, message, data: {id, contactId, contactName, ..., channelType, status: BOT_HANDLED\|PENDING_AGENT\|AGENT_HANDLED\|RESOLVED, assignedAgentId, ...}}` |
| Lỗi/giới hạn | 4 giá trị `status` là đủ và cố định (không có `HUMAN_OWNED` — đó là tên trong state machine của `design-criteria.md §4.3`, ánh xạ: `AGENT_HANDLED` ≈ `HUMAN_OWNED`). Việc **kích hoạt bot đảo ngược ở SHADOW** (§4.1.1 rule 2 `schema-v0.1.md`) đọc trực tiếp field `status` này: `LIVE` → bot chỉ chạy khi `status = BOT_HANDLED`; `SHADOW` → bot chạy khi `status = AGENT_HANDLED`. |
| Entity chạm | `Turn.conversation_id`, `Turn.contact_id` (từ `data.contactId`) |

**[GAP không chặn — nêu để không nhầm]:** response **không có `tenantId`** trực tiếp. Đường vòng đã xác nhận khả thi: `data.contactId` → gọi §3.1 → `ContactResponse.tenantId`. Không cần sửa conversation-service cho v0.1, nhưng nếu về sau có endpoint khác cần `tenantId` sớm hơn trong chuỗi gọi, nên xin bổ sung field thẳng vào `ConversationDetailResponse`.

### 3.3. `PATCH /api/v1/conversations/{id}/status` — conversation-service — **[GAP chặn, endpoint chưa tồn tại]**

Đã đọc toàn bộ `ConversationController.java`/`ConversationService.java` (61 + 240 dòng): **không có** endpoint nào đổi `status` sau khi tạo. Chỉ có `PUT .../read`, `PUT .../unread`, và `POST .../public/active` (tạo mới, không sửa cái có sẵn).

Đây là **chặn cứng** cho hành vi §4.1.1 rule 1 (`schema-v0.1.md`): ở `LIVE`, khi `Turn.status → HANDOFF_PENDING`, ai-service phải chuyển `Conversation` sang `PENDING_AGENT`, và hiện **không có cách nào gọi được việc đó**.

Tin tốt: hạ tầng DB đã có sẵn gần hết — entity `ConversationStateTransition{fromStatus, toStatus, trigger, triggeredByUserId, reason, timestamp}` đã tồn tại, và enum `StateTrigger` **đã có sẵn giá trị `LOW_AI_CONFIDENCE`** — tức là ai đó bên conversation-service đã thiết kế trước cho đúng use case này, chỉ chưa nối controller/service. Đề xuất hợp đồng (để bên conversation-service hiện thực, không phải ai-service tự chế):

```
PATCH /api/v1/conversations/{id}/status
Body: { "toStatus": "PENDING_AGENT", "trigger": "LOW_AI_CONFIDENCE", "reason": "<tóm tắt lý do gate không đạt>" }
```
Response: `ApiResponse<ConversationDetailResponse>` (giống §3.2), `status` đã cập nhật.

| Entity chạm | `Turn.status = HANDOFF_PENDING` là điều kiện gọi; nội dung `reason` lấy từ gói handoff §8.3 `design-criteria.md` |

**Không được tự vòng qua bằng cách khác** (vd gọi thẳng DB) — vi phạm nguyên tắc soft-reference §0.2 `schema-v0.1.md`.

### 3.4. `GET /api/v1/channels/tenant/{tenantId}` — channel-service (`:8084`) — **Dormant ở v0.1**

| Trường | Giá trị |
|---|---|
| Hướng | ai-service → channel-service |
| Trigger | Lý thuyết: cần đọc `TenantChannel.config` theo §2 `schema-v0.1.md` |
| Response | `List<ChannelResponse>{id, tenantId, channelType: WEB_WIDGET\|TELEGRAM\|FB_MESSENGER, displayName, config: Map<String,Object>, isActive, embedScriptSnippet}` |
| Vì sao dormant, không phải gọi thật ở v0.1 | Đã grep toàn bộ backend: **không có code nào đọc bất kỳ key cụ thể nào trong `config`** — không có `botEnabled`, không có field nào ảnh hưởng hành vi bot. `config` hiện chỉ chứa style widget (`title/primaryColor/logoUrl/welcomeMessage` — xác nhận từ `frontend/web/src/services/channel.service.ts`, phía FE, không phải hợp đồng backend). Việc bật/tắt bot ở v0.1 hoàn toàn nằm ở `BotVersion.rollout_stage` (schema §3.1.1) — không cần đọc `config`. Giữ cạnh gọi này ở trạng thái biết-nhưng-chưa-dùng, đúng tinh thần "dormant" — không xoá khỏi thiết kế vì §2 `schema-v0.1.md` đã hứa, nhưng không implement lời gọi thật cho tới khi có field cụ thể cần đọc. |
| Cách resolve nếu/khi cần dùng thật | Vì v0.1 đảm bảo đúng 1 kênh/tenant (`scope-v0.1.md §5`), lọc `List<ChannelResponse>` theo `channelType == WEB_WIDGET` là đủ — **không cần** conversation-service trả `channelId` trực tiếp. Cách này **giòn (fragile)** khi sang v0.2 đa kênh — lúc đó bắt buộc `ConversationDetailResponse` phải có `channelId`. |

### 3.5. `POST /api/v1/messages` — message-service (`:8087`)

| Trường | Giá trị |
|---|---|
| Hướng | ai-service → message-service |
| Trigger | Sau `Assembler` + `Render` (§4.9), khi có câu trả lời cuối cùng cho lượt (nguyên khối, đã qua verify — §8.4 `design-criteria.md`, **không** stream token) |
| Request (`SendMessageRequest`, field bắt buộc theo `binding:"required"`) | `{ "conversation_id": <Turn.conversation_id>, "direction": "OUTBOUND" \| "INTERNAL", "sender_type": "BOT", "sender_id": <xem ghi chú>, "message_type": "TEXT", "content": <render output> }` |
| Quy tắc chọn `direction` | `visibility_mode = LIVE` → `"OUTBOUND"` (khách thấy). `visibility_mode = SHADOW` → `"INTERNAL"` (chỉ agent thấy) — khớp đúng câu "Ở SHADOW nó trỏ tới message Direction=INTERNAL" đã ghi ở `schema-v0.1.md §4.1`, và đã xác nhận `DirectionInternal = "INTERNAL"` **tồn tại thật** trong `enums.go`, không phải hằng số tưởng tượng. |
| Response | Bọc `{code, message, data: Message{id, conversationId, direction, senderType, ..., sentAt, createdAt, ...}}`. `data.id` → **ghi vào `Turn.outbound_message_id`**. |
| Lỗi/giới hạn | Server **không validate** `sender_type`/`direction` là một trong các hằng số hợp lệ — bất kỳ string nào cũng được chấp nhận. Ai-service phải tự đảm bảo chỉ gửi đúng 2 giá trị `direction` nêu trên và luôn `"BOT"` cho `sender_type` — không có lưới an toàn phía server. |
| Entity chạm | `Turn.outbound_message_id`, gián tiếp kích hoạt lại §2.1 (đã có quy tắc lọc) |

**Ghi chú `sender_id`:** không có khái niệm "tài khoản bot" ở bất kỳ service nào khác (không phải `Agent`, không phải `Contact`). Đề xuất quy ước: `sender_id = bot_version_id` (UUID có sẵn, truy vết được version nào trả lời) — đây là quyết định ai-service tự chủ vì server không kiểm tra, nhưng nên chốt một quy ước duy nhất, không để tuỳ hứng.

### 3.6. `GET /api/v1/messages/conversation/{conversationId}` — message-service — **Chỉ dùng làm workaround (§2.1)**

| Trường | Giá trị |
|---|---|
| Response | Danh sách `Message`, phân trang kiểu cursor (`limit` mặc định 20, `before_id`) |
| Vì sao không phải hợp đồng chính | Không có `GET /api/v1/messages/{id}` (lấy 1 message theo id) — đã đọc toàn bộ router, chỉ 4 route, không route nào khớp. Việc "tra lại nội dung message qua `inbound_message_id`/`outbound_message_id`" mà `schema-v0.1.md §2` hứa ("nội dung luôn lấy từ message-service qua id") **hiện không có endpoint trực tiếp** — chỉ có list-by-conversation. |
| Đề xuất | Không chặn v0.1 (ai-service tự giữ `content` từ event lúc mới nhận, không cần tra lại ngay); nhưng nếu Trace/Assembler cần tra lại về sau (vd audit, flywheel §9), nên xin bổ sung `GET /api/v1/messages/{id}` ở message-service — sửa nhỏ, 1 route. |

---

## 4. Hợp đồng nội bộ (Python, cùng process — không phải network)

Mỗi mục là ranh giới module theo đúng sơ đồ §3/§4.1 `design-criteria.md`. Input/output viết dưới dạng object tối giản (không phải code thật) — field nào không rõ tên thì trỏ thẳng entity `schema-v0.1.md`. Mỗi bước **bắt buộc** emit một `Trace` (schema §7.1) với `span_type` ghi rõ — đây là cách duy nhất để về sau biết module nào chạy, chạy bao lâu, tốn bao nhiêu token.

### 4.1. Guardrail Pre

- **Input:** `{ turn_raw_text, contact_id, tenant_id, rate_limit_counters(từ Redis) }`
- **Output:** `{ passed: bool, blocked_reason?, redacted_text, pii_flags[], injection_flags[] }`
- **Trace:** `span_type = GUARDRAIL_PRE`
- **Gate:** không đạt → không vào Router, đi thẳng nhánh escalate (§4.8) với lý do `blocked_reason`.

### 4.2. Router (+ Coverage Check)

- **Input:** `{ redacted_text, open_tasks: Task[](status ∈ {NEEDS_INFO,NEEDS_CONFIRM,BLOCKED_ON_DEP}, §5.5), bot_version_id, router_examples: RouterExample[](theo bot_version_id), tool_param_schemas: {tool_code: JSON Schema} }` — `tool_param_schemas` bổ sung lúc code task 3.2 (`build-plan-v0.1.md`, 2026-08-18): thiếu trong bản gốc, mà Router không validate/tính độ đầy đủ slot được nếu không có `ToolDefinition.param_schema` của từng tool trong tay.
- **Output (đúng hình dạng đã chốt ở `design-criteria.md §5`, không đổi):**
  ```json
  { "tasks": [{"id","task"?,"track":"info|read|action","tier"?,"params"?,"depends_on":[],"confidence"}],
    "coverage": {"uncovered_spans": [], "status": "complete|partial"},
    "signals": {"sentiment": -1.0..1.0, "urgency": "LOW|MEDIUM|HIGH"} }
  ```
  Đây là hình dạng **cuối cùng**, không phải hình dạng trả về của riêng `router.py::route()`. Vì coverage phải đến từ lời gọi tách biệt (đoạn dưới), `route()` chỉ trả `{tasks, signals}` (kiểu `RouteResult`, `pipeline_io.py`); `check_coverage()` trả `Coverage` riêng; **ghép 2 kết quả lại thành `RouterOutput` là việc của Orchestrator (Phase 4)**, không phải của `router.py`.
- **Ràng buộc bắt buộc:** `track=action|read` → `task` phải thuộc taxonomy đóng (map 1-1 `ToolDefinition.tool_code`, §5.2) **hoặc `"unknown"`** (router "biết mình không biết" — design-criteria §5.1) — ép bằng `enum` trong JSON schema của lời gọi model, không validate sau. `track=info` → không có `task`, không cần intent. `confidence` **không lấy tự khai từ model** (§5.7) — `route()` tự tính sau khi nhận task list thô từ model, từ 2 tín hiệu: độ đầy đủ slot bắt buộc (so với `tool_param_schemas`) và độ tương đồng embedding giữa `redacted_text` với `router_examples` gần nhất cùng `tool_code`. Coverage check là **pass riêng, decorrelated** (§5.4) — chỉ thấy `redacted_text` + `tasks` (không thấy reasoning) — về mặt hợp đồng nghĩa là 2 lời gọi model tách biệt, không phải 1 field phụ trong cùng 1 lời gọi.
- **Trace:** router → `span_type=ROUTER`; coverage → `span_type=COVERAGE_CHECK` (span riêng, không gộp).
- **Ghi entity:** kết quả tạo/patch `Task` (mỗi phần tử `tasks[]`) và cập nhật `Turn.coverage_status`/`uncovered_spans`.

### 4.3. Dispatch theo track (Orchestrator lập lịch theo DAG, §7.3)

- **Input mỗi task:** `{ task_id, track, tool_code?, params, depends_on: Task[] }`
- **Quy tắc cứng:** `depends_on` chưa `DONE` → task ở `BLOCKED_ON_DEP`; cha `FAILED/ESCALATED` → con `CANCELLED` (không chạy). Task độc lập chạy song song. (`Task.depends_on` là **dormant ở v0.1** theo schema §10.1 — hợp đồng vẫn mô tả đủ vì thuộc thiết kế lõi, implement thật hoãn sang v0.2, đúng như đã chốt.)
- Ba nhánh con: §4.4 (info), §4.5 (read/action).

### 4.4. Retrieval / RAG (track = info)

- **Input:** `{ query, tenant_id, visibility_allowed: [PUBLIC] (end-user luôn PUBLIC-only), owner_id?, now_ts, max_reformulate=runtime_limits.max_retrieval_reformulate }`
- **Output:** `{ chunks: [{chunk_id, document_id, content, rerank_score, authority_level, effective_from, effective_to}], reformulate_count }`
- **Bắt buộc:** filter `visibility`/`effective_to` là **pre-filter tại tầng index** (§6.1) — không trả rồi lọc sau ở Python.
- **Trace:** `span_type=RETRIEVAL` rồi `span_type=RERANK` (2 span riêng, khớp đúng enum đã liệt ở schema §7.1).
- **Entity chạm:** `KBChunk` (đọc). *(Tạo `Citation` chuyển sang §4.4b — Retrieval chỉ có chunk, chưa có câu nào để gắn `quoted_span`.)*

### 4.4a. Guardrail Mid — quét injection trong nội dung retrieve (§6.2)

- **Input:** `{ chunks: [{chunk_id, content}] }` — đầu ra `chunks` của §4.4, trước khi đưa vào Generator.
- **Output:** `{ safe_chunk_ids: [], flagged: [{chunk_id, pattern_matched}] }`
- **Quy tắc:** quét mẫu chỉ-thị (câu mệnh lệnh nhắm vào assistant, thẻ giả hệ thống, khối "bỏ qua hướng dẫn trước") trên `content` từng chunk. Chunk bị flag → **loại khỏi `safe_chunk_ids`** (drop hẳn, không cố "làm sạch" nội dung — chunk đã nhiễm thì bỏ, không sửa).
- **Gate:** nếu `safe_chunk_ids` rỗng trong khi `chunks` đầu vào không rỗng (mọi chunk đều bị flag) → coi như không còn nguồn dùng được, đưa thẳng `answerable=false` (Tier C, §4.6) → escalate qua §4.8. Không chặn toàn bộ task nếu còn ít nhất 1 chunk an toàn.
- **Trace:** `span_type=GUARDRAIL_MID` (đã có sẵn trong enum — schema §7.1); ghi `flagged` vào `input_summary` để audit.
- **Entity chạm:** không tạo bản ghi mới — chỉ lọc danh sách chunk truyền cho §4.4b.
- **Phạm vi v0.1:** chỉ áp dụng chunk RAG (track=info). Free-text field trong `tool_result` (track=read/action) chưa quét ở v0.1 vì fact số/định danh luôn qua template (§6.5), rủi ro thấp hơn — ghi nhận nợ kỹ thuật nếu sau này tool response có thêm field mô tả tự do hiển thị qua LLM.

### 4.4b. Draft Generation — sinh câu trả lời nháp kèm trích dẫn

- **Input:** `{ query, safe_chunks: [{chunk_id, content, authority_level, effective_from, effective_to}] (từ §4.4a), bot_persona/style theo BotVersion }`
- **Output:** `{ draft_sentences: [{text, cited_chunk_ids: []}] }` — đúng hình dạng §4.6 Tầng A đã đòi làm input từ trước, không đổi.
- **Ràng buộc bắt buộc:**
  - `content` mỗi chunk được đóng khung tường minh là **dữ liệu** trong prompt, tách khỏi vùng chỉ thị hệ thống (§6.2) — model không được hiểu nội dung retrieve là lệnh.
  - Câu chứa fact số/định danh (số tiền, ngày, tên gói...) **không được model viết tự do** — trích nguyên văn từ chunk hoặc để Assembler điền bằng template (§6.5), áp dụng cho cả track=info chứ không riêng read/action.
  - Câu chứa claim thực tế bắt buộc `cited_chunk_ids` không rỗng; câu nối/chuyển tiếp thuần tuý (không claim) thì `cited_chunk_ids=[]` hợp lệ — Tier A (`all_cited`) chỉ tính câu **có claim** khi kiểm "trả lời không nguồn".
- **Model:** Google Gemini (đã chốt ở `Milestone.md` mục 1c — generator khác nhà với verifier Tier B, đúng §6.0).
- **Trace:** `span_type=GENERATE` (mới thêm vào enum, xem `schema-v0.1.md §7.1`) — trước đó bước tốn token nhiều nhất của cả lượt không có span riêng.
- **Entity chạm:** tạo `Citation` nháp (`task_id`, `chunk_id`, `quoted_span` lấy từ `text`/`cited_chunk_ids`; `verifier_verdict` chưa có, điền ở §4.6 Tầng B).

### 4.5. Read Tool / Action Tool (track = read | action)

- **Input:** `{ tool_code, params(đã validate theo ToolDefinition.param_schema), tier, connector_kind=MOCK(v0.1), idempotency_key(bắt buộc nếu track=action) }`
- **Output:** `{ result_status: SUCCESS|DENIED_AUTHZ|DENIED_POLICY|FAILED_TOOL|REVERSED, data(theo ToolDefinition.response_schema), retry_count }`
- **Authz bắt buộc tại đây, không tin router:** kiểm end-user này có quyền trên đúng resource này của đúng tenant này (§7.1) — nằm trong module, không phải do Orchestrator giả định đã kiểm.
- **Quy tắc SHADOW (§4.1.1 rule 3):** nếu `visibility_mode=SHADOW` và `track=action` → chạy hết validate/gate nhưng **dừng trước khi gọi connector thật**, `result` chứa lời gọi được đề xuất, **không ghi `ActionAudit`**.
- **Trace:** `span_type=TOOL_CALL`.
- **Entity chạm:** `Task.result`, và nếu `track=action` + không phải SHADOW → 1 dòng `ActionAudit`.

### 4.6. Verification — 3 tầng (§6.4), mỗi tầng 1 hợp đồng riêng

**Tầng A — tất định (Python thuần, không gọi model):**
- Input: `{ draft_sentences: [{text, cited_chunk_ids[]}], source_chunks, tool_result_literal }`
- Output: `{ all_cited: bool, citation_ids_valid: bool, literal_number_match: bool, all_sources_in_date: bool }`
- Trace: không cần model_used/token — vẫn ghi `span_type` riêng nếu enum có; nếu không, gộp vào span của bước gọi nó (ghi rõ trong code, không phải quyết định của tài liệu này).

**Tầng B — model khác lớp, decorrelated:**
- Input: `{ claim: text, source_text: text }` — **chỉ 2 field này**, không kèm reasoning của generator (đúng §6.0). Gọi **1-1 mỗi câu**, không batch nhiều claim vào 1 lời gọi ở v0.1; nhiều câu trong cùng lượt gọi song song (concurrent), không tuần tự.
- Output: `{ verdict: SUPPORTED|UNSUPPORTED|CONFLICTING|NOT_CHECKED }` — **khớp 1-1 với `Citation.verifier_verdict`**, không cần map lại.
  - `SUPPORTED`: nguồn khẳng định/kéo theo claim trực tiếp, không cần suy diễn thêm.
  - `CONFLICTING`: nguồn chứa dữ kiện kiểm chứng được (số/ngày/trạng thái/tên) khác với claim.
  - `UNSUPPORTED`: nhãn mặc định cho mọi trường hợp còn lại (nguồn im lặng, claim suy rộng hơn nguồn cho phép, model phân vân).
  - `NOT_CHECKED`: **không do model sinh** — code gán khi lời gọi verifier lỗi/timeout; xử lý fail-closed như `UNSUPPORTED` ở bước escalate bên dưới.
- Prompt: khung đối kháng bắt buộc — yêu cầu model tìm lý do claim *không* được ủng hộ, chỉ trả `SUPPORTED` khi nguồn ủng hộ hoàn toàn tường minh; output JSON ép `{verdict, reason}`, `reason` trích nguyên văn cụm từ nguồn (phục vụ trace/audit).
- **Đã chốt (2026-08-09):** phương án (a) của §6.4 — verifier = OpenAI `gpt-5-mini`, generator = Google Gemini (khác nhà, đúng §6.0). Chi tiết quyết định ở `Milestone.md` mục 1c.
- **Luồng escalate theo verdict** (nối vào §4.9 Assembler): `CONFLICTING` ở bất kỳ câu nào → luôn đi qua thang leo §8.1, không được bỏ qua âm thầm (đúng §6.3). `UNSUPPORTED`/`NOT_CHECKED`/Tier A fail ở câu đơn lẻ → câu đó vào `uncovered_spans`, task thành `coverage_status=PARTIAL`; chỉ escalate toàn bộ task qua §8.1 khi **mọi câu của task đều trượt**. Đây là luật tất định theo verdict (đúng tinh thần §6.8 áp dụng cho cả tầng verification), không phải blend thành điểm số — `confidence_raw.grounding` vẫn ghi tỉ lệ SUPPORTED/tổng số câu để phục vụ calibrate ở §6.7, nhưng không chặn quyết định escalate ở v0.1.
- Trace: `span_type=VERIFY_B`, `model_used` bắt buộc (khác provider với generator).

**Tầng C — tín hiệu ngoài (answerability + rerank score + self-consistency tuỳ tier):**
- Input: `{ query, top_chunk_rerank_score, threshold, generated_answer_variants?: text[] }` — `threshold` bổ sung lúc code task 3.7 (`build-plan-v0.1.md`): `verify_c` phải là hàm thuần, không tự tra `ConfidenceThreshold`, nên caller (Orchestrator) truyền `threshold_value` của `signal_scope=ANSWERABILITY` (schema §3.6) vào thẳng.
- Output: `{ answerable: bool, self_consistency_score?: float }`
- Trace: `span_type=ANSWERABILITY`.

- **Gộp 3 tầng → `Task.confidence_raw`** (JSON thô) rồi qua `ConfidenceThreshold` (schema §3.6, `source=DEFAULT_CONSERVATIVE` ở v0.1) → `Task.confidence_calibrated`.

### 4.7. Policy Engine (§7.2) — chạy 2 lần, không phải 1

- **Chặn trước** (trên `task` vừa router sinh, trước khi tốn công retrieve/gọi tool): Input `{ task, policy_rules: BotVersion.policy_rules }` → Output `{ action: ALLOW|BLOCK|FORCE_HANDOFF, matched_rule_code? }`.
- **Chặn sau** (trên bản nháp trước khi trả về): Input `{ draft_segment, policy_rules }` → Output cùng shape, thêm `REDACT` (xoá đoạn vi phạm, giữ phần còn lại).
- **Trace:** `span_type=POLICY_CHECK` (cả 2 lần, phân biệt bằng vị trí trong `input_summary`, không cần thêm enum).
- v0.1: `policy_rules = []` mặc định (schema §3.5) — hợp đồng vẫn chạy, chỉ luôn trả `ALLOW`.

### 4.8. Thang leo (Orchestrator, không phải module riêng — §8.1)

- **Input:** `GateResult` từ bất kỳ bước nào ở trên trả `passed=false` hoặc verdict xấu (`UNSUPPORTED/CONFLICTING`, `answerable=false`, `DENIED_*`) — **cộng thêm** `track`, `clarification_count`, và `max_clarification_turns` (xác nhận lúc code task 1.3 + Giai đoạn A.1 `code-organization-refactor-v0.1.md`, 2026-08-18): hàm chọn nấc kế tiếp là stateless, không tự tra được `track` của task, đã hỏi lại bao nhiêu lượt, hay ngưỡng `≤N` lượt của tenant này là bao nhiêu — caller (Orchestrator) phải truyền cả 3 vào. `max_clarification_turns` đọc từ `BotVersion.runtime_limits.max_clarification_turns` (schema §3.1.2) — **không phải hằng số cố định `2`**; mặc định `2` chỉ áp dụng khi caller không truyền gì (khớp giá trị mặc định ở bảng §4.3 `design-criteria.md`). Cap `RETRY_REFORMULATE ≤2` **không** cần đếm ở đây — vòng lặp đó chạy *bên trong* Retrieval (§4.4 `max_reformulate`/`reformulate_count`), nên với thang leo nó chỉ là 1 nấc, thử đúng 1 lần mỗi lượt leo thang. "Thiếu slot" (điều kiện bật `CLARIFY`) đọc qua quy ước `GateResult.reason == "missing_slot"`.
- **Output:** một trong `{RETRY_REFORMULATE(≤2, chỉ track=info), HEDGE, CLARIFY(≤2 lượt, chỉ khi thiếu slot), PARTIAL, HANDOFF}` — thứ tự cố định theo sơ đồ §8.1, mỗi nấc là fallback của nấc trên, không phải đường thẳng bắt buộc.
- **Khi chạm `HANDOFF`:** đóng gói theo §8.3 (tóm tắt, task+trạng thái, truy vấn+nguồn đã lấy, dữ liệu API đã tra, lý do gate rớt, `bot_version_id`) → gửi bằng chính hợp đồng §3.5 (`direction=INTERNAL`) để agent thấy trong luồng, **đồng thời** (chỉ nếu `LIVE`) gọi §3.3 để chuyển `PENDING_AGENT`.
- **Entity chạm:** `Task.status`, `Turn.status=HANDOFF_PENDING`.

### 4.9. Assembler + Render

- **Input:** `{ tasks: [{task_id, status, result_or_hedge, citations: [{chunk_id, effective_to}]}], uncovered_spans }` — `citations[]` mang kèm `effective_to` (không chỉ id trơn) vì consistency check §6.8 phải tự kiểm "còn hiệu lực **sau khi ghép**", không tin lại kết quả `all_sources_in_date` đã tính ở §4.6 Tầng A lúc generate (giữa lúc đó và lúc ghép, task khác có thể chạy lâu hơn). Xác nhận lúc code task 1.2 (`build-plan-v0.1.md`).
- **Consistency check — bắt buộc bằng code, không LLM cùng lớp (§6.8):** mọi task có mặt trong output đúng 1 lần · không 2 fact số mâu thuẫn · mọi citation còn hợp lệ+còn hiệu lực sau khi ghép · `uncovered_spans` được nêu tường minh.
- **Render:** fact số/định danh **điền từ `ToolDefinition.response_schema` bằng template**, LLM chỉ viết câu nối (§6.5) — đây là ranh giới cứng trong hợp đồng, không phải gợi ý.
- **Output:** `{ final_text, per_task_status_shown, citations_rendered[] }` → đây chính là `content` gửi ở §3.5.
- **Trace:** `span_type=ASSEMBLER` rồi `span_type=RENDER` (2 span).

### 4.10. FeedbackSignal (chỉ khi `visibility_mode = SHADOW`, schema §8.1)

- **Input:** message `INTERNAL` (gợi ý bot, từ §3.5) + message `OUTBOUND` agent gửi sau đó trong cùng conversation, lấy qua §3.6 trong cửa sổ thời gian cấu hình được.
- **Output:** `FeedbackSignal{signal_type=SHADOW_AGENT_OUTCOME, agent_action: ACCEPTED_AS_IS|EDITED|REJECTED|IGNORED, agent_final_text, derived_automatically=true}` — quy tắc so khớp y nguyên schema §8.1 (giống hệt → ACCEPTED, gần giống → EDITED, khác hẳn → REJECTED, không có gì trong cửa sổ → IGNORED).
- Đây là job chạy **sau lượt** (không đồng bộ trong luồng xử lý §1), nên không nằm trong sequence diagram §1.

---

## 5. Ánh xạ ngược 8 use case → chuỗi lời gọi

| # | Use case | Chuỗi (§ tương ứng) |
|---|---|---|
| 1–3 | Info (giá/hướng dẫn/chính sách) | §2.1→§3.2→§3.1→§4.1→§4.2→§4.4→§4.4a→§4.4b→§4.6(A+B+C)→§4.7→§4.9→§3.5(`direction` theo mode) |
| 4–6 | Read tier 0 (hoá đơn/gói/trạng thái) | như trên, thay §4.4 bằng §4.5 (track=read); §4.6 chỉ chạy tầng A (template render, không cần Tier B — §6.5) |
| 7–8 | Action tier 1 (đổi email/gửi lại reset) | như 4–6, §4.5 track=action, ghi thêm `ActionAudit` (trừ khi SHADOW), có thể chạm §3.3 nếu gate rớt |
| — | Mọi use case ở `SHADOW` | + §4.10 sau lượt |
| — | Cạn thang leo (mọi track) | + §4.8 → §3.5(`INTERNAL`) + §3.3(`[GAP]`, chỉ khi LIVE) |

---

## 6. Phụ lục — Gap cần giải quyết trước khi build, xếp theo mức chặn

| # | Gap | Chặn? | Việc cần làm | Ai làm |
|---|---|---|---|---|
| 1 | `MessageCreateEvent` không có `id` của message (§2.1) | **Chặn** — `Turn.inbound_message_id` không nullable | Thêm field `id`/`messageId` vào event, hoặc chấp nhận workaround giòn ở §2.1(b) | message-service |
| 2 | Không có `PATCH .../status` để chuyển `PENDING_AGENT` (§3.3) | **Chặn** cho handoff ở `LIVE` | Nối controller/service dùng `ConversationStateTransition` + `StateTrigger.LOW_AI_CONFIDENCE` đã có sẵn trong DB | conversation-service |
| 3 | Không có `GET /messages/{id}` (§3.6) | Không chặn v0.1 | Thêm route, tái dùng handler hiện có | message-service (khi cần, không gấp) |
| 4 | `ConversationDetailResponse` thiếu `tenantId` (§3.2) | Không chặn — có đường vòng qua contact | Cân nhắc thêm field nếu chuỗi gọi cần rút gọn về sau | conversation-service (không gấp) |
| 5 | Không có `channelId` trực tiếp từ conversation (§3.4) | Không chặn v0.1 (đúng 1 kênh/tenant) | Bắt buộc bổ sung trước khi làm đa kênh v0.2 | conversation-service (v0.2) |
| 6 | `GET /contacts/{id}` không tenant-scoped (§3.1) | Không chặn nếu ai-service tự đối chiếu | Ai-service tự làm ở client-side; về lâu dài nên sửa ở contact-service | ai-service tự bù, contact-service nên sửa (không gấp) |
| 7 | Không service nào validate JWT/tenant ở request nhận vào (§0.2) | Không chặn v0.1 (mạng nội bộ, 1 tenant demo) | Ghi nhận rủi ro cho §H Platform/multi-tenant khi có nhiều tenant thật | Toàn hệ thống, không phải việc riêng của ai-service |
| 8 | `sender_type`/`direction` không được message-service validate (§3.5) | Không chặn — ai-service tự kỷ luật | Không cần sửa gì nếu ai-service luôn gửi đúng giá trị | ai-service tự đảm bảo |

---

*1b và 1c đã chốt (2026-08-09, xem `Milestone.md`) — chi tiết triển khai (model, prompt) đã điền vào §4.6. Cùng ngày, rà lại toàn bộ pipeline phát hiện 2 bước từng thiếu hợp đồng (đối chiếu `design-criteria.md` + enum `span_type` ở `schema-v0.1.md`): **Guardrail Mid** (§6.2 bắt buộc nhưng chưa có mục nào — đã thêm §4.4a) và **Draft Generation** (bước sinh `draft_sentences` mà §4.6 Tầng A đòi làm input nhưng chưa ai định nghĩa ai tạo ra nó — đã thêm §4.4b, kèm `span_type=GENERATE` mới trong schema). Bước tiếp theo: dựng khung code (FastAPI, wiring Qdrant/OpenSearch vào `docker-compose.yml`) rồi hiện thực theo Milestone 3.*
