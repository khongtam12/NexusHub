# Roadmap & trạng thái — view tổng hợp

> Không phải tài liệu thiết kế mới — đây là **view gộp** giữa [`Milestone.md`](./Milestone.md) (tầm nhìn cột mốc), [`build-plan-v0.1.md`](./build-plan-v0.1.md) (chi tiết code) và [`gap-remediation-plan-v0.1.md`](../ops/gap-remediation-plan-v0.1.md) (trạng thái chặn ở service ngoài), để trả lời nhanh "đang ở đâu, tiếp theo làm gì, cái gì đang chặn" mà không phải mở cả 3 file.
>
> **Cập nhật khi nào:** mỗi lần một milestone/phase đổi trạng thái, hoặc một blocker được mở/đóng. Không lặp lại chi tiết kỹ thuật đã có ở 3 file trên — chỉ trỏ sang.
>
> **Cập nhật 2026-08-26.** Trước đó file này dừng ở 18/08 và bỏ trống toàn bộ nhánh Knowledge Hub — ai đọc sẽ kết luận hệ thống đứng yên từ M3.1, trong khi thực tế đã chạy thêm Epic 2/3/4/5.1 + B0/B1. Đã thêm: hàng **M3½** ở §1, mục **§2b** (chi tiết theo Epic), blocker **#17–#22** (6 blocker đang mở, trước đó bảng chỉ có blocker đã đóng), và các quyết định mới ở §4. Phạm vi hệ thống sau khi đổi là [`../spec/scope-v0.2.md`](../spec/scope-v0.2.md) — không còn là `scope-v0.1.md`.

---

## 1. Bảng trạng thái Milestone

