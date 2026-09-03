# Refactor kế hoạch — tổ chức code & best practice (2026-08-18)

> Nguồn: review toàn bộ `app/` sau khi Phase 1-3 code xong (không sửa file nào lúc review — chỉ đọc). Không phải bug chức năng (mọi test vẫn pass) — đây là nợ kỹ thuật về tổ chức code/best-practice, ảnh hưởng khả năng mở rộng và độ tin cậy khi vào Phase 4+.
>
> Chia theo giai đoạn để làm dần, không phải làm hết 1 lượt. Mỗi giai đoạn độc lập, có thể dừng giữa chừng mà không để lại trạng thái dở dang.

---

## Giai đoạn A — Sửa nhanh, rủi ro thấp, không đổi kiến trúc — ✅ Xong (2026-08-18)

Không đụng tới cách client được tạo/quản lý — chỉ sửa 3 chỗ hardcode/thiếu sót cụ thể đã xác nhận bằng cách đọc code thật.

| # | Việc | File | Vì sao | Cách sửa |
|---|---|---|---|---|
| A.1 | ✅ `MAX_CLARIFICATION_TURNS = 2` hardcode | `app/pipeline/escalation.py` | design-criteria.md §4.3: đây là "giới hạn cứng **cấu hình được**" per tenant qua `BotVersion.runtime_limits.max_clarification_turns` (schema §3.1.2) — hardcode nghĩa là mọi tenant bị ép cùng 1 số, không cấu hình được như thiết kế đòi. Cùng loại lỗi đã sửa cho `verify_c` (task 3.7) và `next_rung`'s `track`/`clarification_count` (task 1.3) — bỏ sót áp dụng cho chính con số `2`. | **Xong (2026-08-18)** — thêm tham số `max_clarification_turns: int = DEFAULT_MAX_CLARIFICATION_TURNS` (default `2`, đổi tên hằng số từ `MAX_CLARIFICATION_TURNS`) vào `next_rung()`, dùng thay hằng số cũ trong `_applicable()`. Cập nhật `api-contract-v0.1.md §4.8`. 1 test mới trong `test_escalation.py` xác nhận truyền giá trị khác 2 hoạt động đúng cả 2 chiều (nới lỏng lẫn siết chặt). |
| A.2 | ✅ `COLLECTION_NAME = "kb_chunks"` định nghĩa 2 lần độc lập | `app/ingestion/seed.py`, `app/pipeline/retrieval.py` | Chỉ nối bằng 1 dòng comment "must match" — không có gì báo động nếu 1 chỗ bị đổi mà quên chỗ kia, lỗi âm thầm (tìm nhầm collection). | **Xong (2026-08-18)** — `app/ingestion/seed.py` giữ định nghĩa duy nhất, `retrieval.py` đổi sang `from app.ingestion.seed import COLLECTION_NAME`. Kiểm tra không có import vòng (seed.py không import gì từ retrieval.py). |
| A.3 | ✅ `external_services.py` — cả 4 hàm gọi contact/conversation/message-service không có `timeout` | `app/clients/external_services.py` | Có thể treo vô thời hạn nếu service kia không phản hồi. Mọi client khác (`llm_gateway`, `reranker`) đều có timeout — thiếu nhất quán, và đây là service gọi thật trong luồng mỗi lượt (không phải việc phụ). | **Xong (2026-08-18)** — thêm `timeout=_TIMEOUT` (10.0s) vào cả 4 `httpx.AsyncClient(...)`. Chọn 10s vì `runtime_limits.turn_timeout_seconds` mặc định 30s cho *cả lượt* (schema §3.1.2), 1 lượt có thể gọi nhiều service này — 10s/lời gọi để lại đủ dư địa cho phần còn lại của lượt. |

**Test:** 69/69 unit test pass (không cần gọi API — thuần logic + kiểm import). A.2/A.3 không cần test hành vi mới (không đổi output quan sát được khi thành công, chỉ đổi cấu trúc/an toàn).

---

## Giai đoạn B — Chuẩn hoá vòng đời client (client lifecycle)

