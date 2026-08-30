# Phase 4 — Orchestrator: vấn đề & kế hoạch chi tiết

> Tài liệu con của [`build-plan-v0.1.md`](./build-plan-v0.1.md) (Phase 4 ở đó chỉ có 4 dòng, không đủ để code theo — giống lý do `build-plan-v0.1.md` từng phải tách ra khỏi `Milestone.md`). Đọc file này khi thực sự ngồi code Phase 4, đọc `roadmap-status.md` để biết trạng thái hiện tại.
>
> **Đã code xong VÀ đã chạy thật xác nhận (2026-08-18)** — file này giờ là nhật ký, không còn là kế hoạch thuần (đúng cách `build-plan-v0.1.md` đã làm cho Phase 1-3). 3 câu hỏi ở mục "Việc cần bạn xác nhận" (cuối file) đã được xác nhận lúc code — xem câu trả lời tại đúng chỗ. **Integration test thật (Phase 5.2) đã chạy — có phản hồi BOT đúng nội dung + đủ span trace**, chi tiết + 3 bug thật phát hiện lúc chạy (Dockerfile thiếu `seed_data`, compose thiếu `COHERE_API_KEY`, bug tự-cancel trong `Debouncer.flush()`) → `build-plan-v0.1.md` Phase 5 task 5.2 / `roadmap-status.md` blocker #10-12.

---

## 1. Vấn đề cần giải quyết TRƯỚC khi code — chưa có persistence

**Phát hiện:** `schema-v0.1.md` định nghĩa đầy đủ entity (`Turn`, `Task`, `Citation`, `ActionAudit`, `BotVersion`, `ToolDefinition`, ...), nhưng từ Milestone 1b tới giờ **chưa có quyết định nào chọn DB engine quan hệ** cho ai-service. Đã chốt: Qdrant (vector), OpenSearch (BM25), MongoDB Atlas (Trace), 3 LLM provider. **Chưa chốt:** Postgres/MySQL/gì đó cho `Turn`/`Task`/`Citation`/`BotVersion`. Không có ORM, không có migration, không có bảng nào tồn tại trong code hiện tại — `app/schemas/entities.py` chỉ là Pydantic shape khớp schema, không phải model DB.

Orchestrator (task 4.2) cần đọc/ghi các entity này để hoạt động đúng:
- Đọc `open_tasks` (task đang mở từ lượt trước) → đưa vào `RouterInput` (§5.5: task sống xuyên lượt).
- Ghi `Turn`/`Task`/`Citation` sau mỗi lượt (phục vụ Trace, flywheel, multi-turn).
- Đọc `BotVersion` (rollout_stage, runtime_limits, policy_rules) — hiện đang là hằng số Python trong `seed_data/`, không phải DB row.

### 2 hướng xử lý

| Hướng | Mô tả | Đánh đổi |
|---|---|---|
| **(a) DB thật** | Chọn Postgres (đã có sẵn container trong `docker-compose.yml`, dùng chung instance với service Java khác qua schema riêng của ai-service — hoặc DB riêng, cần quyết định) + tầng persistence tối thiểu (asyncpg/SQLAlchemy — cần chọn) trước khi code `orchestrator.py`. | Đúng lâu dài, nhưng thêm 1 quyết định kỹ thuật + hạ tầng mới trước khi vào việc chính (Orchestrator). Trì hoãn tiến độ M3.1. |
| **(b) Hoãn persistence (đề xuất)** | Giữ `Turn`/`Task` chỉ tồn tại trong bộ nhớ (biến Python) suốt 1 lượt xử lý — không ghi DB. Hợp lý vì 3 use case INFO của M3.1 **không cần** `NEEDS_INFO` xuyên lượt (không có track read/action ở M3.1, không có action nhiều bước). `open_tasks` truyền vào Router luôn là `[]` (M3.1 không có task nào sống xuyên lượt để tra). | Không chứng minh được nhánh multi-turn (đã biết trước — đúng giới hạn ghi trong `design-criteria.md §10`: shadow mode/M3.1 vốn không test được nhánh này). Phải quay lại làm persistence thật ở M3.2 (Read) — lúc đó `Task` cần tồn tại thật để tra cứu tiếp. |

**Đề xuất: (b)** — khớp đúng phạm vi hẹp "1 use case INFO, chạy hết pipeline" đã chốt cho M3.1 (`Milestone.md` mục 3, gạch đầu dòng 1). Ghi rõ đây là giới hạn có chủ đích, không phải bị quên — persistence thật là việc bắt buộc phải làm trước khi bắt đầu M3.2, không phải "để đó".