| Milestone | Trạng thái | Nguồn chi tiết | Ghi chú |
|---|---|---|---|
| **M1** — Thiết kế (scope/schema/api-contract, chọn công nghệ, chọn verifier) | ✅ Xong (2026-08-09) | `spec/*`, `Milestone.md` mục 1a/1b/1c | Nền tảng cho mọi bước sau |
| **M2** — Nội dung demo (KB, tool mock, few-shot, ngưỡng) | ✅ Xong (2026-08-18) | `Milestone.md` mục 2 | `seed_data/` — 3 KB doc, 5 tool mock, few-shot, ngưỡng. Chưa nạp vào Qdrant/OpenSearch (đó là task 2.4) |
| **M3.1** — INFO use case, chạy hết pipeline | ✅ **Tiêu chí gốc đạt (2026-08-18)** — chạy thật end-to-end, có phản hồi BOT đúng nội dung + đủ span trace | `build-plan-v0.1.md` Phase 1→5 | Xem §2 bên dưới. Còn lại là mở rộng (use case #2/#3, nhánh handoff thật, 5.3 ACL test qua Orchestrator), không phải điều kiện chặn |
| **M3.2** — Read tier 0 (use case #4–6) | ⬜ **Chưa bắt đầu** (xác nhận lại 2026-08-26) | `Milestone.md` mục 3.2 | Bị hoãn bởi nhánh Knowledge Hub (hàng M3½ dưới). Build-plan chi tiết vẫn chưa viết — và **không nên viết trước** khi chốt persistence, vì Read tier 0 cần bảng `Task` tồn tại thật |
| **M3.3** — Action tier 1 (use case #7–8) | ⬜ Chưa có build-plan chi tiết | `Milestone.md` mục 3.3 | Viết build-plan riêng khi M3.2 xong |
| **M3.4** — Đa-task trong 1 lượt | ⬜ Chưa có build-plan chi tiết | `Milestone.md` mục 3.4 | Test thật Coverage Check + Assembler lần đầu |
| **M3.5** — Tích hợp thật 4 service ngoài | ⚠️ Một phần đã kéo vào M3.1 | `Milestone.md` mục 3.5 | Client thật (`external_services.py`) đã có từ Phase 0 — không phải mock-rồi-thay-sau như Milestone.md mô tả thô. Không mâu thuẫn, chỉ là build-plan chi tiết hơn. **Từ 2026-08-20 có service ngoài thứ 5:** knowledge-service (`spec/api-contract-v0.1.md §3.7`) |
| **M3½** — Nhánh Knowledge Hub (Epic 2, 3, 4, 5.1 + B0, B1) | ✅ Chạy thật (2026-08-20 → 26) | `Milestone.md` mục "Milestone 3.5", `spec/scope-v0.2.md`, §2b dưới | ⚠️ **Cảnh báo trùng số:** `Milestone.md` đặt tên khối này là "Milestone 3.5", trùng với hàng **M3.5** ngay trên (vốn là *mục 5 của Milestone 3*). Ở file này gọi **M3½** để không lẫn — hai thứ hoàn toàn khác nhau |
| **M4** — Shadow mode & hiệu chuẩn lần đầu | ⬜ Chờ M3 xong hết — **và vẫn bị chặn đúng thứ đã chặn từ đầu** | `Milestone.md` mục 4, `spec/scope-v0.2.md §7` | `FeedbackSignal` hiện **0 dòng code**. M3½ mở rộng chiều rộng, không gỡ nút này. Ứng viên nhãn rẻ nhất đang có: agent chấp nhận/sửa/bỏ gợi ý Copilot (`api-contract-v0.1.md §4.10`) |
| **M5** — Rollout thật (LIMITED → EXPANDED) | ⬜ | `Milestone.md` mục 5 | |
| **M6** — v0.2 (Tier 2/3, Saga, DAG thật, connector thật) | ⬜ Ngoài phạm vi hiện tại | `Milestone.md` mục 6, `schema-v0.1.md` §10 | |

---

## 2. M3.1 — chi tiết theo phase (`build-plan-v0.1.md`)

| Phase | Trạng thái | Phụ thuộc hạ tầng | Blocker hiện tại |
|---|---|---|---|
| Phase 0 — Scaffold | ✅ Xong | — | — |
| Phase 1 — Tất định (verify A, assembler check, escalation ladder, policy, guardrail pre/mid) | ✅ Xong (2026-08-18) — 6/6, 38 test pass | Không cần gì ngoài | Không có |
| Phase 2 — Nạp tri thức + Retrieval | ✅ Xong (2026-08-18) — 9/9, 67 test pass (53 unit + 14 tích hợp) | Qdrant + OpenSearch có dữ liệu | Không có |
| Phase 3 — Gọi LLM thật (Router, Generation, Verify B/C) | 🔨 6.9/7 — 6/7 xong hoàn toàn, 3.6 (Verify B) code xong nhưng 3 test chưa xác nhận lại được (quota Gemini cạn hôm nay) | API key Gemini/OpenAI (đã có, đã test) | Không còn chặn kiến trúc — chỉ chờ quota Gemini reset để xác nhận lại 3.6 |
| Phase 4 — Orchestrator (ghép 1 lượt thật) | ✅ Xong, đã chạy thật (2026-08-18) — B + 4.1 + 4.2 + 4.3 + 4.4 | Redis, 4 service ngoài, Mongo Atlas (cho Trace) — tất cả đã chạy thật, trừ `channel-service` (dormant v0.1, không cần) | Không có blocker kiến trúc. Gap còn ghi nợ (không chặn v0.1, chặn v0.2 đa tenant): `X-Tenant-Id` bắt buộc trên `GET /conversations|contacts/{id}`, xem `phase4-orchestrator-plan-v0.1.md` mục 4.2 |
| Phase 5 — Test end-to-end, hoàn tất M3.1 | ✅ **5.1/5.2 xong, chạy thật (2026-08-18)** — có phản hồi BOT đúng, đủ 12 span trace. 5.3 mới có test per-module (Phase 2), chưa có test ACL qua Orchestrator | Toàn bộ phase trên | Không có blocker — 3 bug thật phát hiện lúc chạy đều đã sửa (chi tiết → `build-plan-v0.1.md` Phase 5, task 5.2) |

~~**Điểm vào ngay bây giờ:** không còn việc chặn M3.1. Việc mở rộng nếu muốn: test use case #2/#3 (webhook, prorate — cùng hạ tầng đã chạy), nhánh handoff thật (mock mọi gate fail), 5.3 ACL-leak qua Orchestrator (2 tenant), hoặc bắt đầu M3.2 (Read tier 0).~~ *(đúng tại 2026-08-18; việc thực tế đã rẽ sang nhánh Knowledge Hub — xem §2b)*

**Điểm vào ngay bây giờ (2026-08-26):** M3½ đã đóng, nên chỗ đứng hiện tại là một **ngã ba có thứ tự đúng**, không phải một danh sách việc song song:

1. **Chốt persistence** (`spec/persistence-plan-v0.1.md` — chưa viết). Đây là quyết định 4.0 đã cố ý hoãn ở `phase4-orchestrator-plan-v0.1.md §1` và giờ đến hạn: nó chặn M3.2, chặn multi-turn, chặn hiệu chuẩn, chặn eval — nhiều hơn mọi thứ khác cộng lại. Mọi việc dưới đây đều rẻ hơn nếu làm sau nó.
2. **Thu nhãn** (`spec/feedback-calibration-plan-v0.1.md` — chưa viết). Không có nhãn thì M4 không thể bắt đầu, và mọi ngưỡng hiện tại (`0.65`, `0.75`) vẫn là số chọn tay.
3. **5.3 ACL-leak qua Orchestrator, 2 tenant.** Nợ từ 18/08, nhưng từ 21/08 **nặng hơn hẳn**: quyết định 3.5d đã *nới* ACL (thêm `INTERNAL`) mà không có ca test nào bảo vệ. Đây là loại "trượt = chặn ship tuyệt đối" (`design-criteria §9.3`).
4. Còn lại là mở rộng, không chặn ai: use case #2/#3, nhánh handoff thật, M3.2 (Read tier 0 — nhưng chờ mục 1).

**Cách khởi động lại đúng thứ tự nếu tắt máy** (không cần toàn bộ `docker compose up`, chỉ service liên quan track INFO): `postgres` → `redis` → `rabbitmq` → `contact-service` → `conversation-service` → `message-service` → `knowledge-service` (từ 2026-08-20 — thiếu nó thì subscriber RabbitMQ vẫn chạy nhưng `fetch_content()` lỗi, đồng bộ tri thức đứng im) → `qdrant`/`opensearch` (nếu chưa chạy) → `ai-service` (nhớ `docker compose build ai-service` nếu code đổi từ lần build trước).

**Ghi chú vận hành:** Docker container (Qdrant/OpenSearch) đã tự thoát ít nhất 1 lần giữa phiên làm việc (nghi do máy thiếu RAM lúc tải model reranker — xem blocker #5 đã đóng). Dữ liệu không mất (volume riêng), nhưng cần `docker compose up -d qdrant opensearch` lại nếu thấy connection error khi bắt đầu phiên mới.

---

## 2b. M3½ — nhánh Knowledge Hub, chi tiết theo Epic (2026-08-20 → 26)

> Nhánh này **không có trong lộ trình gốc** và không nằm trong `build-plan-v0.1.md`. Kế hoạch chi tiết của nó nằm ở `<repo>/docs/knowledge/` (ngoài thư mục này — xem mục "Nguồn ngoài" trong [`../README.md`](../README.md)); *quyết định* rút ra thì đã được chuyển về `Milestone.md` mục 3.5 và `spec/`. Bảng này chỉ trả lời "cái gì đã chạy thật".

| Hạng mục | Trạng thái | ai-service làm gì | Code | Hợp đồng |
|---|---|---|---|---|
| **Epic 2** — Đồng bộ nội dung → chỉ mục | ✅ Chạy thật (2026-08-20) | Subscriber RabbitMQ `knowledge.content.changed` → gọi ngược knowledge-service lấy nội dung → chunk → xoá-rồi-nạp-lại vào Qdrant + OpenSearch. Id tất định `uuid5`, không có bảng ánh xạ | `clients/rabbitmq_subscriber.py`, `ingestion/knowledge_sync.py`, `clients/knowledge_service.py` | `api-contract §2.3`, `§3.7`; `schema §5.4` |
| **Epic 3** — Ghi handoff + Gap Detection | ✅ Chạy thật, **chạy tay** (2026-08-20) | Mỗi lần escalate ghi 1 `HandoffRecord`. Job nội bộ chạy oracle test `design-criteria §9.2` trên các handoff chưa xử lý → tạo `ContentGapSuggestion` bên knowledge-service | `clients/analytics_store.py`, `analytics/gap_detection.py` | `api-contract §2.2.3`, `§3.7.2`; `schema §7.3` |
| **Epic 4** — Analytics trích dẫn theo tài liệu | ✅ Chạy thật (2026-08-20) | Mỗi câu trả lời có trích dẫn ghi `CitationRecord`; endpoint gộp theo `document_id` + đếm theo verdict, băm ngược `content_id → document_id` để tra | `clients/analytics_store.py`, `main.py` | `api-contract §2.2.2`; `schema §7.3` |
| **Epic 5.1** — Copilot suggest | ✅ Chạy thật (2026-08-22) | Lối vào **thứ hai**, HTTP đồng bộ cho agent. Module cộng thêm, không sửa `orchestrator.py`. Tái dùng nguyên độ chặt verify A/B/C | `copilot/suggest.py` | `api-contract §2.2.1`; `Milestone.md` 3.5f |
| **B0 / B0.5** — Sửa lỗi đồng bộ chỉ mục + cờ kênh | ✅ (2026-08-21) | Denormalize `fin_enabled`/`copilot_enabled` xuống từng chunk, lọc bằng pre-filter ở cả 2 index. Trước B0.5, bật riêng Copilot = nội dung **không bao giờ** được index (lỗi im lặng) | `ingestion/chunker.py`, `clients/qdrant.py`, `clients/opensearch.py` | `schema §5.2`; `Milestone.md` 3.5c |
| **B0.5c** — Endpoint resync toàn bộ | ✅ (2026-08-21) | Job nội bộ nạp lại toàn tenant sau khi đổi payload chunk — thứ bắt buộc phải có khi id là hash chứ không phải bảng | `ingestion/knowledge_sync.py`, `main.py` | `api-contract §2.2.4` |
| **B1.0** — Nới `visibility` sang `INTERNAL` | ⚠️ Xong code, **nợ test** (2026-08-21) | Track khách hàng đọc được cả bài `INTERNAL`; cổng chặn thật chuyển sang cờ kênh | `orchestrator.py` | `Milestone.md` 3.5d — **chưa có ca test ACL nào bảo vệ**, xem blocker #17 |
| **B1.4** — Hiệu lực theo thời gian cấp nội dung | ✅ (2026-08-21) | `effective_from`/`effective_to` lọc ngay tại tầng index, không fetch-rồi-lọc | `clients/qdrant.py`, `clients/opensearch.py` | `api-contract §6.1` (nguyên tắc pre-filter) |
| **Epic 6** — Đồng bộ nguồn ngoài | ⬜ Chưa bắt đầu | — | — | `docs/knowledge/knowledge-epic6-external-sync-plan-v0.1.md` |
| **B2, F1–F8** — Tìm kiếm nội dung, toàn bộ frontend | — | **Không thuộc ai-service** (knowledge-service Java + web). Liệt kê để biết ranh giới, không phải để theo dõi ở đây | — | `docs/knowledge/` |

**Cái gì nhánh này KHÔNG làm** (nói thẳng để không tự lừa mình): không tiến được mét nào trên M3.2/M3.3/M3.4, không thu được nhãn nào cho M4, không đóng được quyết định persistence. Nó mở rộng *chiều rộng* — thêm người dùng (agent), thêm nguồn tri thức thật, thêm 3 mắt xích đầu của flywheel `design-criteria §9.1` — chứ không tiến trên *chiều sâu* của lộ trình gốc. Phạm vi sau khi đổi: `spec/scope-v0.2.md`.

---

## 3. Blocker — hiện tại & lịch sử

| # | Blocker | Chặn cái gì | Ai xử lý | Trạng thái |
|---|---|---|---|---|
| 1 | MongoDB Atlas TLS handshake lỗi (Network Access List) | Phase 4.3 (Trace wiring) → tiêu chí xong Phase 5 ("đủ span trace") | Bạn (Atlas console, ngoài code) | ✅ Đã đóng (2026-08-18) |
| 2 | Docker Desktop chưa chạy (`docker ps` báo không kết nối được daemon) | build-plan Phase 2 task 2.4/2.5/2.6/2.9 — cần Qdrant + OpenSearch thật để nạp/tìm dữ liệu | Bạn (khởi động Docker Desktop) | ✅ Đã đóng (2026-08-18) — đã khởi động, `docker compose up -d qdrant opensearch` chạy healthy |
| 3 | `GEMINI_API_KEY` + `OPENAI_API_KEY` thiếu trong `.env` | Task 2.4 (embedding thật khi seed KB), 2.9 (embedding câu hỏi lúc retrieval); Phase 3 toàn bộ (Router/Generation/Verify B cần LLM thật) | — | ✅ Đã đóng (2026-08-18) — lấy lại key cũ từ `D:\KLTN\DATN-TT\deskbot-ai-core\.env` (bạn xác nhận dùng lại được). Đã test thật: key hoạt động (HTTP 200), và 2 model đã chốt trước đó đều tồn tại trên tài khoản — `gemini-embedding-001` ✅, `gpt-5-mini` ✅. **Không copy** `GEMINI_MODEL=gemini-2.5-flash`/`OPENAI_MODEL=gpt-5-nano` từ file đó — verifier đã chốt cứng `gpt-5-mini` (không phải `gpt-5-nano`); model Gemini cụ thể cho generator chưa chốt tên chính xác, để quyết định lúc code task 3.3, không suy đoán trước. `ANTHROPIC_API_KEY` vẫn thiếu nhưng không chặn gì — reserved/unused ở v0.1 (Milestone.md 1b). |
| 4 | `MONGO_URI_AI_SERVICE` thiếu trong `.env` | Phase 4.3 (Trace wiring) | — | ✅ Đã đóng (2026-08-18) — dùng lại chính user Mongo Atlas của `MONGO_URI_MESSAGE`, chỉ đổi tên database sang `ai_service_trace_db`. Test ghi/đọc/dọn thật xác nhận user hiện tại có quyền `readWriteAnyDatabase` — **không cần xin chủ Atlas**, database tự tạo khi ghi lần đầu. Tiện thể sửa 1 bug: `app/config.py` field `mongo_uri_trace` trước đó không có alias nên không đọc được biến `MONGO_URI_AI_SERVICE` (lệch tên so với `.env.example`) — đã thêm `validation_alias`. |

| 5 | Máy dev chỉ có **7.7GB RAM tổng, ~1.3GB trống** — load `BAAI/bge-reranker-v2-m3` (2.1GB safetensors) qua `transformers` **segfault** (exit 139), kể cả với `low_cpu_mem_usage=True` + `dtype=float16` | Task 2.9 (Retrieval hoàn chỉnh — bước rerank) | Bạn (đồng ý đổi sang cloud) | ✅ Đã đóng (2026-08-18) — đổi quyết định 2.8 sang Cohere Rerank API (`rerank-v4.0-pro`), dùng lại `COHERE_API_KEY` cũ từ `deskbot-ai-core`. Chi tiết → `Milestone.md` mục 1d. `torch`/`transformers` đã gỡ khỏi venv (không cần nữa). |
| 6 | Docker container Qdrant/OpenSearch tự thoát giữa phiên (nghi do máy thiếu RAM lúc tải thử model reranker) | Mọi task cần Qdrant/OpenSearch | — | ✅ Đã đóng (2026-08-18) — khởi động lại (`docker compose up -d qdrant opensearch`), dữ liệu còn nguyên (volume riêng, không mất khi container restart) |

| 7 | Quota Gemini `generateContent` free-tier: **20 request/ngày cho mỗi model** (`GenerateRequestsPerDayPerProjectPerModel-FreeTier`, xác nhận từ chính body lỗi 429, không phải đoán) | Trước: chặn Router (3.2) + Generation (3.5). Sau khi hoán đổi provider (dưới): chỉ còn Verify B (3.6) dùng Gemini, và quota hôm nay đã cạn sẵn lúc test 3.2/Generation trước đó | Đã xử lý bằng hoán đổi provider — xem ghi chú dưới. Còn 1 việc chờ: xác nhận lại `verify_b` thật khi quota reset (~24h) hoặc bật billing | ✅ Đã đóng bằng thay đổi kiến trúc (2026-08-18), 3 test `verify_b` chưa xác nhận lại được do quota hôm nay đã cạn — không phải bug |
| 8 | `GET /conversations/{id}` và `GET /contacts/{id}` giờ bắt buộc header `X-Tenant-Id` (`@RequestHeader`, không optional) — thêm bởi auth work nhánh `dev`, merge vào sau khi `api-contract-v0.1.md` được viết (doc đó ghi "không có tenant header") | Phase 4.2 — phá trình tự "suy tenant qua contact" mà doc mô tả (chicken-and-egg: conversation đòi biết tenant trước khi trả về contactId để tra tenant) | ai-service tự xử — xem `phase4-orchestrator-plan-v0.1.md` mục 4.2 | ✅ Đã xử lý cho v0.1 (2026-08-18) — 1 tenant demo cố định nên biết tenant ngay từ đầu, không cần suy ra giữa chừng. **Không đóng cho v0.2** — cần platform mở đường xác thực service-to-service thật khi có nhiều tenant |
| 9 | Cuối phiên trước, mọi service Java/Go (`docker compose up`) đã dừng — chỉ Qdrant/OpenSearch còn chạy | Phase 5 (integration test end-to-end) không chạy được ngay | Bạn — `docker compose up -d` lại toàn bộ | ✅ Đã đóng (2026-08-18) — khởi động từng service liên quan 1 lần lượt (không cần toàn bộ), xem `build-plan-v0.1.md` Phase 5 task 5.2 |
| 10 | `Dockerfile` (ai-service) chỉ `COPY app ./app`, thiếu `COPY seed_data ./seed_data` | Container crash ngay lúc import — `orchestrator.py`/`bot_version.py` import `seed_data.*` ở cấp module. Chưa lộ ra trước đó vì mọi test Phase 0-3 chạy qua venv trực tiếp (cwd = ai-service root, `seed_data` sẵn là sibling của `app`), chưa ai từng build+chạy `ai-service` thật trong Docker | ai-service tự sửa | ✅ Đã đóng (2026-08-18) — thêm dòng `COPY seed_data ./seed_data` |
| 11 | `docker-compose.yml` thiếu biến `COHERE_API_KEY` cho service `ai-service` (có `GEMINI/OPENAI/ANTHROPIC` nhưng quên `COHERE` — thêm reranker Cohere ở task 2.8 nhưng chưa cập nhật compose) | Rerank lỗi `httpx.LocalProtocolError: Illegal header value b'Bearer '` (header rỗng) — chặn toàn bộ Retrieval khi chạy trong container | ai-service tự sửa | ✅ Đã đóng (2026-08-18) — thêm `COHERE_API_KEY: ${COHERE_API_KEY}` |
| 12 | **Bug logic thật trong `Debouncer.flush()`** (`app/clients/redis_subscriber.py`, task 4.1) — flush tự động (đường timer bình thường, không phải flush thủ công) gọi `pending.task.cancel()` trên chính task đang thực thi nó, tự cancel chính mình | `handle_turn()` bị `CancelledError` ngay ở suspension point HTTP/LLM đầu tiên — im lặng hoàn toàn, không log, không reply, không lỗi hiển thị ở đâu cả. 87 unit test không bắt được (mock không có `await` thật nên cancel không kịp deliver) | ai-service tự sửa, phát hiện lúc chạy thật (không đoán được từ đọc code) | ✅ Đã đóng (2026-08-18) — chỉ cancel khi `pending.task is not asyncio.current_task()`. Thêm test regression xác nhận fail trước khi sửa, pass sau khi sửa (verify thủ công bằng revert tạm) |
| 13 | `logging.basicConfig()` (`app/main.py`) đặt sau import `app.clients.*`/`app.orchestrator` — 1 thư viện (qdrant-client/opensearch-py/pymongo) tự thêm root handler lúc import ở WARNING, khiến `basicConfig()` gọi sau thành no-op hoàn toàn | Mọi `logger.info(...)` trong `orchestrator.py` (lý do escalate) im lặng tuyệt đối — chỉ phát hiện bằng `docker exec` debug trực tiếp `logging.root.handlers`/`.level`, không thấy được từ đọc code hay từ hành vi bên ngoài (bot vẫn trả lời đúng, chỉ là không có log) | ai-service tự sửa | ✅ Đã đóng (2026-08-18) — chuyển `basicConfig()` lên dòng đầu file, trước mọi import khác. Chi tiết → `code-organization-refactor-v0.1.md` Giai đoạn E.1 |
| 14 | **Rò API key ra log** — hệ quả trực tiếp của #13: bật INFO global cũng bật log request mặc định của `httpx` (log nguyên URL kể cả query string); Gemini nhận key qua `?key=...` chứ không phải header → mỗi lời gọi Gemini in thẳng API key plaintext vào `docker logs` | Rủi ro bảo mật thật — key đã xuất hiện trong log của phiên làm việc hôm nay (local Docker, không đẩy ra ngoài, nhưng vẫn là exposure thật) | ai-service tự sửa | ✅ Đã đóng (2026-08-18) — `logging.getLogger("httpx").setLevel(logging.WARNING)`, chỉ tắt log của riêng httpx. Chi tiết → `code-organization-refactor-v0.1.md` Giai đoạn E.2. **Cân nhắc:** key hiện tại (dùng lại từ `deskbot-ai-core`) đã lộ ra log cục bộ — không bắt buộc xoay key vì chỉ local, nhưng nên biết |
| 15 | Exception bất ngờ giữa pipeline (không phải gate thất bại) không được escalate — chỉ bị `Debouncer.flush()` log rồi nuốt | Khách hàng im lặng không nhận được gì (không câu trả lời, không cả handoff) nếu Qdrant/OpenSearch/LLM chập chờn giữa lượt | ai-service tự sửa | ✅ Đã đóng (2026-08-18) — tách `_run_pipeline()`, bọc `try/except` trong `handle_turn()` → escalate `reason="unexpected_error"`; bọc riêng từng `_process_info_task()` trong vòng lặp để 1 task lỗi không kéo sập task khác cùng lượt. Chi tiết → `code-organization-refactor-v0.1.md` Giai đoạn E.3 |
| 16 | `/health` luôn báo `ok` kể cả khi Redis subscriber đã crash | Health check/monitoring bị đánh lừa rằng service đang xử lý được tin nhắn trong khi thực ra không | ai-service tự sửa | ✅ Đã đóng (2026-08-18) — `/health` trả `503 {"status":"degraded"}` nếu subscriber task `.done()`. Chưa có auto-restart (đó là Giai đoạn C). Chi tiết → `code-organization-refactor-v0.1.md` Giai đoạn E.4 |
| 17 | **Nới ACL mà không có ca test bảo vệ** — B1.0 (2026-08-21) thêm `INTERNAL` vào `visibility_allowed` của track khách hàng; task 5.3 (ACL-leak 2 tenant qua Orchestrator) vẫn chưa có | M5 (rollout thật). Đây là loại "trượt = chặn ship tuyệt đối" (`design-criteria §9.3`) — nới quyền mà không có lưới an toàn là đúng tình huống mà quy tắc đó tồn tại để chặn | ai-service tự xử | 🔴 **Đang mở (2026-08-26)**. Việc cụ thể: dựng tenant thứ 2 có nội dung `INTERNAL`, xác nhận truy vấn của tenant 1 không bao giờ chạm tới. Xem `Milestone.md` 3.5d |
| 18 | **Ngân sách latency của Copilot ngược nguyên tắc** — `design-criteria §4.2` chấp nhận 8–15s/lượt vì khách đợi bot; Copilot thì **agent đang gõ dở và đang chờ**, mà mỗi gợi ý vẫn tốn N lời gọi verifier (1 lời gọi/câu) | Trải nghiệm Epic 5.1 khi dùng thật. Chưa chặn gì vì chưa ai dùng ở tải thật | ai-service tự xử | 🔴 **Đang mở (2026-08-26)** — và **chưa đo được**: `TraceSpan.input_tokens`/`output_tokens`/`cost_estimate` hiện luôn `None`, nên không có số nào để quyết định cắt ở đâu. Đo trước, tối ưu sau |
| 19 | **Không có outbox ở knowledge-service** — `knowledge.content.changed` publish trong cùng transaction nghiệp vụ; mất event = chỉ mục lệch so với DB | Tính đúng đắn của Epic 2 về lâu dài. Không lộ ra ở bất kỳ đâu: chỉ mục lệch vẫn trả kết quả, chỉ là trả nội dung cũ | knowledge-service (Java) | 🔴 **Đang mở (2026-08-26)**. Giảm nhẹ duy nhất hiện có: chạy tay endpoint resync (B0.5c). Không có cơ chế đối soát tự động nào. Xem `api-contract §6` gap 10 |
| 20 | **`traces` chưa có TTL index** | Không chặn gì hôm nay; sẽ chặn khi Mongo Atlas free tier đầy — và lúc đó là sự cố vận hành chứ không phải task | ai-service tự xử | 🔴 **Đang mở (2026-08-26)**. Lưu ý khi làm: **chỉ** đặt TTL trên `traces`. `handoffs`/`citations` là dữ liệu nghiệp vụ, TTL lên chúng sẽ âm thầm xoá đầu vào của flywheel (`Milestone.md` 3.5e) |
| 21 | **`FeedbackSignal` chưa có dòng code nào** | M4 (shadow mode + hiệu chuẩn). Đây là blocker **lâu đời nhất còn mở** — `scope-v0.1 §5b` đã ghi "không còn hoãn được", và vẫn chưa làm | ai-service tự xử | 🔴 **Đang mở (2026-08-26)**. Nguồn nhãn rẻ nhất đang sẵn: agent chấp nhận/sửa/bỏ gợi ý Copilot — tín hiệu đó hiện bị **vứt đi** ngay sau khi trả response (`api-contract §4.10`) |
| 22 | `GET /api/v1/knowledge/contents` (knowledge-service) chưa phân trang | Job resync (B0.5c) và bảng tra ngược của Epic 4 — cả hai đều liệt kê toàn bộ content của tenant | knowledge-service (Java) | 🔴 **Đang mở (2026-08-26)** — chưa đau vì tenant demo ít nội dung. Sẽ đau lặng lẽ (cắt cụt danh sách, resync sót) chứ không báo lỗi. Xem `api-contract §6` gap 11 |

**Tái cấu trúc theo sau (cùng ngày):** lần hoán đổi đầu tiên đúng nhưng cứng nhắc (đổi provider phải sửa cả `llm_gateway.py` lẫn schema trong `router.py`/`generation.py`). Đã refactor sang bảng cấu hình `ROLE_CONFIG` — đổi provider cho 1 vai trò giờ chỉ sửa 1 dòng, `router.py`/`generation.py`/`verification.py` không cần đụng tới. Chi tiết → `Milestone.md` mục 1g (đoạn "Cập nhật kiến trúc ngay sau đó"). Đã hạn chế gọi API thật khi test refactor — chỉ 1 lần xác nhận cuối (8/8 pass), phần logic thuần kiểm bằng unit test không tốn API.

**Giải pháp — hoán đổi vai trò nhà cung cấp (Milestone.md 1g):** phát hiện quota `20/ngày` áp dụng cho **mọi model Gemini** (không riêng `flash-lite`) — đổi provider tận gốc thay vì chỉ đổi model. Generator (3.3/3.5) và Router (3.2) chuyển sang **OpenAI `gpt-5-mini`** (đang trả phí, không giới hạn 20/ngày); Verifier Tier B (3.6) chuyển sang **Gemini `gemini-2.5-flash`**. Vẫn giữ đúng decorrelation §6.0 (Generator/Verifier khác nhà cung cấp) — chỉ đổi bên nào đóng vai nào. Test thật xác nhận: Router 6/6 pass, Generation 2/2 pass, cả hai chạy trên OpenAI không vướng quota gì. `embedContent` (embedding retrieval/seed) là quota riêng, không bị ảnh hưởng bởi toàn bộ việc này. Cohere (rerank) không bị ảnh hưởng.

**Chưa giải quyết dứt điểm về lâu dài:** 20/ngày không đủ cho traffic thật ở bất kỳ vai trò nào — trước Milestone 5 (rollout thật) bắt buộc phải bật billing cho Gemini, không thể trì hoãn mãi. Việc hoán đổi hôm nay giải quyết đúng vấn đề trước mắt (dev/test) và giảm tải (chỉ 1 vai trò dùng Gemini thay vì 3), không phải giải pháp production.

**Cổng đã cố định trong `.env`** (trước đó thiếu, Docker gán port ngẫu nhiên): thêm `AI_SERVICE_PORT=8090`, `QDRANT_PORT=6333`, `OPENSEARCH_PORT=9200` — chỉ là số port, không phải secret.

Hai gap **chặn cứng** trước đây ở service Java/Go (event thiếu `message id`, thiếu endpoint đổi `status`) — **đã đóng**. Danh sách đầy đủ mọi gap (chặn + không chặn) → `gap-remediation-plan-v0.1.md`.

---

## 4. Quyết định kỹ thuật còn treo, gán đúng vào phase cần nó

Danh sách gốc + lý do → `build-plan-v0.1.md` mục cuối. Nhắc lại ngắn ở đây để không quên khi lập lịch:

| Quyết định | Trạng thái |
|---|---|
| Embedding model tiếng Việt (Phase 2.1) | ✅ `gemini-embedding-001` |
| Tokenize tiếng Việt cho OpenSearch (Phase 2.2) | ✅ `underthesea` pre-tokenize |
| Thuật toán hợp nhất hybrid (Phase 2.7) | ✅ RRF, k=60 |
| Model reranker (Phase 2.8) | ✅ Cohere `rerank-v4.0-pro` (đổi từ self-host, xem blocker #5) |
| Model cho Router (Phase 3.1) | ✅ OpenAI `gpt-5-mini` (đổi từ Gemini, xem blocker #7 dưới) |

Đây là việc **nghiên cứu + quyết định**, không phải "điền logic" — đừng ước lượng thời gian như task Phase 1.

**Bổ sung 2026-08-26 — quyết định phát sinh ở nhánh M3½** (lý do đầy đủ → `Milestone.md` mục 3.5, không lặp ở đây):

| Quyết định | Trạng thái |
|---|---|
| Ánh xạ `content_id ↔ document_id` khi đồng bộ tri thức | ✅ `uuid5` tất định, **không thêm bảng nào** (3.5a). Đánh đổi: hash một chiều, phải băm lại để tra ngược |
| Cập nhật chỉ mục khi nội dung đổi | ✅ Xoá-rồi-nạp-lại, không upsert (3.5b) |
| Cổng chặn theo kênh Fin/Copilot | ✅ Cờ trên từng chunk + pre-filter tại tầng index (3.5c) |
| Lưu `HandoffRecord`/`CitationRecord` ở đâu | ✅ 2 collection append-only trên MongoDB đã có sẵn, **tách khỏi `traces`** (3.5e) |
| Copilot có được rút gọn verify cho nhanh không | ✅ Không — giữ nguyên độ chặt A/B/C (3.5f) |
| Gom nhóm gap theo gì | ✅ Chuẩn hoá chữ, chưa clustering ngữ nghĩa (3.5g) |

**Quyết định lớn nhất vẫn treo — và giờ là thứ chặn nhiều nhất:** persistence quan hệ (bảng `Turn`/`Task`/`BotVersion`/`FeedbackSignal`…). Đã hoãn có chủ đích ở `phase4-orchestrator-plan-v0.1.md §1` quyết định (b); nhánh M3½ **cố ý không mở lại** nó (3.5e chỉ thêm 2 collection Mongo, không phải giải pháp thay thế). Đến hạn rồi: xem §2 "Điểm vào ngay bây giờ" mục 1.

---

*File này không tự động cập nhật — sửa tay mỗi khi một hàng đổi trạng thái. Nếu thấy lệch với `Milestone.md`/`build-plan-v0.1.md`/`gap-remediation-plan-v0.1.md`/`spec/*`, những file đó luôn là nguồn đúng, sửa lại file này theo chúng.*

*Bằng chứng file này cần được sửa tay thật sự: nó đã đứng yên 8 ngày trong khi 4 Epic chạy xong. Nếu lần sau lại thấy nó lệch — sửa ngay lúc đóng Epic, đừng để dồn.*
