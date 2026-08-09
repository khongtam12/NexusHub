# Kế hoạch xử lý Gap — trước khi build ai-service (v0.1)

> Nguồn: [api-contract-v0.1.md §6](./api-contract-v0.1.md#6-phụ-lục--gap-cần-giải-quyết-trước-khi-build-xếp-theo-mức-chặn). Tài liệu này chia nhỏ 8 gap thành việc làm cụ thể, có thứ tự ưu tiên. Quyết định của người dùng: **xử lý xong các gap ưu tiên cao trước khi tiếp tục bất kỳ việc gì khác của ai-service.**

---

## 0. Đính chính một điểm trước khi lên kế hoạch — gap #7 không phải "hoàn toàn không có JWT"

Bản khảo sát trước chỉ đọc `AuthorizationFilter.java`, chưa đọc `SecurityConfig.java` — sau khi đọc trực tiếp `backend/api-gateway/.../config/SecurityConfig.java`, bức tranh chính xác hơn là:

- **JWT có được validate ở api-gateway**, tại `protectedFilterChain` (`SecurityConfig.java:51-86`): mọi request không thuộc danh sách public (`/auth/login`, `/widget.js`, `/ws/**`, ...) phải qua `oauth2ResourceServer().jwt(...)` với `ReactiveJwtDecoder` (HS512), và rule mặc định cuối cùng là `.anyExchange().authenticated()` (dòng 79) — tức **mọi path không liệt kê riêng vẫn bắt buộc có JWT hợp lệ** khi đi qua gateway, kể cả `/api/v1/conversations/**`, `/api/v1/channels/**`, `/api/v1/messages/**`.
- Vậy gap thật **không phải** "không có JWT ở đâu cả" — mà là **hai lỗ hổng cụ thể hơn, tách biệt nhau**:
  - **(a) Bỏ qua được gateway hoàn toàn** — 4 service Java/Go đều publish cổng thẳng ra host (`docker-compose.yml`), và bản thân từng service **không có filter JWT riêng** (đã xác nhận: 0 file `*Security*` ở contact/channel/conversation-service; `message-service` không gắn middleware auth). Ai gọi thẳng `host:8089` thay vì qua gateway thì JWT ở `SecurityConfig.java` **không hề chạy** — nó chỉ là filter của gateway, không phải của service.
  - **(b) Có JWT hợp lệ vẫn không đảm bảo đúng tenant.** `anyExchange().authenticated()` chỉ xác nhận "đã đăng nhập", không xác nhận "đúng tenant của resource đang xin". `AuthorizationFilter` (lớp phân quyền theo module) cũng không phủ `/api/v1/contacts`, `/api/v1/conversations`, `/api/v1/channels`, `/api/v1/messages` trong `PATH_MODULE_MAP`. Và bản thân `contact-service`/`conversation-service` làm `findById(id)` trần trụi, không lọc `tenant_id`. Kết quả: **một user đã đăng nhập hợp lệ của tenant A, đi đúng đường qua gateway, vẫn xem được contact/conversation của tenant B** nếu biết UUID.

Hai lỗ hổng này độc lập, sửa riêng — xem #7a và #7b bên dưới.

---

## 1. Bảng ưu tiên tổng hợp

| Mức | Gap | Effort | Vì sao mức này |
|---|---|---|---|
| **P0** | #1 — Redis event thiếu message id | Nhỏ (1 field) | Chặn cứng `Turn.inbound_message_id` |
| **P0** | #2 — Thiếu endpoint đổi status `PENDING_AGENT` | Nhỏ–vừa (nối hạ tầng có sẵn) | Chặn cứng luồng handoff `LIVE` |
| **P0** | #7a — Cổng service publish thẳng ra host | Rất nhỏ (sửa docker-compose) | Rủi ro thật, effort gần như bằng 0 — không lý do gì trì hoãn |
| **P1** | #7b — Không lọc tenant ở tầng resource (IDOR) | Vừa–lớn (chạm nhiều service) | Rủi ro thật nhưng sửa đúng cần rà nhiều endpoint, không phải 1 dòng |
| P2 | #3 — Thiếu `GET /messages/{id}` | Nhỏ | Có workaround, không gấp |
| P2 | #4 — `ConversationDetailResponse` thiếu `tenantId` | Nhỏ | Có đường vòng qua contact-service |
| P2 | #5 — Thiếu `channelId` trên conversation | Nhỏ | Chỉ cần thiết khi làm đa kênh (v0.2) |
| P2 | #6 — `GET /contacts/{id}` không lọc tenant | — | Trùng bản chất với #7b, gộp xử lý cùng lúc |
| P2 | #8 — `sender_type`/`direction` không validate | Nhỏ | Ai-service tự kỷ luật, không cần bên kia sửa để build được |

**Thứ tự thực hiện đề xuất:** #1, #2, #7a trước (đều nhỏ, không phụ thuộc nhau, làm song song được) → #7b (cần thiết kế kỹ hơn) → phần còn lại làm xen kẽ khi đụng tới, không cần chặn tiến độ.

---

## 2. P0 — #1: Redis event thiếu `message id`

**Service sở hữu:** `message-service` (Go).

**Việc cần làm:**
1. `backend/message-service/internal/dto/message_event.go` — thêm field vào `MessageCreateEvent`:
   ```go
   type MessageCreateEvent struct {
       ID             string        `json:"id"`
       ConversationID string        `json:"conversationId"`
       ...
   }
   ```
2. `backend/message-service/internal/service/message_service.go` (trong `SendMessage()`, đoạn build `event := dto.MessageCreateEvent{...}`) — gán `event.ID = msg.ID` (message đã được tạo/lưu Mongo trước đó trong cùng hàm, `msg.ID` đã có giá trị tại thời điểm publish).
3. Không cần đổi gì ở `conversation-service` — `MessageCreatedEvent.java` phía đó không dùng field này, Jackson bỏ qua field lạ mặc định (`FAIL_ON_UNKNOWN_PROPERTIES=false`).
4. Ai-service (khi build subscriber riêng) khai field `id` trong DTO nhận event của chính mình.

**Definition of done:** publish 1 message test qua `POST /api/v1/messages`, subscriber (script test tạm) nhận được `event.id` đúng bằng `id` trong response của `POST` đó.

---

## 3. P0 — #2: Thiếu endpoint đổi status hội thoại sang `PENDING_AGENT`

**Service sở hữu:** `conversation-service`.

**Việc cần làm:**
1. Thêm DTO request: `UpdateConversationStatusRequest{ toStatus: ConversationStatus, trigger: StateTrigger, reason: String }` (2 enum này **đã tồn tại sẵn** — `ConversationStatus`, `StateTrigger` — không cần tạo mới).
2. Thêm method trong `ConversationService.java`: load conversation theo id → ghi 1 dòng `ConversationStateTransition{fromStatus: current, toStatus, trigger, reason, timestamp}` (entity đã có sẵn, chỉ chưa có call site nào ngoài `createConversation()`) → cập nhật `conversation.status = toStatus` → save.
3. Thêm endpoint trong `ConversationController.java`:
   ```java
   @PatchMapping("/{id}/status")
   public ApiResponse<ConversationDetailResponse> updateStatus(
       @PathVariable String id, @RequestBody UpdateConversationStatusRequest req) { ... }
   ```
4. **Giới hạn phạm vi cho v0.1 (khuyến nghị, để bên conversation-service quyết định cuối cùng):** endpoint này ban đầu chỉ cần đảm bảo đúng 1 chuyển tiếp thật sự dùng tới — `BOT_HANDLED → PENDING_AGENT` với `trigger = LOW_AI_CONFIDENCE`. Không cần mở toàn bộ ma trận chuyển trạng thái ngay (tránh vô tình cho phép chuyển tuỳ tiện qua endpoint chung trong khi các trigger khác như `AGENT_TAKE_OVER`/`AGENT_RESOLVE` đang được set nội bộ ở chỗ khác). Có thể validate: từ chối nếu `fromStatus == toStatus` hoặc cặp chuyển tiếp không nằm trong allowlist nhỏ.

**Definition of done:** gọi `PATCH /api/v1/conversations/{id}/status` với `{toStatus:"PENDING_AGENT", trigger:"LOW_AI_CONFIDENCE", reason:"test"}` trên 1 conversation đang `BOT_HANDLED` → `GET` lại thấy `status=PENDING_AGENT`, và có 1 dòng mới trong bảng `conversation_state_transition`.

---

## 4. P0 — #7a: Cổng service publish thẳng ra host

**Service sở hữu:** hạ tầng (`docker-compose.yml` ở root repo) — không thuộc riêng service Java/Go nào.

**Việc cần làm (chọn 1 trong 2, khuyến nghị phương án A):**

**A — Bỏ publish cổng ra host cho service nội bộ (khuyến nghị).** Các service `contact/conversation/channel/message-service` chỉ cần gọi nhau qua tên container trong `nexushub-net` (đã hoạt động đúng vậy — Feign client dùng `xxx.service.base-url` trỏ container name/`localhost` tuỳ compose network, không cần host port). Xoá khối `ports:` của 4 service này trong `docker-compose.yml`, giữ nguyên cho `api-gateway` (và service cần expose ra ngoài như `web`, `websocket`). Rủi ro: mất khả năng gọi trực tiếp cổng đó từ máy host lúc debug local — bù bằng cách `docker compose exec` vào container hoặc port-forward tạm thời khi cần.

**B — Giới hạn bind về `127.0.0.1` (ít xâm lấn hơn, nếu team vẫn cần debug từ host).**
```yaml
ports:
  - "127.0.0.1:${CONTACT_PORT}:8089"
```
Áp dụng tương tự cho `CHANNEL_PORT`, `CONVERSATION_PORT`, `MESSAGE_PORT`. Chặn được truy cập từ ngoài máy host (internet/mạng LAN khác), vẫn debug được từ chính máy host.

**Việc cần làm chung cho cả 2 phương án:** rà thêm các service khác trong cùng `docker-compose.yml` (`identity, workspace, membership, notification, storage`) xem có publish cổng không cần thiết tương tự không — gap này rất có thể không chỉ giới hạn ở 4 service đã khảo sát cho ai-service, nên đáng làm một lượt rà toàn bộ file, không riêng 4 dòng đã tìm thấy.

**Definition of done:** sau khi sửa, `curl http://<host-ip>:8089/api/v1/contacts/<id>` từ một máy khác (không phải máy chạy docker) phải fail (connection refused/timeout), trong khi ai-service (chạy trong cùng `nexushub-net`) vẫn gọi được bình thường qua tên container.

---

## 5. P1 — #7b: Không lọc tenant ở tầng resource (IDOR) trên `contact-service` & `conversation-service`

**Service sở hữu:** `contact-service` + `conversation-service` (2 service, cần phối hợp).

**Vì sao xếp P1 chứ không P0:** #7a đã chặn được đường tấn công "bỏ qua gateway hoàn toàn" (đường dễ khai thác nhất). #7b vẫn còn tồn tại kể cả sau #7a (một user hợp lệ của tenant A vẫn dò được resource tenant B *qua đúng đường chính thống* — gateway + JWT hợp lệ), nhưng cần đủ user thật ở ≥2 tenant mới khai thác được — với v0.1 (1 tenant demo) rủi ro thực tế bằng 0 ngay lúc này. Vẫn phải xong **trước khi có tenant thật thứ hai** (Milestone 5).

**Việc cần làm — chia 2 bước, không làm chung 1 lần vì đụng chạm nhiều call site:**

**Bước 1 — Xác định tenant đến từ đâu ở mỗi service.** Hiện `AuthorizationFilter` đọc `X-Tenant-Id` từ header do **client tự gửi** (không phải suy ra từ JWT/claim). Cần chốt: `X-Tenant-Id` có được gateway ép ghi đè bằng giá trị tin cậy được (từ JWT claim hoặc từ session/workspace đang chọn), hay vẫn để client tự khai báo? Nếu vẫn để client tự khai báo, lọc tenant ở service phía sau **không giải quyết được gì** — client có thể tự sửa header. Đây là quyết định thiết kế cần chốt trước khi code, không phải việc của riêng contact-service hay conversation-service.

**Bước 2 (sau khi Bước 1 chốt) — sửa từng endpoint đọc-theo-id:**
- `contact-service`: `ContactService.getContactById()` — đổi `contactRepository.findById(id)` thành có điều kiện `tenant_id`, ví dụ `findByIdAndTenantId(id, tenantId)`, trả 404 nếu không khớp (không phân biệt "không tồn tại" với "tồn tại nhưng sai tenant" — tránh lộ thông tin qua độ khác biệt lỗi).
- `conversation-service`: tương tự cho `getConversationById()`.
- Rà thêm mọi endpoint id-based khác chưa lọc tenant trong 2 service này (không chỉ 2 cái đã khảo sát cho ai-service) — đây là lúc làm triệt để, không vá từng lỗ khi bị phát hiện.
- Cập nhật các Feign client gọi nội bộ giữa các service (vd `conversation-service` gọi `contact-service` để enrich) để truyền đúng `tenantId` đã tin cậy, không phải tenant của người gọi API gốc bị mất qua các hop.

**Definition of done:** test 2 tenant thật (hoặc giả lập), user tenant A dùng JWT hợp lệ gọi `GET /api/v1/contacts/{id-của-tenant-B}` → nhận `404`, không nhận `200` kèm dữ liệu.

---

## 6. P2 — các gap còn lại (làm khi đụng tới, không chặn tiến độ)

| Gap | Việc cần làm khi tới lúc |
|---|---|
| #3 — `GET /messages/{id}` chưa có | Thêm route `GET /api/v1/messages/:messageId` ở `message-service`, tái dùng repository query theo `_id` đã có sẵn cho `GetMessages` |
| #4 — `ConversationDetailResponse` thiếu `tenantId` | Thêm field `tenantId` vào DTO, lấy từ `Conversation` entity (nếu entity đã có field này — cần xác nhận lại khi làm) |
| #5 — Thiếu `channelId` trên conversation | Thêm field `channelId` vào `ConversationDetailResponse` — **bắt buộc phải làm trước khi bắt đầu thiết kế đa kênh v0.2**, không tuỳ chọn nữa ở thời điểm đó |
| #6 | Gộp chung với #7b Bước 2 (cùng nguyên nhân, cùng chỗ sửa) |
| #8 — `sender_type`/`direction` không validate | Không cần bên `message-service` sửa để ai-service build được; nếu muốn chặt chẽ hơn về sau, thêm whitelist validate ở `SendMessage` handler (`message_dto.go`) |

---

## 7. Theo dõi

Đề xuất: mở issue/ticket riêng cho từng dòng ở bảng §1 (không gộp chung một ticket lớn), gắn nhãn theo service sở hữu, để có thể giao việc song song — #1/#2/#7a không phụ thuộc nhau nên 3 người/3 service có thể làm cùng lúc.
