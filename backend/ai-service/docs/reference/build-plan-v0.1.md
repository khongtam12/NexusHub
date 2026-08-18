# Build Plan v0.1 — kế hoạch code chi tiết cho ai-service

> Quan hệ với các tài liệu khác: `Milestone.md` giữ vai trò cột mốc lớn (Milestone 1–6) — **không đổi vai trò đó**. File này thay thế phần chi tiết của **Milestone 3** (vốn chỉ có 5 gạch đầu dòng, không đủ để code theo) bằng task cụ thể, có thứ tự phụ thuộc, có tiêu chí xong. Mọi field/shape nhắc tới ở đây trỏ về `docs/spec/schema-v0.1.md` và `docs/spec/api-contract-v0.1.md` — không định nghĩa lại.

**Nguyên tắc sắp thứ tự:** không đi theo đúng thứ tự pipeline (§4.1→§4.9), mà đi theo **mức phụ thuộc hạ tầng** — cái gì không cần API key/hạ tầng ngoài thì code và test trước, cái cần LLM/Qdrant/OpenSearch/Mongo Atlas để sau. Lý do: hạ tầng đang có 2 điểm chưa sẵn sàng (Mongo Atlas lỗi TLS, Qdrant/OpenSearch chưa có dữ liệu) — code trước phần không bị chặn để không đứng yên chờ.

---

## Trạng thái hiện tại (Phase 0 — đã xong)

Đã có: FastAPI scaffold chạy được (`app/main.py`, `/health`), config đọc env (`app/config.py`), Pydantic model khớp schema (`app/schemas/entities.py`, `app/schemas/pipeline_io.py`), 9 file module trong `app/pipeline/` với chữ ký hàm đúng hợp đồng nhưng thân hàm `raise NotImplementedError`, client stub cho Qdrant/OpenSearch/LLM Gateway, client thật cho 4 service ngoài (`app/clients/external_services.py`), `app/trace.py`, hạ tầng đã wiring trong `docker-compose.yml`. Build Docker + chạy `/health` đã test qua.

**Việc từ đây là điền logic thật vào các hàm `NotImplementedError`, cộng thêm vài file/thư mục mới liệt kê ở cấu trúc bên dưới.**

---

## Cấu trúc thư mục đích (thêm mới so với hiện tại, đánh dấu **MỚI**)

```
backend/ai-service/
├── app/
│   ├── main.py
│   ├── config.py
│   ├── orchestrator.py            ← MỚI — ghép toàn bộ pipeline theo 1 lượt (§1, §4 api-contract)
│   ├── schemas/
│   │   ├── entities.py
│   │   └── pipeline_io.py
│   ├── pipeline/
│   │   ├── guardrail_pre.py
│   │   ├── router.py
│   │   ├── retrieval.py
│   │   ├── guardrail_mid.py
│   │   ├── generation.py
│   │   ├── verification.py
│   │   ├── policy.py
│   │   ├── escalation.py
│   │   └── assembler.py
│   ├── clients/
│   │   ├── qdrant.py
│   │   ├── opensearch.py
│   │   ├── llm_gateway.py
│   │   ├── external_services.py
│   │   └── redis_subscriber.py    ← MỚI — §2.1, subscribe + lọc senderType + debounce
│   ├── ingestion/                 ← MỚI — nạp KB vào Qdrant + OpenSearch
│   │   ├── chunker.py
│   │   └── seed.py
│   └── trace.py
├── scripts/                       ← MỚI
│   └── seed_kb.py                 ← entrypoint chạy `app/ingestion/seed.py` bằng tay lúc dev
├── tests/                         ← MỚI
│   ├── unit/                      ← test từng pipeline module độc lập (mock client)
│   └── integration/               ← test cả chuỗi info-track với KB đã seed
├── requirements.txt
├── requirements-dev.txt           ← MỚI — pytest, pytest-asyncio, respx (mock httpx)
└── Dockerfile
```

---

## Phase 1 — Phần tất định, không cần API key hay hạ tầng ngoài

Làm trước vì test được ngay bằng `pytest`, không cần Docker/Mongo/Qdrant/LLM chạy.

