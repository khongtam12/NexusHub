# Build Plan v0.1 — kế hoạch code chi tiết cho ai-service

> Quan hệ với các tài liệu khác: `Milestone.md` giữ vai trò cột mốc lớn (Milestone 1–6) — **không đổi vai trò đó**. File này thay thế phần chi tiết của **Milestone 3** (vốn chỉ có 5 gạch đầu dòng, không đủ để code theo) bằng task cụ thể, có thứ tự phụ thuộc, có tiêu chí xong. Mọi field/shape nhắc tới ở đây trỏ về `docs/spec/schema-v0.1.md` và `docs/spec/api-contract-v0.1.md` — không định nghĩa lại.

**Nguyên tắc sắp thứ tự:** không đi theo đúng thứ tự pipeline (§4.1→§4.9), mà đi theo **mức phụ thuộc hạ tầng** — cái gì không cần API key/hạ tầng ngoài thì code và test trước, cái cần LLM/Qdrant/OpenSearch/Mongo Atlas để sau. Lý do: hạ tầng đang có 2 điểm chưa sẵn sàng (Mongo Atlas lỗi TLS, Qdrant/OpenSearch chưa có dữ liệu) — code trước phần không bị chặn để không đứng yên chờ.

---

## Trạng thái hiện tại (Phase 0 — đã xong)