**⚠️ Làm cùng lúc Phase 4 (2026-08-18) nhưng thu hẹp phạm vi có chủ đích — vấn đề gốc B.2 nêu ("phải set env var trước khi Python start") vẫn CHƯA giải quyết.** Đã làm: `lifespan` thật trong `main.py` (khởi động Redis subscriber, đóng mọi client lúc shutdown), 1 `httpx.AsyncClient` dùng chung (B.1/B.3 đúng như kế hoạch). **Chưa làm:** chuyển việc *tạo* client Qdrant/OpenSearch/Mongo vào `lifespan`/`app.state` (B.2) — vẫn tạo ở module level như cũ, chỉ thêm `close()`. Lý do quyết định lúc code: `AsyncQdrantClient`/`AsyncOpenSearch`/`AsyncMongoClient` không mở connection lúc construct (lazy thật, đã xác nhận) nên vấn đề thật chỉ là thiếu bước đóng, không phải thời điểm tạo; đổi sang `app.state` sẽ phải thread nó qua chuỗi Redis subscriber → orchestrator → pipeline (không chạy trong request handler FastAPI) — không tương xứng chi phí/lợi ích cho v0.1. Chi tiết → `phase4-orchestrator-plan-v0.1.md` mục Giai đoạn B.

**Đề xuất làm cùng lúc với Phase 4 (Orchestrator)**, không phải bây giờ — lý do: `main.py` hiện chỉ có `/health`, chưa có `lifespan` gì cả; Phase 4 là lúc `main.py` thực sự cần khởi động Redis subscriber + mọi client lúc app start — làm 2 việc cùng lúc (thay vì làm B rồi động lại main.py lần nữa ở Phase 4) đỡ tốn công hơn.

**Vấn đề hiện tại — 2 kiểu tạo client không nhất quán:**
- `qdrant.py`, `opensearch.py`, `trace.py`: tạo **1 lần lúc import module** (`client = AsyncQdrantClient(...)` ở top-level). Hệ quả đã gặp thật: phải set biến môi trường *trước khi Python khởi động* lúc test, không đổi được lúc runtime.
- `llm_gateway.py`, `reranker.py`, `external_services.py`: tạo **client mới mỗi lần gọi** (`async with httpx.AsyncClient(...)`). Không tái dùng connection pool — tốn bắt tay TCP/TLS mỗi lần gọi, cộng dồn đáng kể khi 1 lượt có 10-20 lời gọi model (design-criteria §4.2).

| # | Việc | File | Cách sửa |
|---|---|---|---|
| B.1 | Tạo 1 `httpx.AsyncClient` dùng chung cho toàn app | `app/main.py` (mới: `lifespan` context manager) | `app.state.http_client = httpx.AsyncClient()` lúc startup, `.aclose()` lúc shutdown. Mọi nơi đang tự tạo `async with httpx.AsyncClient(...)` (llm_gateway, reranker, external_services) đổi sang nhận client qua tham số hoặc import từ 1 module trung tâm — quyết định cụ thể (dependency injection kiểu FastAPI `Depends`, hay module-level accessor) để lúc code, tuỳ độ phức tạp thực tế của Phase 4. |
| B.2 | Qdrant/OpenSearch/Mongo client theo cùng pattern lifespan | `app/main.py`, `app/clients/qdrant.py`, `app/clients/opensearch.py`, `app/trace.py` | Thay vì tạo lúc import module, tạo trong `lifespan`, đóng lúc shutdown (`AsyncQdrantClient`/`AsyncOpenSearch`/`AsyncMongoClient` đều hỗ trợ `.close()`). Giải quyết luôn vấn đề "phải set env var trước khi Python start" — client đọc `settings` lúc `lifespan` chạy (sau khi app đã khởi động, `.env` đã load), không phải lúc import. |

**Rủi ro nếu làm sớm (trước Phase 4):** phải sửa lại toàn bộ test hiện có (`tests/integration/*`) vì chúng import trực tiếp `qc.client`/`osc.client` ở module level — đổi sang lifespan-managed nghĩa là test cần fixture khởi tạo/dọn client riêng, không dùng chung instance ở cấp module nữa. Việc này hợp lý làm 1 lần cùng lúc build Orchestrator, không phải làm 2 lần.

---

## Giai đoạn C — Resilience (retry/backoff/circuit-breaker)

design-criteria.md §7.1/§D checklist yêu cầu tường minh: *"Tool resilience: timeout, retry có backoff, circuit-breaker, fallback"*. Hiện tại **không có client nào** retry — mọi lỗi HTTP bubble thẳng lên (`response.raise_for_status()`).