| # | Task | File | Input/Output theo | Tiêu chí xong |
|---|---|---|---|---|
| 1.1 | Verify Tier A | `app/pipeline/verification.py::verify_a` | api-contract §4.6 Tầng A | Unit test: câu thiếu citation → `all_cited=false`; số lệch tool_result → `literal_number_match=false`; chunk hết hạn → `all_sources_in_date=false` |
| 1.2 | Assembler consistency check | `app/pipeline/assembler.py::run` | api-contract §4.9, §6.8 | Unit test: 2 task trùng id → lỗi; 2 fact số mâu thuẫn → lỗi; citation hết hạn sau khi ghép → bị loại |
| 1.3 | Escalation ladder | `app/pipeline/escalation.py::next_rung` | api-contract §4.8 | Unit test: đúng thứ tự `RETRY_REFORMULATE→HEDGE→CLARIFY→PARTIAL→HANDOFF`, dừng đúng nấc theo `track` (RETRY_REFORMULATE chỉ cho info) |
| 1.4 | Policy Engine | `app/pipeline/policy.py::check_pre/check_post` | api-contract §4.7 | v0.1: `policy_rules=[]` → luôn trả `ALLOW`. Unit test xác nhận |
| 1.5 | Guardrail Pre | `app/pipeline/guardrail_pre.py::run` | api-contract §4.1 | Regex/keyword cho PII (số điện thoại, email) + injection pattern (câu lệnh giả hệ thống, "bỏ qua hướng dẫn trước"). Chưa cần model. Unit test theo bộ câu mẫu tự viết (~10-15 câu) |
| 1.6 | Guardrail Mid | `app/pipeline/guardrail_mid.py::run` | api-contract §4.4a | Cùng kỹ thuật pattern-match như 1.5, áp lên `chunk.content`. Unit test tương tự |

**Quyết định cần chốt trong phase này:** không có — thuần kỹ thuật, không phụ thuộc lựa chọn model.

---

## Phase 2 — Nạp tri thức + Retrieval (cần Qdrant/OpenSearch có dữ liệu)

Retrieval không test được nếu không có gì để tìm — phase này dựng đường ống nạp dữ liệu tối thiểu trước (không phải Milestone 2 đầy đủ, chỉ vài đoạn KB giả để chứng minh pipeline chạy).