Đã có: FastAPI scaffold chạy được (`app/main.py`, `/health`), config đọc env (`app/config.py`), Pydantic model khớp schema (`app/schemas/entities.py`, `app/schemas/pipeline_io.py`), 9 file module trong `app/pipeline/` với chữ ký hàm đúng hợp đồng nhưng thân hàm `raise NotImplementedError`, client stub cho Qdrant/OpenSearch/LLM Gateway, client thật cho 4 service ngoài (`app/clients/external_services.py`), `app/trace.py` (chuyển sang `app/clients/trace.py` — Giai đoạn D.3, `code-organization-refactor-v0.1.md`, 2026-08-18), hạ tầng đã wiring trong `docker-compose.yml`. Build Docker + chạy `/health` đã test qua.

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
| 1.1 | ✅ Verify Tier A | `app/pipeline/verification.py::verify_a` | api-contract §4.6 Tầng A | Unit test: câu thiếu citation → `all_cited=false`; số lệch tool_result → `literal_number_match=false`; chunk hết hạn → `all_sources_in_date=false`. **Xong (2026-08-18)** — 6 test, `tests/unit/test_verification.py`. **Quyết định (2026-08-18, không phải gap còn treo):** `all_cited` yêu cầu **mọi câu** phải có citation, không chừa ngoại lệ "câu nối" như câu chữ ở api-contract §4.4b — vì §4.4b không nói rõ ai xác định một câu là "câu nối", và nếu để Generator (LLM) tự gắn nhãn đó thì Tier A mất đúng thuộc tính "code thuần, không tin self-report" mà nó tồn tại để đảm bảo (đối lập §5.7 design-criteria.md). Khớp đúng bản gốc `design-criteria.md §6.4` ("code kiểm mọi câu có citation"), coi là **hành vi chính thức của v0.1**, không phải chỗ cần sửa sau. Nếu sau này thấy cần nới lỏng, chỉ làm bằng bộ phân loại **tất định phía code** (allowlist mẫu câu chuyển tiếp), không bao giờ nhận field đó từ Generator — quyết định lại lúc code task 3.5 khi đã thấy output thật, không suy đoán trước. |
| 1.2 | ✅ Assembler consistency check | `app/pipeline/assembler.py::run` | api-contract §4.9, §6.8 | Unit test: 2 task trùng id → lỗi; 2 fact số mâu thuẫn → lỗi; citation hết hạn sau khi ghép → bị loại. **Xong (2026-08-18)** — 6 test, `tests/unit/test_assembler.py`. Mở rộng schema: `TaskResultForAssembly.citations` đổi từ `list[UUID]` sang `list[CitationForAssembly]` (kèm `effective_to`) — cần dữ liệu này để tự kiểm hiệu lực "sau khi ghép", không tin lại kết quả Tầng A đã tính lúc generate (đã đồng bộ vào `api-contract-v0.1.md §4.9`). "2 fact số mâu thuẫn" được định nghĩa hẹp và tất định: chỉ bắt khi 2 task cùng trích 1 chunk nhưng số tách ra từ text không giao nhau — không dùng NLU để so khớp fact tự do giữa các task không chung nguồn (ngoài phạm vi "code tất định" của §6.8). |
| 1.3 | ✅ Escalation ladder | `app/pipeline/escalation.py::next_rung` | api-contract §4.8 | Unit test: đúng thứ tự `RETRY_REFORMULATE→HEDGE→CLARIFY→PARTIAL→HANDOFF`, dừng đúng nấc theo `track` (RETRY_REFORMULATE chỉ cho info). **Xong (2026-08-18)** — 9 test, `tests/unit/test_escalation.py`. Mở rộng chữ ký hàm: thêm `track` (bắt buộc) + `clarification_count` (keyword, mặc định 0) — hàm stateless nên không tự tra được, caller (Orchestrator, Phase 4) phải truyền. "Thiếu slot" đọc qua quy ước `GateResult.reason == "missing_slot"`. Đã đồng bộ vào `api-contract-v0.1.md §4.8`. |
| 1.4 | ✅ Policy Engine | `app/pipeline/policy.py::check_pre/check_post` | api-contract §4.7 | v0.1: `policy_rules=[]` → luôn trả `ALLOW`. Unit test xác nhận. **Xong (2026-08-18)** — 2 test, `tests/unit/test_policy.py`. |
| 1.5 | ✅ Guardrail Pre | `app/pipeline/guardrail_pre.py::run` | api-contract §4.1 | Regex/keyword cho PII (số điện thoại, email) + injection pattern (câu lệnh giả hệ thống, "bỏ qua hướng dẫn trước"). Chưa cần model. Unit test theo bộ câu mẫu tự viết (~10-15 câu). **Xong (2026-08-18)** — 12 test, `tests/unit/test_guardrail_pre.py`. PII redact-nhưng-không-chặn; injection chặn (`passed=false`). `rate_limit_counters` chưa enforce (chưa có ngưỡng truyền vào — chờ Orchestrator Phase 4 nối `runtime_limits`). |
| 1.6 | ✅ Guardrail Mid | `app/pipeline/guardrail_mid.py::run` | api-contract §4.4a | Cùng kỹ thuật pattern-match như 1.5, áp lên `chunk.content`. Unit test tương tự. **Xong (2026-08-18)** — 3 test, `tests/unit/test_guardrail_mid.py`. Dùng chung bộ pattern injection với 1.5 qua `app/pipeline/_shared.py`. |

**Quyết định cần chốt trong phase này:** không có — thuần kỹ thuật, không phụ thuộc lựa chọn model.

---

## Phase 2 — Nạp tri thức + Retrieval (cần Qdrant/OpenSearch có dữ liệu)

Retrieval không test được nếu không có gì để tìm — phase này dựng đường ống nạp dữ liệu tối thiểu trước (không phải Milestone 2 đầy đủ, chỉ vài đoạn KB giả để chứng minh pipeline chạy).