| # | Việc | File | Cách sửa |
|---|---|---|---|
| C.1 | Chốt thư viện/cách làm retry | — | Cân nhắc `tenacity` (thư viện retry phổ biến nhất cho Python async, hỗ trợ backoff + circuit-breaker-như qua `stop`/`wait` strategy) so với tự viết decorator retry đơn giản. Quyết định kỹ thuật thật — tra bản mới nhất qua PyPI lúc code, không đoán. |
| C.2 | Áp dụng retry cho LLM Gateway | `app/clients/llm_gateway.py` | `_call_gemini`/`_call_openai` — retry khi gặp lỗi 429/5xx (không retry lỗi 4xx khác như 401/400 — retry không sửa được lỗi auth/input sai). Số lần retry nên đọc từ `runtime_limits` nếu có field phù hợp, hoặc hằng số riêng cho LLM calls (không có sẵn field `max_tool_retry` áp dụng đúng ngữ cảnh này — `max_tool_retry` trong schema §3.1.2 nói về Tool/Action, không phải LLM Gateway; cần quyết định field mới hay dùng chung, chốt lúc code). |
| C.3 | Áp dụng retry cho `external_services.py` | `app/clients/external_services.py` | Cùng nguyên tắc — quan trọng hơn vì đây là service nội bộ, lỗi tạm thời (network blip) không nên làm hỏng cả lượt. |
| C.4 | Circuit-breaker cho Qdrant/OpenSearch/Cohere | `app/clients/qdrant.py`, `opensearch.py`, `reranker.py` | Khi 1 trong các service này chết hẳn (không phải lỗi tạm thời), tránh retry vô ích tốn thời gian — cần "chế độ suy giảm khi provider chết" (§G checklist). Phạm vi cụ thể (ngắt hẳn 1 track hay toàn bộ lượt) là quyết định thiết kế, chưa chốt — bàn lúc code, có thể liên quan tới cả thang leo escalation (§8.1) đã có sẵn. |

**Phụ thuộc:** nên làm sau Giai đoạn B (client dùng chung dễ wrap retry logic 1 chỗ hơn là wrap từng `async with` rời rạc).

---

## Giai đoạn D — Nhất quán nhỏ, dọn dẹp — ✅ Xong (2026-08-18)

Không khẩn cấp, làm khi thuận tiện (vd lúc đụng tới file đó vì việc khác).

| # | Việc | File | Cách sửa |
|---|---|---|---|
| D.1 | ✅ Type hint thiếu tham số generic | `app/pipeline/router.py::_group_examples_by_tool` | **Xong** — `examples: list` → `examples: list[RouterExample]`. |
| D.2 | ✅ Reranker/Embedding chưa theo pattern `ROLE_CONFIG` | `app/clients/llm_gateway.py`, ~~`app/clients/reranker.py`~~ (xoá, gộp vào) | **Xong** — mở rộng `Role` enum thêm `EMBEDDING`/`RERANKER`, `Provider` thêm `COHERE`, gộp cả 2 vào `ROLE_CONFIG`. `reranker.py` xoá hẳn, logic chuyển vào `llm_gateway.py::score_pairs()` + `_rerank_cohere()`. `embed_text()` chuyển sang dispatch qua `_EMBEDDERS` giống `_CALLERS`. `retrieval.py` đổi `reranker.score_pairs(...)` → `llm_gateway.score_pairs(...)`. Thêm 2 test mới (`test_role_config_covers_every_role`, `test_every_configured_provider_has_a_dispatch_function` — bắt lỗi cấu hình sai lúc test thay vì lúc gọi API thật). 5/5 test tích hợp `test_retrieval.py` xác nhận lại đúng 1 lần (embed + rerank vẫn hoạt động sau khi gộp). |
| D.3 | ✅ `trace.py` nằm lẻ ở gốc `app/` | `app/trace.py` → `app/clients/trace.py` | **Xong** — không có nơi nào import trước đó (Trace wiring chưa code, task 4.3) nên chuyển không cần sửa caller nào. Nhân tiện sửa comment lỗi thời (nhắc lỗi TLS Mongo Atlas đã đóng từ trước). |

---

## Giai đoạn E — Reliability phát hiện lúc chạy E2E thật — ✅ Xong (2026-08-18)

Không nằm trong review ban đầu (review đó đọc code tĩnh, không chạy) — 4 việc này chỉ lộ ra khi chạy `ai-service` thật trong Docker và gửi tin nhắn thật qua toàn bộ hạ tầng (Phase 4 task 4.2, Phase 5 task 5.2). Ghi lại đây vì cùng loại "nợ kỹ thuật ảnh hưởng độ tin cậy" mà file này theo dõi.