**✅ Chốt (2026-08-18): hướng (b), với 1 điều chỉnh cho `BotVersion`.** Turn/Task/Citation hoãn đúng như đề xuất — `open_tasks=[]`, không ghi DB. Nhưng `BotVersion` (rollout_stage/runtime_limits/policy_rules) **không rải hằng số trực tiếp trong `orchestrator.py`** — tạo `seed_data/demo_bot_version.py` (cùng pattern `demo_tenant.py`/`confidence_thresholds.py` đã có) + `app/bot_version.py::get_active_bot_version(tenant_id)` làm ranh giới duy nhất Orchestrator gọi tới. Lý do: khi M3.2 cần Postgres thật, chỉ sửa **bên trong** `get_active_bot_version()`, không đụng `orchestrator.py` — tránh đúng rủi ro "phải viết lại lúc có persistence thật" mà hướng (a) muốn né, nhưng không phải trả giá hạ tầng DB ngay bây giờ. `app/bot_version.py::visibility_mode_for()` cũng giải quyết luôn câu hỏi "hardcode LIVE ở đâu" (mục 4.2 dưới) theo cùng nguyên tắc này.

---

## 2. Phạm vi Phase 4 — nhắc lại để không lẫn

Chỉ ghép **track INFO** (use case #1-3, §4.4 Retrieval) thành 1 lượt chạy thật — **không phải** track Read/Action (§4.5, use case #4-8, thuộc M3.2/M3.3, chưa có build-plan chi tiết). Sequence diagram tham chiếu: `api-contract-v0.1.md §1`.

```
message-service --publish--> Redis (conversation:last-message-topic)
Redis --subscribe--> ai-service
ai-service: lọc senderType != CUSTOMER -> drop
ai-service --GET /conversations/{id}--> conversation-service (contactId, status, channelType)
ai-service --GET /contacts/{contactId}--> contact-service (tenantId — PHẢI đối chiếu tenant, §0.2/§3.1)
ai-service (nội bộ): Guardrail Pre -> Router(+Coverage) -> Retrieval -> Guardrail Mid -> Generation -> Verify(A+B+C) -> Policy -> Assembler
ai-service --POST /messages--> message-service (BOT, direction theo visibility_mode)
[nếu cạn thang leo + visibility_mode=LIVE] ai-service --PATCH .../status--> conversation-service (chuyển PENDING_AGENT)
```

---

## 3. Kế hoạch chi tiết theo task

### 4.0 (mới) — Quyết định persistence

Chốt hướng (a)/(b) ở mục 1. Nếu (b): ghi quyết định vào `Milestone.md`, không cần code gì thêm ở bước này.

**✅ Xong (2026-08-18)** — hướng (b) + `app/bot_version.py` (xem mục 1). Chưa ghi vào `Milestone.md` riêng — quyết định đã note đủ tại mục 1 file này, `Milestone.md` trỏ về đây thay vì lặp lại.

---

### Giai đoạn B (đã hoãn từ `code-organization-refactor-v0.1.md`) — gộp vào đây

**Lý do gộp:** `main.py` hiện chỉ có `/health`, chưa có `lifespan`. Task 4.1 (Redis subscriber) là lý do đầu tiên THẬT SỰ cần `lifespan` (khởi động subscriber lúc app start, huỷ lúc shutdown) — làm cùng lúc chuẩn hoá vòng đời client (Qdrant/OpenSearch/Mongo/httpx dùng chung) đỡ phải sửa `main.py` 2 lần.

| # | Việc | File | Chi tiết |
|---|---|---|---|
| B.1 | `lifespan` context manager | `app/main.py` | Tạo `httpx.AsyncClient` dùng chung (`app.state.http_client`), khởi động task Redis subscriber (4.1), lưu handle để huỷ lúc shutdown (`.cancel()` + `await task`). |
| B.2 | Qdrant/OpenSearch/Mongo client chuyển vào `lifespan` | `app/clients/qdrant.py`, `opensearch.py`, `app/clients/trace.py` | Không tạo lúc import module nữa — tạo trong `lifespan`, đóng lúc shutdown. Cần đổi cách các hàm `search()`/`emit()` lấy client (tham số hoặc `app.state`) — quyết định cụ thể lúc code. |
| B.3 | `llm_gateway.py`/`external_services.py` dùng chung `http_client` | `app/clients/llm_gateway.py`, `external_services.py` | Thay `async with httpx.AsyncClient(...)` (tạo mới mỗi lần gọi) bằng client dùng chung từ B.1. |

**Rủi ro đã biết:** phải sửa lại `tests/integration/*` — hiện import trực tiếp `qc.client`/`osc.client` ở cấp module, cần đổi sang fixture khởi tạo/dọn riêng cho test. Chấp nhận được vì đằng nào cũng phải làm 1 lần.

**✅ Xong (2026-08-18) — B.1/B.3 đúng như kế hoạch, B.2 thu hẹp phạm vi có chủ đích.** B.1: `lifespan` trong `app/main.py`, khởi động `redis_subscriber.run()` làm background task, huỷ + đóng mọi client lúc shutdown. B.3: `app/clients/http.py` mới, 1 `httpx.AsyncClient` module-level dùng chung cho `external_services.py` + `llm_gateway.py` (không còn `async with httpx.AsyncClient(...)` mở mới mỗi lời gọi). **B.2 đổi so với kế hoạch:** không chuyển việc *tạo* client Qdrant/OpenSearch/Mongo vào `lifespan`/`app.state` — vẫn tạo ở module level như cũ (Phase 0/2), chỉ thêm `close()` cho cả 3 gọi từ `lifespan` lúc shutdown. Lý do: `AsyncQdrantClient`/`AsyncOpenSearch`/`AsyncMongoClient` đều **không mở connection lúc construct** (lazy-connect thật, không phải giả định) — vấn đề thật duy nhất là thiếu bước đóng, không phải thời điểm tạo. Đổi sang `app.state` sẽ phải thread nó qua toàn bộ chuỗi Redis subscriber → orchestrator → pipeline module (không chạy trong 1 request handler FastAPI, không có `app.state` sẵn) — rủi ro/công sức không tương xứng với lợi ích, và giữ nguyên `qc.client`/`osc.client` module-level cũng tránh phải sửa `tests/integration/*` như rủi ro đã liệt kê ở trên. Không đổi shape `search()`/`emit()` — vẫn nhận tham số như cũ, không nhận `app.state`.

---

### 4.1 — Redis subscriber

| Mục | Nội dung |
|---|---|
| File | `app/clients/redis_subscriber.py` |
| Input | Topic `conversation:last-message-topic` (api-contract §2.1), payload `{conversationId, content, senderType, sentAt, reply?}` — **không có `id` của message** (gap #1 đã đóng ở message-service, cần xác nhận payload thật đã có `id` chưa lúc code). |
| Việc cần làm | (1) Subscribe topic qua `redis` package (đã có trong `requirements.txt`, chưa dùng). (2) Lọc `senderType == "CUSTOMER"` — bắt buộc, không tuỳ chọn (§2.1 rule 1, chặn bot tự kích hoạt lại chính nó). (3) Debounce/coalesce theo `conversationId`, cửa sổ vài giây (§5.6) — nhiều tin liên tiếp gộp thành 1 lượt xử lý. |
| Quyết định cần chốt lúc code | Độ dài cửa sổ debounce cụ thể (design-criteria không cho số chính xác, chỉ nói "vài giây") — đề xuất 3-5s, chốt lúc code. Cách coalesce nhiều tin (nối bằng gì — xuống dòng? khoảng trắng?) — chưa có trong hợp đồng, tự quyết định hợp lý lúc code. |
| Test | Unit test debounce logic (giả lập nhiều event đến gần nhau, xác nhận gộp đúng cách + đúng cửa sổ thời gian) — không cần Redis thật cho phần logic thuần; cần Redis thật (đã có trong `docker-compose.yml`) cho test tích hợp subscribe thật. |

**✅ Xong (2026-08-18)** — payload thật đã có `id`/`senderId` (`internal/dto/message_event.go` xác nhận trực tiếp, gap #1 coi như đóng, không cần workaround §2.1(b)). Cửa sổ debounce chốt **4s**, nối nhiều tin bằng `\n`. `Debouncer` tách hẳn khỏi vòng lặp pubsub thật (`run()`) — test thuần bằng `asyncio.sleep` với cửa sổ ngắn (0.05s), không cần Redis thật, 9 test trong `tests/unit/test_redis_subscriber.py` (bao gồm: coalesce đúng thứ tự, timer thật sự bị reset mỗi khi có tin mới chứ không phải batch cố định, nhiều conversation không lẫn nhau, `flush()`/`aclose()` thủ công, exception trong handler không làm vỡ task nền).

---

### 4.2 — Orchestrator

| Mục | Nội dung |
|---|---|
| File | `app/orchestrator.py` (mới) |
| Input | Event đã lọc/debounce từ 4.1 |
| Trình tự (theo §1 sequence diagram + §4 api-contract) | 1. `GET /conversations/{id}` (§3.2) — lấy `contactId`, `status`.<br>2. `GET /contacts/{contactId}` (§3.1) — lấy `tenantId`, **đối chiếu tenant** (§0.2 — ai-service tự chịu trách nhiệm, không tin endpoint tự lọc).<br>3. Guardrail Pre (§4.1, đã code) — không đạt → nhánh escalate thẳng.<br>4. Router.route() + Router.check_coverage() (§4.2, đã code) — cần `RouterInput` đầy đủ: `router_examples`/`tool_param_schemas` lấy từ `seed_data/tools_mock.py` (M3.1 chưa có DB config-plane), `open_tasks=[]` (quyết định mục 1, hướng b), `bot_version_id` — cần 1 giá trị cố định cho tenant demo (`seed_data/demo_tenant.py`, có thể cần thêm hằng số `DEMO_BOT_VERSION_ID`).<br>5. Với mỗi task track=info: Retrieval (§4.4, đã code) → Guardrail Mid (§4.4a, đã code) → Generation (§4.4b, đã code).<br>6. Verify Tier A (đã code, thuần) + Tier B (đã code, per-sentence, chạy đồng thời) + Tier C (đã code, cần `threshold` từ `seed_data/confidence_thresholds.py`).<br>7. Policy check pre + post (§4.7, đã code, luôn `ALLOW` ở v0.1).<br>8. Assembler (§4.9, đã code) — ghép câu trả lời cuối.<br>9. Escalation ladder (§4.8, đã code) nếu bất kỳ gate nào ở trên không đạt.<br>10. `POST /messages` (§3.5) gửi câu trả lời — `direction` theo `visibility_mode` (LIVE→OUTBOUND, SHADOW→INTERNAL). |
| Quyết định cần chốt lúc code | `visibility_mode` của lượt lấy từ đâu — M3.1 chưa có `BotVersion.rollout_stage` thật (chưa persistence), có thể hardcode `LIVE` cho mục đích test M3.1 (chạy thật, thấy kết quả ngay), chuyển sang đọc từ config thật khi có persistence (M4 mới thật sự cần SHADOW). Cần bạn xác nhận hardcode `LIVE` có ổn cho giai đoạn test này không. |
| Test | Unit test cho phần điều phối logic (mock từng module con). Integration test end-to-end: giả lập 1 message qua Redis thật, xác nhận có câu trả lời gửi qua message-service thật — đây chính là tiêu chí xong của `build-plan-v0.1.md` Phase 5 ("1 use case INFO, chạy hết pipeline"). |

**✅ Xong (2026-08-18).** `visibility_mode` **không hardcode literal** — `app/bot_version.py::visibility_mode_for(rollout_stage)` áp đúng bảng ánh xạ schema §3.1.1; `seed_data/demo_bot_version.py` đặt `rollout_stage=LIMITED` (→ `LIVE`) cho demo, đổi 1 dòng sang `SHADOW` để test nhánh đó, không sửa `orchestrator.py`. `DEMO_BOT_VERSION_ID` thêm vào `seed_data/demo_bot_version.py` như dự kiến.

**Gap phát hiện lúc wiring (ngoài phạm vi doc gốc, không phải quyết định — phát hiện thật khi đọc code):** `GET /conversations/{id}` (`ConversationController.java`) và `GET /contacts/{id}` (`ContactController.java`) giờ **bắt buộc** header `X-Tenant-Id` (`@RequestHeader`, không có `required=false`) — thêm bởi auth work multi-tenant trên nhánh `dev`, merge vào nhánh này ở `86d75bf`, **sau khi** `api-contract-v0.1.md` được viết (doc đó ghi rõ "không có tenant header"). Điều này phá đúng trình tự §1 sequence diagram: doc thiết kế gọi conversation trước để **suy ra** tenant qua contact, nhưng giờ conversation lại đòi biết tenant trước — vòng lặp con gà quả trứng.
Xử lý: vì v0.1 chỉ có đúng 1 tenant demo cố định (scope-v0.1.md §5, `DEMO_TENANT_ID`), Orchestrator biết tenant **ngay từ đầu**, gửi thẳng `X-Tenant-Id: DEMO_TENANT_ID` ở cả 2 lời gọi — không còn "suy ra" nữa mà là "đã biết trước, server xác nhận lại". Bước tự đối chiếu `tenantId` ở response (§0.2) vẫn giữ nguyên làm lớp phòng vệ thứ 2. **Không tổng quát hoá được cho v0.2 đa tenant** — lúc đó cần platform mở một đường xác thực service-to-service thật (ai-service không có JWT người dùng để trình ra), hoặc event Redis phải mang tenant context trực tiếp trong payload. Ghi nợ kỹ thuật mới, chưa có trong bảng gap `api-contract-v0.1.md §6`.

track=read/action bị Router trả (nếu Router phân loại sai, hoặc khách hỏi lẫn cả câu hỏi tra cứu cá nhân): §4.5 (executor thật) chưa code (M3.2/M3.3) — Orchestrator không giả định nó tồn tại, escalate đúng **task đó** (không phải cả lượt) với lý do `track_{read|action}_not_implemented_v0.1`, task info khác trong cùng lượt vẫn trả lời bình thường.

Test: 8 test unit trong `tests/unit/test_orchestrator.py` (happy path LIVE, SHADOW, sai `Conversation.status` bị bỏ qua đúng cách, tenant mismatch bị chặn, guardrail pre chặn → handoff, track=read escalate task không đụng retrieval, không còn câu nào `SUPPORTED` → escalate, một phần câu `SUPPORTED` → giữ phần đó + câu rào đón). Integration test end-to-end **chưa chạy** — cần Redis/message-service/conversation-service/contact-service thật cùng lúc (session này chỉ có Qdrant/OpenSearch chạy).

---

### 4.3 — Trace wiring

| Mục | Nội dung |
|---|---|
| File | Mọi file `app/pipeline/*.py` + `app/orchestrator.py` |
| Việc cần làm | Sau mỗi bước trong 4.2, gọi `app/clients/trace.py::emit()` với đúng `span_type` (schema §7.1: `GUARDRAIL_PRE, ROUTER, COVERAGE_CHECK, RETRIEVAL, RERANK, GUARDRAIL_MID, GENERATE, ANSWERABILITY, VERIFY_A, VERIFY_B, POLICY_CHECK, ASSEMBLER, TOOL_CALL, RENDER`). |
| Vấn đề | Có nên emit Trace **bên trong** từng module pipeline (vd `verification.py::verify_a` tự gọi `emit`), hay **bên ngoài** ở `orchestrator.py` (orchestrator gọi `verify_a` rồi tự emit)? Ảnh hưởng tới việc mỗi module có tự biết `turn_id`/`task_id`/`bot_version_id` hay không (hiện các hàm pipeline không nhận các id này). Đề xuất: emit ở **orchestrator.py** (module pipeline giữ nguyên thuần, không phụ thuộc Mongo) — nhưng đây là quyết định thiết kế thật, chưa chốt. |
| Test | Integration test xác nhận đủ span cho 1 lượt INFO (đúng số lượng, đúng thứ tự `span_type`) — khớp tiêu chí Phase 5 gốc ("trace đủ span"). |

**✅ Chốt (2026-08-18): emit ở `orchestrator.py`**, đúng đề xuất — module pipeline (`retrieval.py`, `verification.py`, ...) giữ nguyên thuần từ Phase 1-3, không đổi chữ ký hàm, không phụ thuộc Mongo. Cài bằng 1 helper `_traced()` bọc quanh mỗi lời gọi module con, tự tính `latency_ms` + `input_summary`/`output_summary` (dump thẳng Pydantic model).

**2 chỗ gộp span so với hợp đồng gốc §4** (phát hiện lúc code, không phải quyết định trước): `retrieval.run()` (task 2.9) và `assembler.run()` (task 1.2) đều đã là **1 hàm nguyên khối** từ Phase 1/2 — không lộ ranh giới nội bộ giữa search+fusion/rerank (retrieval) hay consistency-check/render (assembler) ra ngoài để Orchestrator emit riêng. Emit 1 span `RETRIEVAL` (không tách `RERANK`) và 1 span `ASSEMBLER` (không tách `RENDER`). Muốn tách lại (vd để đo riêng chi phí Cohere rerank) phải sửa chữ ký 2 hàm đó trước — không làm ở Phase 4 vì rủi ro regression 2 module đã test kỹ ở Phase 1/2, ngoài phạm vi "chỉ ghép track INFO" của Phase 4.

Test tích hợp xác nhận đủ span **chưa chạy** (cùng lý do 4.2 — cần Mongo Atlas + hạ tầng đầy đủ).

---

### 4.4 — Handoff khi cạn thang leo

| Mục | Nội dung |
|---|---|
| File | `app/orchestrator.py` |
| Việc cần làm | Khi `next_rung()` (đã code, task 1.3) trả về `HANDOFF`: đóng gói theo §8.3 (tóm tắt, task+trạng thái, nguồn đã lấy, lý do gate rớt, `bot_version_id`) → gửi qua §3.5 với `direction=INTERNAL` → nếu `visibility_mode=LIVE`, gọi `PATCH /conversations/{id}/status` (§3.3, gap đã đóng — endpoint đã tồn tại) chuyển `PENDING_AGENT`. |
| Phụ thuộc | Cần `external_services.py::update_conversation_status()` (đã có sẵn, đã thêm timeout ở Giai đoạn A) — chỉ cần gọi đúng chỗ. |
| Test | Test ca cạn thang leo (mock mọi gate đều fail) → xác nhận gửi đúng `INTERNAL` + gọi đúng `PATCH status`. |

**✅ Xong (2026-08-18).** Xác nhận thật (không phải giả định từ doc): `ConversationController.java` đã có `PATCH /{id}/status`, body/response đúng y hệt đề xuất ở api-contract §3.3 (`{toStatus, trigger, reason}`, enum `ConversationStatus`/`StateTrigger` khớp từng chữ) — gap #2 `api-contract §6` đóng thật, không phải "coi như đóng". `ALLOWED_STATUS_TRANSITIONS` phía conversation-service hiện chỉ cho phép `BOT_HANDLED → PENDING_AGENT` — đúng khớp use case duy nhất Phase 4 cần.

**1 điều chỉnh phạm vi so với kế hoạch:** handoff là quyết định **theo lượt** (mọi task info trong lượt đều escalate) chứ không phải theo từng task riêng lẻ — nếu lượt có nhiều task và chỉ một phần escalate, phần còn lại vẫn trả lời bình thường, task escalate được liệt vào `uncovered_spans` của Assembler thay vì kích một gói bàn giao riêng. Hợp lý cho phạm vi M3.1 (mỗi use case #1-3 vốn là 1 câu hỏi/1 task); cần xem lại nếu M3.2/M3.3 đưa vào turn nhiều-task thật sự phổ biến.

---

## 4. Thứ tự đề xuất

```
4.0 (quyết định persistence — cần xác nhận)
  ↓
Giai đoạn B (lifespan main.py, gộp cùng lúc)
  ↓
4.1 (Redis subscriber, dùng lifespan từ B)
  ↓
4.2 (Orchestrator — phần việc lớn nhất)
  ↓
4.3 (Trace wiring — làm cùng lúc viết 4.2, không tách rời được về mặt thực tế)
  ↓
4.4 (Handoff)
```

**Việc cần bạn xác nhận trước khi bắt đầu code — đã xác nhận (2026-08-18):**
1. Persistence: hoãn theo hướng (b) — **đúng, xác nhận**, cộng thêm `app/bot_version.py` làm ranh giới cho `BotVersion` (mục 1).
2. `visibility_mode` hardcode `LIVE` cho M3.1 — **không hardcode literal**, suy ra từ `rollout_stage` qua `app/bot_version.py::visibility_mode_for()` (mục 4.2) — tương đương hardcode `LIVE` cho demo (`rollout_stage=LIMITED`) nhưng không phải sửa `orchestrator.py` để đổi sang SHADOW.
3. Vị trí gọi `trace.emit()` — **tập trung ở `orchestrator.py`** (mục 4.3), đúng đề xuất.

**Phát sinh ngoài 3 câu hỏi trên, phát hiện lúc code (không phải quyết định trước, xem chi tiết ở mục 4.2):** `GET /conversations/{id}` và `GET /contacts/{id}` giờ bắt buộc header `X-Tenant-Id` — api-contract-v0.1.md viết trước khi việc này được thêm vào (nhánh `dev` merge sau). Xử lý cho v0.1 (1 tenant demo cố định): biết tenant trước, không suy ra giữa chừng. Không tổng quát hoá được cho v0.2.