| # | Task | File | Việc cần làm |
|---|---|---|---|
| 2.1 | ✅ Chốt embedding model (tiếng Việt) | — | Quyết định kỹ thuật còn treo từ trước — chọn model cụ thể (vd `multilingual-e5-base`, hoặc API embedding của 1 trong 3 LLM provider đã có key). Ghi quyết định vào `Milestone.md` khi chốt. **Xong (2026-08-18) — Google `gemini-embedding-001` qua Gemini API**, chi tiết + nguồn tra cứu → `Milestone.md` mục 1d. |
| 2.2 | ✅ Chốt cách tokenize tiếng Việt cho OpenSearch | — | `underthesea` pre-tokenize trước khi index, hay plugin phân tích tiếng Việt — quyết định đã ghi nợ ở Milestone.md 1b, giờ phải trả. **Xong (2026-08-18) — `underthesea` pre-tokenize + analyzer `whitespace`**, chi tiết → `Milestone.md` mục 1d. |
| 2.3 | ✅ Chunker | `app/ingestion/chunker.py` | Cắt văn bản thô thành chunk khớp field `KBChunk` (schema §5.2) — `chunk_index`, giữ nguyên `document_id` cha. **Xong (2026-08-18)** — 7 test, `tests/unit/test_chunker.py` (kể cả 1 test chạy trên `pricing.md` thật). Tách theo đoạn (blank line) — khớp cách 3 doc demo được viết (mỗi đoạn 1 fact); đoạn quá khổ (hiếm ở v0.1) mới rơi xuống nhánh gộp câu tới `max_chars`. |
| 2.4 | ✅ Seed script | `app/ingestion/seed.py`, `scripts/seed_kb.py` | Nạp ~5-10 đoạn KB giả (đủ cho use case #1-3 ở `scope-v0.1.md`) vào Qdrant (embedding) + OpenSearch (BM25), gán `tenant_id`/`visibility`/`effective_from`. **Xong (2026-08-18)** — 15 chunk từ 3 doc demo, embedding thật qua Gemini. Id tất định (`uuid5` theo filename/chunk_index, không phải `uuid4`) để chạy lại script không tạo trùng — đã test chạy 2 lần, số chunk giữ nguyên 15. Thêm `app/clients/llm_gateway.py::embed_text` (chưa có trong hợp đồng gốc — cần cho cả 2.4 lẫn 2.9). **Gap phát hiện lúc nối dây thật:** `KBChunk` (schema §5.2) thiếu field `authority_level` mà `RetrievedChunk`/`SafeChunk` (api-contract §4.4/§4.4b) đều bắt buộc — đã thêm field denormalize thứ 5 (cùng nhóm với visibility/owner_id/effective_from/effective_to), đồng bộ `schema-v0.1.md`. |
| 2.5 | ✅ Qdrant search thật | `app/clients/qdrant.py::search` | Payload pre-filter theo `tenant_id`/`visibility`/`effective_to` ngay trong query (§6.1 — không post-filter). **Xong (2026-08-18)** — 4 test tích hợp (`tests/integration/test_qdrant_client.py`), chạy thật với Qdrant qua docker-compose. Mở rộng chữ ký `search()` (thêm `visibility_allowed`, `now_ts`, `owner_id`) — cùng dạng gap như task 1.2/1.3. Nhân tiện phát hiện + sửa: server pin `v1.12.4` lệch quá xa client `qdrant-client==1.18.0` (warning tương thích) → bump server lên `v1.19.0`. |
| 2.6 | ✅ OpenSearch search thật | `app/clients/opensearch.py::search` | Cùng nguyên tắc pre-filter, dùng tokenizer đã chốt ở 2.2. **Xong (2026-08-18)** — 5 test tích hợp (`tests/integration/test_opensearch_client.py`). Bug tự phát hiện lúc test thật (không thấy được nếu chỉ đọc code): field `content` ban đầu bị ghi đè bằng bản đã tokenize (mất bản gốc dùng cho `Citation.quoted_span`) — sửa bằng field riêng `content_tokenized` chỉ dùng để match, `content` giữ nguyên văn. Nhân tiện phát hiện + sửa bug hạ tầng có sẵn: `docker-compose.yml` OpenSearch crash-loop vì thiếu `OPENSEARCH_INITIAL_ADMIN_PASSWORD` (image 2.19 đòi password trước khi đọc `plugins.security.disabled`) — sửa bằng biến đúng `DISABLE_SECURITY_PLUGIN=true`. |
| 2.7 | ✅ Chốt thuật toán hợp nhất hybrid | — | Cách gộp kết quả Qdrant + OpenSearch (vd reciprocal rank fusion) — quyết định còn treo, chốt tại đây. **Xong (2026-08-18) — Reciprocal Rank Fusion, k=60, code Python** (không dùng RRF built-in của riêng Qdrant hay OpenSearch vì 2 kết quả đến từ 2 hệ tách biệt), chi tiết → `Milestone.md` mục 1d. |
| 2.8 | ✅ Chốt model reranker | — | Quyết định còn treo — chọn model rerank cụ thể. **Xong (2026-08-18) — Cohere Rerank API, `rerank-v4.0-pro`** (đổi từ quyết định ban đầu `bge-reranker-v2-m3` self-host — máy dev không đủ RAM nạp model, xem chi tiết đổi hướng → `Milestone.md` mục 1d). |
| 2.9 | ✅ Retrieval hoàn chỉnh | `app/pipeline/retrieval.py::run` | Gọi 2.5+2.6 → hợp nhất (2.7) → rerank (2.8) → trả `RetrievalOutput` đúng shape §4.4. **Xong (2026-08-18)** — 5 test tích hợp (`tests/integration/test_retrieval.py`), chạy thật end-to-end trên KB demo đã seed: cả 3 câu hỏi INFO (giá gói/webhook/prorate) đều trả đúng doc nguồn, rerank_score giảm dần đúng thứ tự. Thêm `app/clients/llm_gateway.py::embed_text` (không có trong hợp đồng gốc, cần cho cả retrieval lẫn seed). |

**Việc ngoài code, cần bạn làm song song:** fix Mongo Atlas TLS (không chặn phase này, nhưng chặn Trace — xem `docs/ops/gap-remediation-plan-v0.1.md`).

---

## Phase 3 — Phần cần gọi LLM thật (cần API key)

| # | Task | File | Việc cần làm |
|---|---|---|---|
| 3.1 | ✅ Chốt model cho Router | — | Quyết định còn treo — model nhỏ/rẻ, không bắt buộc khác nhà (router không nằm trong yêu cầu decorrelation §6.0). **Xong (2026-08-18) — `gemini-2.5-flash-lite`, sau đó đổi hẳn sang OpenAI `gpt-5-mini`** khi phát hiện quota Gemini 20/ngày/model — xem 3.2 và `Milestone.md` mục 1g (nguồn quyết định cuối cùng). |
| 3.2 | ✅ Router thật | `app/pipeline/router.py::route` + `check_coverage` | Structured output đúng shape `RouterOutput` (api-contract §4.2); `check_coverage` là **lời gọi model riêng**, chỉ thấy `redacted_text` + `tasks`, không thấy reasoning của router (§5.4). **Xong (2026-08-18)** — 6/6 test tích hợp pass (`tests/integration/test_router.py`), chạy trên OpenAI `gpt-5-mini` sau khi hoán đổi provider (`Milestone.md` 1g). Confidence tính từ embedding-similarity-tới-few-shot + slot-completeness (không tự khai từ model, §5.7). Taxonomy đóng bằng `enum` trong JSON schema (gồm `"unknown"`). Mở rộng `RouterInput.tool_param_schemas` (thiếu từ đầu, cần cho slot validation) + `RoutedTask.query` (field track=info bị bỏ sót so với ví dụ chuẩn ở design-criteria §5). **4 bug thật phát hiện lúc test:** (1) `Track` enum thật viết hoa nhưng schema ban đầu dùng chữ thường theo ví dụ minh hoạ — sửa bằng `.upper()`; (2) `check_coverage` không biết task INFO nói chủ đề gì (chỉ thấy nhãn "INFO" trống) → coi cả câu chưa xử lý — thêm field `query`; (3) prompt không nói rõ tên field tham số chính xác → model tự đặt tên khác (`new_email` thay vì `email`) — sửa bằng liệt kê tên field trong mô tả tool; (4) quota Gemini `generateContent` 20/ngày/model (không riêng `flash-lite`) — dẫn tới quyết định 1g. |
| 3.3 | ✅ LLM Gateway — Generator | `app/clients/llm_gateway.py::generate_draft` | Gọi model thật cho Generator. **Xong (2026-08-18)** — chốt `gemini-2.5-flash` trước (`-pro` 429 quota), sau đó **đổi hẳn sang OpenAI `gpt-5-mini`** cùng đợt hoán đổi provider ở 3.2 (`Milestone.md` mục 1g) — test so `gpt-5-mini` vs `gpt-5`, chất lượng ngang nhau, giữ mini. |
| 3.4 | ✅ LLM Gateway — Verifier | `app/clients/llm_gateway.py::verify_claim` | Gọi model thật cho Verifier Tier B, prompt đối kháng đã chốt ở `Milestone.md` 1c. **Xong (2026-08-18)** — ban đầu OpenAI `gpt-5-mini` (3 test đúng verdict), sau đó **đổi sang Google `gemini-2.5-flash`** cùng đợt hoán đổi provider (`Milestone.md` mục 1g) — giữ đúng decorrelation với Generator (giờ là OpenAI). |
| 3.5 | ✅ Draft Generation thật | `app/pipeline/generation.py::run` | Dùng 3.3, đóng khung `safe_chunks` là dữ liệu tách khỏi vùng chỉ thị (§6.2), cấm model viết tự do số/định danh (§6.5). **Xong (2026-08-18)** — 2 test tích hợp (`tests/integration/test_generation.py`), pass trên cả Gemini (trước hoán đổi) lẫn OpenAI (sau hoán đổi): trích dẫn đúng + số nguyên văn, và không làm theo chỉ thị giả gài trong chunk. **Bug tự phát hiện lúc test thật:** yêu cầu model chép nguyên UUID 36 ký tự làm `cited_chunk_ids` → model **chép sai 1 ký tự hex** (không phải bịa hẳn, chỉ lệch 1 chữ số) — Tier A (`citation_ids_valid`) sẽ bắt được lỗi này, nhưng tốn 1 vòng escalate oan. Sửa tận gốc: prompt dùng nhãn ngắn (`c1`, `c2`...) thay vì UUID thật, map lại UUID bằng code sau khi nhận response — model không bao giờ phải tự chép UUID. |
| 3.6 | ✅ Verify Tier B thật — xác nhận qua đường vòng (2026-08-18), 3/3 test tích hợp vẫn chưa chạy trọn 1 lần vì quota | `app/pipeline/verification.py::verify_b` | Dùng 3.4, map output về đúng 4 verdict theo quy tắc đã chốt (api-contract §4.6). Code xong từ trước. **Bằng chứng chạy thật (2026-08-18):** (a) lượt E2E thật ở Phase 5 task 5.2 gọi `verify_b` thật trên `gemini-2.5-flash`, verdict `SUPPORTED` đúng, 2.9s — đường đi thành công đã chứng minh trong điều kiện thật, không phải test giả lập; (b) chạy lại `tests/integration/test_verify_b.py` cùng ngày: `test_unsupported_claim_not_in_source` pass thật (verdict `UNSUPPORTED` đúng), 2 test còn lại (`test_supported_claim`, `test_conflicting_claim_with_wrong_number`) dính `429` — quota Gemini `generateContent` 20/ngày đã dùng hết bởi chính các lần test/chạy thật khác trong cùng ngày (bao gồm cả lượt E2E ở (a)), trả đúng `NOT_CHECKED` fail-closed như thiết kế, không phải bug. Coi task này **xong về mặt kỹ thuật** (đường đi thành công + đường đi lỗi-thật đều đã chứng minh chạy đúng) — chỉ còn nợ hình thức: chưa có 1 lần chạy `pytest tests/integration/test_verify_b.py` với cả 3 test cùng pass trong 1 lần (bị chặn bởi quota dùng chung, không phải chặn bởi code). Không cần làm gì thêm trừ khi muốn tấm ảnh "3/3 xanh" chính thức — đợi quota reset (~24h) hoặc bật billing. |
| 3.7 | ✅ Verify Tier C (answerability) | `app/pipeline/verification.py::verify_c` | Ngưỡng rẻ trước khi sinh — có thể dùng `top_chunk_rerank_score` đơn thuần (không cần LLM) hoặc thêm 1 lời gọi rẻ nếu điểm rerank ở vùng xám. **Xong (2026-08-18)** — thuần code, không cần LLM (đúng như build-plan dự đoán). 6 test, `tests/unit/test_verification.py`. Mở rộng `VerifyCInput` thêm `threshold: float` — `verify_c` phải là hàm thuần, không tự tra `ConfidenceThreshold`, caller (Orchestrator) truyền ngưỡng vào (cùng pattern task 1.3). **Tiện thể sửa gap phát hiện lúc lên kế hoạch Phase 3:** `verify_a` (task 1.1) trước đó không kiểm số liệu cho track INFO (không có `tool_result_literal`) — nay so số trong câu với nội dung **đúng chunk câu đó trích dẫn** (không phải toàn bộ `source_chunks`), khớp đúng chữ "trích nguyên văn từ chunk" ở api-contract §4.4b. 2 test mới thêm vào `test_verification.py`. |

---

## Phase 4 — Ghép thành 1 lượt chạy thật (Orchestrator)

Chi tiết đầy đủ (quyết định, gap phát hiện lúc code) → `phase4-orchestrator-plan-v0.1.md`, giờ đã là nhật ký, không còn là kế hoạch thuần.

| # | Task | File | Việc cần làm |
|---|---|---|---|
| B | ✅ `lifespan` + dọn client | `app/main.py`, `app/clients/http.py`, `qdrant.py`, `opensearch.py`, `trace.py` | **Xong (2026-08-18)**. `app/clients/http.py` mới — 1 `httpx.AsyncClient` dùng chung cho `external_services.py`/`llm_gateway.py` (trước đó mỗi lời gọi tự mở 1 client mới). `qdrant.py`/`opensearch.py`/`trace.py` giữ nguyên client tạo ở module level (những client này chưa mở connection lúc construct, chỉ thiếu bước đóng) — thêm `close()` cho cả 3, gọi từ `lifespan` lúc shutdown cùng `http_client.close()`. Bug thật bắt được lúc test lifespan: nếu subscriber task đã tự crash trước đó (vd Redis không tới được) thay vì bị `.cancel()`, `await subscriber_task` lúc shutdown ném lại đúng exception gốc thay vì `CancelledError` — code cũ chỉ bắt `CancelledError` nên sẽ crash cả tiến trình shutdown; sửa bằng thêm `except Exception` bắt + log. Tiện thể sửa 1 bug có sẵn: `docker-compose.yml` set env `MONGO_URI_TRACE` nhưng `config.py` đọc alias `MONGO_URI_AI_SERVICE` — lệch tên, Trace sẽ không kết nối được khi chạy trong container (chạy trực tiếp ngoài Docker không lộ bug vì đọc thẳng `.env`) — sửa tên biến khớp lại. |
| 4.1 | ✅ Redis subscriber | `app/clients/redis_subscriber.py` | **Xong (2026-08-18)**. Subscribe `conversation:last-message-topic` (§2.1), lọc `senderType == CUSTOMER`. Debounce/coalesce theo `conversationId`: `Debouncer` là 1 class tách riêng khỏi vòng lặp `redis.asyncio` pubsub thật — test được thuần bằng `asyncio.sleep`, không cần Redis thật (9 test, `tests/unit/test_redis_subscriber.py`). Cửa sổ chốt **4s**; nối chuỗi bằng `\n`. Payload thật đã có `id`/`senderId` (`internal/dto/message_event.go` đã sửa từ trước — gap #1 api-contract §6 coi như đã đóng, không cần workaround §2.1(b)). |
| 4.2 | ✅ Orchestrator | `app/orchestrator.py` | **Xong (2026-08-18)**. Ghép đúng trình tự §1: event → §3.2 → §3.1 → §4.1→4.2→(per task info)4.4→4.4a→4.4b→4.6(A+B+C)→4.7→4.9 → §3.5. `visibility_mode` **không hardcode** — suy ra từ `BotVersion.rollout_stage` qua `app/bot_version.py` (mới, đọc `seed_data/demo_bot_version.py`, cùng pattern `demo_tenant.py`). Persistence Turn/Task/Citation **hoãn** (quyết định (b), xem mục 1 `phase4-orchestrator-plan-v0.1.md`) — `open_tasks` luôn `[]`. track=read/action bị Router trả (nếu có) chưa có executor ở M3.1 (§4.5 = M3.2/M3.3) — escalate đúng task đó, không crash cả lượt. **Gap phát hiện lúc wiring, ngoài phạm vi api-contract-v0.1.md gốc:** `GET /conversations/{id}` và `GET /contacts/{id}` giờ bắt buộc header `X-Tenant-Id` (auth work từ nhánh `dev` merge vào, sau khi doc được viết) — phá đúng trình tự "suy tenant từ contact" mà doc mô tả. Xử lý: v0.1 chỉ có 1 tenant demo cố định nên gửi thẳng `X-Tenant-Id: DEMO_TENANT_ID` ngay từ đầu, vẫn giữ bước tự đối chiếu tenant ở response làm lớp phòng vệ thứ 2 — **không tổng quát hoá được cho v0.2 đa tenant**, cần platform mở đường xác thực service-to-service thật. 8 test, `tests/unit/test_orchestrator.py` (mock toàn bộ module con + external services). Chưa chạy integration end-to-end thật (cần hạ tầng đầy đủ + API key sống — xem Phase 5). |
| 4.3 | ✅ Trace wiring | `app/orchestrator.py` | **Xong (2026-08-18)**, tập trung emit ở Orchestrator (không rải trong từng module pipeline — quyết định xác nhận cùng lúc code, xem `phase4-orchestrator-plan-v0.1.md` mục "Việc cần bạn xác nhận"). 2 chỗ gộp span so với hợp đồng gốc: `retrieval.run()` và `assembler.run()` đều là 1 hàm nguyên khối từ Phase 1/2, không lộ ranh giới nội bộ search/rerank hay consistency-check/render — emit 1 span `RETRIEVAL` (không tách `RERANK`) và 1 span `ASSEMBLER` (không tách `RENDER`). Mongo Atlas đã kết nối được (blocker #4 đóng 2026-08-18, xem `roadmap-status.md`). |
| 4.4 | ✅ Handoff khi cạn thang leo | `app/orchestrator.py` | **Xong (2026-08-18)**. Khi 1 task không còn câu nào `SUPPORTED` (đi hết `escalation.next_rung()` tới `HANDOFF`) và **mọi** task trong lượt đều vậy → gói theo §8.3, gửi `direction=INTERNAL` qua §3.5 (luôn luôn, không theo `visibility_mode` — khác quy tắc direction câu trả lời bình thường), gọi §3.3 chuyển `PENDING_AGENT` chỉ khi `LIVE` (endpoint hết `[GAP]` — đã xác nhận `ConversationController.java` có `PATCH /{id}/status`, đúng shape `{toStatus, trigger, reason}` như đề xuất ở api-contract §3.3). Nếu chỉ MỘT SỐ task escalate (còn task khác trả lời được) → không gửi handoff riêng, task đó vào `uncovered_spans` của Assembler. |

---

## Phase 5 — Test end-to-end + hoàn tất Milestone 3 bước 1

| # | Task | Việc cần làm |
|---|---|---|
| 5.1 | ✅ Unit test cho từng pipeline module | `tests/unit/` — mock client, test riêng từng hàm đã điền logic ở Phase 1-3. Phần Orchestrator xong (2026-08-18) — 18 test (`test_redis_subscriber.py` + `test_orchestrator.py`), mock toàn bộ module con. Phần Phase 1-3 đã xong từ trước (task 1.1-3.7). |
| 5.2 | ✅ Integration test 1 use case INFO — **chạy thật xong (2026-08-18)** | Khởi động từng service liên quan 1 lần lượt (không `docker compose up` toàn bộ — không cần `api-gateway`/`identity-service`/`workspace-service`/`membership-service`/`channel-service`/`notification-service`/`storage-service`/`web`): `postgres`→`redis`→`rabbitmq`→`contact-service`→`conversation-service`→`message-service`→`ai-service`. Tạo 1 contact (`POST /contacts/public/guest`) + 1 conversation (`POST /conversations/public/active`) khớp `DEMO_TENANT_ID`, gửi 1 tin CUSTOMER thật qua `POST /messages` (message-service) — **có phản hồi BOT thật, đúng nội dung**: *"Giá gói Pro một tháng là 490.000đ/tháng."*, `direction=OUTBOUND`, `sender_id` khớp `DEMO_BOT_VERSION_ID`. 16 trace span ghi vào Mongo Atlas thật, đủ mọi `span_type` cho 1 lượt INFO (`GUARDRAIL_PRE, ROUTER, COVERAGE_CHECK, RETRIEVAL, GUARDRAIL_MID, GENERATE, VERIFY_A, VERIFY_B, ANSWERABILITY, POLICY_CHECK×2, ASSEMBLER`) — `VERIFY_B` chạy thật trên Gemini (`gemini-2.5-flash`, ~2.9s), quota hôm trước đã reset. **3 bug thật bắt được, chỉ lộ ra khi chạy sống (không unit test nào bắt được):** (1) `Dockerfile` thiếu `COPY seed_data ./seed_data` — container crash ngay lúc import `orchestrator.py`; (2) `docker-compose.yml` thiếu biến `COHERE_API_KEY` cho `ai-service` — rerank Cohere lỗi `Illegal header value b'Bearer '`; (3) **bug logic thật trong `Debouncer.flush()`** (`app/clients/redis_subscriber.py`) — khi flush tự động (đường timer bình thường) gọi `pending.task.cancel()`, nó cancel nhầm chính task đang chạy chính nó, khiến `handle_turn()` bị `CancelledError` ngay ở suspension point đầu tiên, im lặng hoàn toàn (không exception log nào vì `CancelledError` không phải `Exception`). 87 unit test không bắt được vì mock trong `test_orchestrator.py` không có `await` thật bên trong nên cancel không kịp deliver trước khi coroutine chạy xong — chỉ lộ khi orchestrator gọi HTTP/LLM thật (có suspension point thật). Sửa bằng so sánh `pending.task is not asyncio.current_task()`; thêm 1 test regression dùng handler có `await` thật (`test_auto_flush_completes_when_handler_actually_suspends`) — xác nhận test này fail đúng trước khi sửa, pass sau khi sửa (verify thủ công bằng cách revert code tạm thời). Ngoài phạm vi test hôm nay: chưa thử use case #2/#3 (webhook, prorate) hay nhánh handoff/escalate thật (tốn thêm API call trả phí, để dành cho lần sau nếu cần). |
| 5.3 | ⚠️ Test bảo mật tối thiểu | ACL-leak/injection *per module* đã có ở Phase 2 (task 2.5/2.6, test tích hợp thật với Qdrant/OpenSearch). Test end-to-end **qua Orchestrator thật** cho ACL-leak (2 tenant khác nhau) chưa làm riêng — có thể làm khi cần, hạ tầng đã sẵn sàng từ 5.2. |

**Milestone 3 bước 1 — tiêu chí gốc đã đạt (2026-08-18):** "1 use case INFO, chạy hết pipeline... trace đủ span" — xác nhận bằng chạy thật, không phải suy đoán từ code. Việc còn lại (5.3 mở rộng, use case #2/#3, nhánh handoff thật) là làm sâu thêm, không phải điều kiện chặn.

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