| # | Việc | File | Vì sao + cách sửa |
|---|---|---|---|
| E.1 | ✅ Logging chưa từng thật sự chạy | `app/main.py` | `logging.basicConfig()` đặt **sau** các import `app.clients.*`/`app.orchestrator` — 1 trong các thư viện đó (qdrant-client/opensearch-py/pymongo) tự thêm handler vào root logger lúc import ở level mặc định WARNING, khiến `basicConfig()` gọi sau thành no-op hoàn toàn (không set được level lẫn handler). Mọi `logger.info(...)` trong `orchestrator.py` (lý do escalate — tín hiệu nghiệp vụ quan trọng) im lặng tuyệt đối, không lỗi, không cảnh báo gì cả — chỉ phát hiện được bằng cách `docker exec` debug trực tiếp `logging.root.handlers`/`.level`. Sửa bằng chuyển `basicConfig()` lên **dòng đầu tiên** của file, trước mọi import khác. |
| E.2 | ✅ `httpx` log rò API key ra `docker logs` | `app/main.py` | Hệ quả trực tiếp của E.1: bật INFO global cũng bật log request của `httpx` (mặc định log đầy đủ URL, gồm query string) — Gemini API nhận key qua `?key=...` (không phải header), nên **mỗi lời gọi Gemini in thẳng API key dạng plaintext vào log**. Phát hiện ngay khi verify E.1 bằng `docker logs` thật (không phải đọc code đoán ra). Sửa bằng `logging.getLogger("httpx").setLevel(logging.WARNING)` — chỉ tắt log request của riêng httpx, các logger `app.*` khác vẫn INFO. |
| E.3 | ✅ Exception bất ngờ giữa pipeline làm khách im lặng không nhận được gì | `app/orchestrator.py` | `_process_info_task`/`handle_turn` trước đó chỉ escalate khi *gate thất bại* (verdict xấu) — 1 exception thật (Qdrant/OpenSearch/LLM chập chờn) ném ra giữa chừng không được bắt ở đâu cả trong `orchestrator.py`, chỉ bị `Debouncer.flush()` log rồi nuốt (task 4.1) — khách không nhận được câu trả lời, không nhận được handoff, không có gì. Sửa 2 lớp: (a) tách phần lõi pipeline (`gp_input` → `send_message`) thành `_run_pipeline()`, bọc bằng `try/except Exception` trong `handle_turn()` → escalate qua `_handoff()` với `reason="unexpected_error"` nếu lỗi; (b) bọc riêng từng lời gọi `_process_info_task()` trong vòng lặp task — 1 task crash không kéo sập task khác cùng lượt (đúng tinh thần "task độc lập chạy song song", §4.3 api-contract). |
| E.4 | ✅ `/health` không phản ánh Redis subscriber còn sống | `app/main.py` | Subscriber crash (bug, Redis rớt) thì `/health` vẫn báo `ok` — sai lệch nghiêm trọng cho bất kỳ ai dựa vào health check để biết service có đang xử lý được tin nhắn không. Sửa bằng lưu `subscriber_task` vào `app.state`, `/health` trả `503` + `{"status":"degraded"}` nếu task đã `.done()`. Chưa có auto-restart subscriber (đó là Giai đoạn C) — chỉ làm cho lỗi *nhìn thấy được* thay vì ẩn đi. |

**Xác nhận bằng chạy thật, không phải unit test** (unit test mock không có suspension point/side effect thật nên không bắt được cả 4 việc này) — mỗi fix đều rebuild + gửi tin nhắn thật qua toàn hạ tầng để kiểm chứng trước/sau.

---

## Thứ tự đề xuất

```
A (bây giờ, rẻ, an toàn)
  ↓
D (làm xen kẽ bất cứ lúc nào, không phụ thuộc gì)
  ↓
B (cùng lúc bắt đầu Phase 4 — Orchestrator cần lifespan thật sự)
  ↓
E (phát hiện lúc chạy E2E thật ở Phase 4/5 — không nằm trong kế hoạch gốc)
  ↓
C (sau B, dựa trên client đã dùng chung — còn treo)
```

D không phụ thuộc A/B/C/E — có thể làm bất cứ lúc nào rảnh, kể cả xen giữa các phase khác.