| # | Task | File | Việc cần làm |
|---|---|---|---|
| 2.1 | Chốt embedding model (tiếng Việt) | — | Quyết định kỹ thuật còn treo từ trước — chọn model cụ thể (vd `multilingual-e5-base`, hoặc API embedding của 1 trong 3 LLM provider đã có key). Ghi quyết định vào `Milestone.md` khi chốt |
| 2.2 | Chốt cách tokenize tiếng Việt cho OpenSearch | — | `underthesea` pre-tokenize trước khi index, hay plugin phân tích tiếng Việt — quyết định đã ghi nợ ở Milestone.md 1b, giờ phải trả |
| 2.3 | Chunker | `app/ingestion/chunker.py` | Cắt văn bản thô thành chunk khớp field `KBChunk` (schema §5.2) — `chunk_index`, giữ nguyên `document_id` cha |
| 2.4 | Seed script | `app/ingestion/seed.py`, `scripts/seed_kb.py` | Nạp ~5-10 đoạn KB giả (đủ cho use case #1-3 ở `scope-v0.1.md`) vào Qdrant (embedding) + OpenSearch (BM25), gán `tenant_id`/`visibility`/`effective_from` |
| 2.5 | Qdrant search thật | `app/clients/qdrant.py::search` | Payload pre-filter theo `tenant_id`/`visibility`/`effective_to` ngay trong query (§6.1 — không post-filter) |
| 2.6 | OpenSearch search thật | `app/clients/opensearch.py::search` | Cùng nguyên tắc pre-filter, dùng tokenizer đã chốt ở 2.2 |
| 2.7 | Chốt thuật toán hợp nhất hybrid | — | Cách gộp kết quả Qdrant + OpenSearch (vd reciprocal rank fusion) — quyết định còn treo, chốt tại đây |
| 2.8 | Chốt model reranker | — | Quyết định còn treo — chọn model rerank cụ thể |
| 2.9 | Retrieval hoàn chỉnh | `app/pipeline/retrieval.py::run` | Gọi 2.5+2.6 → hợp nhất (2.7) → rerank (2.8) → trả `RetrievalOutput` đúng shape §4.4 |

**Việc ngoài code, cần bạn làm song song:** fix Mongo Atlas TLS (không chặn phase này, nhưng chặn Trace — xem `docs/ops/gap-remediation-plan-v0.1.md`).

---

## Phase 3 — Phần cần gọi LLM thật (cần API key)

| # | Task | File | Việc cần làm |
|---|---|---|---|
| 3.1 | Chốt model cho Router | — | Quyết định còn treo — model nhỏ/rẻ, không bắt buộc khác nhà (router không nằm trong yêu cầu decorrelation §6.0) |
| 3.2 | Router thật | `app/pipeline/router.py::route` + `check_coverage` | Structured output đúng shape `RouterOutput` (api-contract §4.2); `check_coverage` là **lời gọi model riêng**, chỉ thấy `redacted_text` + `tasks`, không thấy reasoning của router (§5.4) |
| 3.3 | LLM Gateway — Gemini | `app/clients/llm_gateway.py::generate_draft` | Gọi Gemini thật, đọc `settings.gemini_api_key` |
| 3.4 | LLM Gateway — OpenAI verifier | `app/clients/llm_gateway.py::verify_claim` | Gọi `gpt-5-mini` thật, prompt đối kháng đã chốt ở `Milestone.md` 1c |
| 3.5 | Draft Generation thật | `app/pipeline/generation.py::run` | Dùng 3.3, đóng khung `safe_chunks` là dữ liệu tách khỏi vùng chỉ thị (§6.2), cấm model viết tự do số/định danh (§6.5) |
| 3.6 | Verify Tier B thật | `app/pipeline/verification.py::verify_b` | Dùng 3.4, map output về đúng 4 verdict theo quy tắc đã chốt (api-contract §4.6) |
| 3.7 | Verify Tier C (answerability) | `app/pipeline/verification.py::verify_c` | Ngưỡng rẻ trước khi sinh — có thể dùng `top_chunk_rerank_score` đơn thuần (không cần LLM) hoặc thêm 1 lời gọi rẻ nếu điểm rerank ở vùng xám |

---

## Phase 4 — Ghép thành 1 lượt chạy thật (Orchestrator)

| # | Task | File | Việc cần làm |
|---|---|---|---|
| 4.1 | Redis subscriber | `app/clients/redis_subscriber.py` | Subscribe `conversation:last-message-topic` (§2.1) — lọc `senderType == CUSTOMER`, debounce/coalesce theo `conversationId` vài giây |
| 4.2 | Orchestrator | `app/orchestrator.py` | Ghép đúng trình tự §1 sequence diagram: nhận event → §3.2/§3.1 (lấy tenant) → §4.1→4.2→4.4→4.4a→4.4b→4.6(A+B+C)→4.7→4.9 → §3.5 gửi tin trả lời |
| 4.3 | Trace wiring | mọi file `app/pipeline/*` + `app/orchestrator.py` | Mỗi bước gọi `app/trace.py::emit` với đúng `span_type` (schema §7.1) — cần Mongo Atlas đã kết nối được |
| 4.4 | Handoff khi cạn thang leo | `app/orchestrator.py` | Khi chạm `HANDOFF`: gửi `direction=INTERNAL` qua §3.5, gọi §3.3 chuyển `PENDING_AGENT` nếu `LIVE` (endpoint này còn `[GAP]` — xem api-contract §6 #2, cần conversation-service làm trước) |

---

## Phase 5 — Test end-to-end + hoàn tất Milestone 3 bước 1

| # | Task | Việc cần làm |
|---|---|---|
| 5.1 | Unit test cho từng pipeline module | `tests/unit/` — mock client, test riêng từng hàm đã điền logic ở Phase 1-3 |
| 5.2 | Integration test 1 use case INFO | `tests/integration/` — chạy thật với KB đã seed (Phase 2), giả lập 1 tin nhắn qua Redis, xác nhận có trả lời + đủ span trace |
| 5.3 | Test bảo mật tối thiểu | ACL-leak test (user hỏi tài nguyên tenant khác → phải rỗng, §6.1), injection test (chunk chứa chỉ thị giả → không lọt vào câu trả lời, §6.2) — làm sớm ở đây thay vì đợi Milestone 4, vì hạ tầng đã có |

**Khi Phase 5 xong = Milestone 3 bước 1 xong** ("1 use case INFO, chạy hết pipeline... trace đủ span" — đúng mô tả gốc ở `Milestone.md`).

---

## Danh sách quyết định kỹ thuật còn treo — chốt tại đúng phase cần nó

| Quyết định | Chốt ở task nào |
|---|---|
| Embedding model tiếng Việt | 2.1 |
| Tokenize tiếng Việt cho OpenSearch | 2.2 |
| Thuật toán hợp nhất hybrid (Qdrant + OpenSearch) | 2.7 |
| Model reranker | 2.8 |
| Model cho Router | 3.1 |

**Khi tra version thư viện mới cho các quyết định này (SDK embedding, reranker...): tra thực tế qua PyPI/trang chính thức, không đoán từ trí nhớ** — bài học từ `requirements.txt` ở Phase 0.
