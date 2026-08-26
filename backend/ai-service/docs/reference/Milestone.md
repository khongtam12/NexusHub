Milestone 1 — Đóng nốt phần thiết kế còn lại (chưa code)

Ba việc này nên làm trước, không phải vì thích thiết kế nhiều, mà vì mỗi cái chặn đường nếu bỏ qua:

1a. Hợp đồng API (bước 3 đã hẹn từ trước). Request/response cụ thể giữa Orchestrator ↔ Router ↔ Retrieval ↔ Verifier ↔ Assembler, và giữa ai-service ↔ 4 service ngoài (subscribe Redis topic nào, gọi endpoint nào của contact/conversation/message/channel-service, payload gì). Không có cái này thì không biết module nào implement trước không vỡ hợp đồng với module sau.

**Cập nhật (2026-08-09):** rà lại pipeline sau khi chốt 1c, phát hiện 2 bước chưa có hợp đồng dù đã được yêu cầu ở `design-criteria.md` (Guardrail Mid §6.2, Draft Generation) — đã bổ sung vào `api-contract-v0.1.md §4.4a/§4.4b` (chi tiết ở đó, không lặp lại đây).

1b. Chốt công nghệ — **đã chốt (2026-08-09)**, sau khi bàn từng mục (không nhận nguyên khuyến nghị ban đầu):

| Quyết định | Đã chốt | Lý do / lưu ý |
|---|---|---|
| Ngôn ngữ/framework ai-service | **Python (FastAPI)** | Hệ sinh thái NLP tiếng Việt (`underthesea`, PhoBERT, `sentence-transformers`) chỉ có binding tốt ở Python — cần cho verifier NLI (1c) và retrieval. Chấp nhận thêm ngôn ngữ thứ 3 (bên cạnh Java/Go) vì ai-service khác bản chất các service CRUD còn lại. |
| Vector store | **Qdrant** (service riêng, không dùng pgvector) | Đổi khỏi khuyến nghị gốc (pgvector) — chọn hạ tầng chuyên dụng thay vì tận dụng Postgres. Mô hình filter theo payload tại thời điểm query khớp thẳng yêu cầu bắt buộc ở `design-criteria.md §6.1`: pre-filter tại tầng index theo `tenant_id`/`visibility`/`owner_id`/hiệu lực thời gian, resolve tại thời điểm truy vấn (không snapshot). |
| BM25/full-text | **OpenSearch** (service riêng, không dùng Postgres FTS) | Đổi khỏi khuyến nghị gốc — license Apache 2.0 mở hoàn toàn (khác Elasticsearch từ bản 7.11+ đã đổi sang SSPL/Elastic License). Cân nhắc gộp chung với Qdrant vào 1 cluster OpenSearch (nó có k-NN vector built-in) nhưng **quyết định tách riêng** — mỗi hệ chuyên một việc, đổi lại thêm 2 hạ tầng mới thay vì 1. |
| ⚠️ Lưu ý chung cho cả 2 lựa chọn trên | | **Cả Postgres FTS lẫn OpenSearch đều không có sẵn analyzer tiếng Việt trong core** (chỉ có `english`, `french`, ... built-in) — đổi hạ tầng không giải quyết vấn đề này, chỉ giảm gánh vận hành. Vẫn cần bước tokenize tiếng Việt riêng (`underthesea` trước khi index, hoặc plugin phân tích tiếng Việt cộng đồng cho OpenSearch) trước khi ghi vào full-text index — effort chưa nằm trong ước lượng ban đầu, cần tính vào lúc lên lịch code. |
| LLM provider | **Đã gán vai trò cụ thể (2026-08-09):** generator = **Google (Gemini)**, verifier Tier B = **OpenAI (gpt-5-mini)** | Generator và verifier Tier B phải khác nhà cung cấp, đúng nguyên tắc decorrelation §6.0 — hai vai trò này giờ đã khác nhà. Anthropic (Claude) chưa gán vai trò, giữ làm dự phòng/mở rộng sau (router, hoặc verifier thay thế). Cả 3 đã có key sẵn — đủ điều kiện, chưa cần đăng ký thêm. |
| Nơi lưu Trace | **MongoDB Atlas** (không còn Mongo local) | Giữ theo khuyến nghị gốc (`schema-v0.1.md §7.2`: khối lượng lớn, append-only, JSON tự do, TTL retention). **Cập nhật 2026-08-09**: đã dọn bỏ hẳn container `mongodb` local khỏi `docker-compose.yml` (chuẩn hoá 100% dùng Atlas, theo quyết định của bạn) — nghĩa là **không còn phương án dự phòng offline**. Trace bắt buộc phải chờ Atlas kết nối được (đang lỗi TLS handshake — xem `gap-remediation-plan-v0.1.md`) trước khi code/test phần này thật; nếu cần test tạm trong lúc chờ fix, phải tự dựng container mongo rời ngoài stack chính, không có sẵn nữa. |

**Hạ tầng mới cần thêm vào `docker-compose.yml` khi bắt đầu code ai-service (chưa làm ở bước 1b, chỉ ghi nhận quyết định):** Qdrant, OpenSearch. Chưa wiring lúc này vì chưa có code nào cần chạy thật.

1c. Spike verifier NLI tiếng Việt — **đã chốt (2026-08-09), chưa code.**

Phương án (a) của `design-criteria.md §6.4` — LLM khác nhà cung cấp làm verifier, không phải model NLI chuyên dụng hay dịch-rồi-NLI; bỏ qua đo recall so sánh 3 phương án (quyết định có chủ đích, chấp nhận rủi ro không đo trước). Verifier = OpenAI `gpt-5-mini`, generator = Google Gemini (khác nhà, đúng §6.0). **Chi tiết prompt, quy tắc map nhãn, batching, luồng escalate → `api-contract-v0.1.md §4.4b/§4.6`, không lặp lại ở đây.**

1d. 4 quyết định kỹ thuật của Retrieval (build-plan-v0.1.md Phase 2) — **đã chốt (2026-08-18)**, tra cứu thật qua PyPI/HuggingFace/docs chính thức (không đoán từ trí nhớ, đúng nguyên tắc cuối `build-plan-v0.1.md`):

| Quyết định | Đã chốt | Lý do / lưu ý |
|---|---|---|
| Embedding model tiếng Việt | **Google `gemini-embedding-001`** qua Gemini API (`google-genai` SDK) | Đứng đầu MTEB Multilingual leaderboard, có `task_type` riêng cho query vs document (đúng bản chất retrieval bất đối xứng), đã có API key sẵn (không cần vendor mới). Né hoàn toàn rủi ro tương thích torch/Python 3.14 vì gọi API, không self-host. Có `gemini-embedding-2` mới hơn (multimodal) nhưng đổi cách truyền `task_type` sang prompt string, tài liệu chưa ổn định bằng — chọn `-001` (GA), xem lại `-2` sau. Phương án tự host cân nhắc: `BAAI/bge-m3` (self-host qua `sentence-transformers`/`FlagEmbedding`) hoặc fine-tune tiếng Việt `AITeamVN/Vietnamese_Embedding` (mạnh trên benchmark pháp lý VN nhưng là model cộng đồng, chưa kiểm chứng tổng quát) — giữ làm dự phòng nếu sau này cần né chi phí API/không muốn gửi dữ liệu ra ngoài. |
| Tokenize tiếng Việt cho OpenSearch | **`underthesea` pre-tokenize** (`word_tokenize()` phía Python trước khi index) + analyzer `whitespace` trong OpenSearch trên text đã tách từ | `underthesea` PyPI v9.5.0 (2026-05-17), yêu cầu Python ≥3.10, **có khai báo tương thích Python 3.14 tường minh** — rủi ro tích hợp thấp. Gộp đúng từ ghép tiếng Việt ("Quảng Trị" → 1 token) mà whitespace-split thường sẽ tách sai, cải thiện độ chính xác khớp từ của BM25. Phương án plugin phân tích tiếng Việt gốc cho OpenSearch (`duydo/opensearch-analysis-vietnamese`) bị loại — không có release đóng gói sẵn (phải tự build Maven), bảng tương thích chỉ xác nhận tới OpenSearch 2.9.0, không có bằng chứng chạy được trên 2.19.1 (bản đang dùng) — rủi ro bảo trì quá cao cho lựa chọn chính. |
| Thuật toán hợp nhất hybrid (Qdrant + OpenSearch) | **Reciprocal Rank Fusion (RRF), `k=60`, code Python (`app/pipeline/retrieval.py`)**, công thức `score(d) = Σ 1/(k + rank_i(d))` trên 2 danh sách rank | `k=60` là hằng số chuẩn từ paper gốc (Cormack et al. 2009) và cũng là default của RRF built-in ở cả Elasticsearch lẫn OpenSearch (`score-ranker-processor`, từ 2.19) — giữ nhất quán dù tự code. Phải tự code ở tầng Python, **không dùng RRF built-in của riêng Qdrant** (`RrfQuery` chỉ gộp nhiều prefetch *trong cùng* Qdrant, default `k=2` khác hẳn quy ước paper) hay **của riêng OpenSearch** (hybrid pipeline chỉ gộp query chạy *trong cùng* OpenSearch) — vì 2 danh sách kết quả của mình đến từ 2 hệ tách biệt. RRF chỉ cần rank, không cần chuẩn hoá điểm số (cosine similarity vs BM25 relevance score không cùng thang đo, chuẩn hoá dễ vỡ theo corpus) — phù hợp hơn weighted-score cho KB demo nhỏ, không muốn tay chỉnh trọng số. |
| Model reranker | ~~`BAAI/bge-reranker-v2-m3` self-host~~ → **Cohere Rerank API, model `rerank-v4.0-pro`** (đổi 2026-08-18) | Quyết định ban đầu (self-host qua `transformers`) đúng về mặt kỹ thuật (tương thích Python 3.14, đã cài thật) nhưng **không chạy được trên máy dev**: nạp weight 2.1GB bị segfault vì máy chỉ có 7.7GB RAM tổng, ~1.3GB trống lúc Qdrant+OpenSearch đã chạy — đã cô lập nguyên nhân bằng test riêng (torch/transformers tự nó ổn, model nhỏ load ổn, chỉ sập đúng lúc nạp model 2GB này), không phải bug code. Đổi sang Cohere Rerank API — né hoàn toàn giới hạn RAM vì không tải model về máy. Dùng lại `COHERE_API_KEY` cũ (từ `deskbot-ai-core`, đã test HTTP 200). Chọn `rerank-v4.0-pro` (không phải `-fast`) để giữ ưu tiên #1 "độ chính xác" — test trực tiếp: phân tách rõ đoạn liên quan (0.96) khỏi đoạn không liên quan (0.34, 0.19), tốt hơn `-fast` (0.90/0.17/0.09) trên cùng bộ câu hỏi tiếng Việt. `torch`/`transformers` đã gỡ khỏi venv, `app/clients/reranker.py` viết lại dùng `httpx` gọi thẳng Cohere API. |

**Cập nhật 2026-08-18 (lúc code Phase 2 thật):** không dùng SDK `google-genai`/`FlagEmbedding` như dự kiến ban đầu — gọi thẳng REST API qua `httpx` (đã có sẵn dependency) cho cả embedding lẫn rerank, đơn giản hơn và tránh thêm SDK chỉ dùng 1 hàm. `torch`/`transformers` từng cài để tự host reranker rồi gỡ lại — xem quyết định model reranker ở dưới.

1e. Model cho Router — **đã chốt (2026-08-18, build-plan task 3.1)**: **`gemini-2.5-flash-lite`**. Test thật với JSON schema constraint (structured output) trên câu đa ý định (đổi email + hỏi hoá đơn + so sánh gói) — với prompt mơ hồ, model nhầm "so sánh gói Pro/Team" (track=info) thành tra cứu gói của khách (track=read); sau khi thêm quy tắc phân biệt rõ + ví dụ vào prompt, phân rã đúng cả 3 track. Test cả `gemini-2.5-flash` (tier cao hơn) — ra kết quả giống hệt (cùng đúng, cùng sai) → không có lợi ích rõ ràng khi trả thêm tiền, chọn tier rẻ nhất đáp ứng được. Giá: $0.10/1M token input, $0.40/1M token output (ai.google.dev/gemini-api/docs/pricing). Bài học cho task 3.2: lỗi routing ở trên là **vấn đề prompt** (thiếu quy tắc phân biệt info/read), không phải năng lực model — 3.2 phải viết prompt có quy tắc phân biệt tường minh + few-shot từ `seed_data/tools_mock.py`, không đơn thuần liệt kê tool.

1f. Model cho Generator — **đã chốt (2026-08-18, build-plan task 3.3/3.5)**: **`gemini-2.5-flash`**. `gemini-2.5-pro` trả lỗi 404 "no longer available to new users" (phải đổi sang `gemini-3.1-pro-preview`); cả `gemini-3.1-pro-preview` lẫn `gemini-pro-latest` đều trả **429 quota exceeded** ở free tier — không dùng được thực tế nếu chưa bật billing. `gemini-2.5-flash` test thật trên bài sinh câu trả lời có trích dẫn (2 chunk giá gói Pro/Team): trích dẫn đúng, số liệu nguyên văn, không quan sát thấy mất chất lượng — chọn flash, không chờ nâng cấp lên pro. Nếu sau này bật billing và thấy flash không đủ (vd câu trả lời phức tạp hơn 3 use case v0.1), cân nhắc lại `gemini-3.1-pro-preview`.

**Bug tự phát hiện lúc test task 3.5 thật:** yêu cầu model chép nguyên UUID 36 ký tự để trích dẫn (`cited_chunk_ids`) → model chép **sai 1 ký tự hex** trong 1 lần test (không phải bịa hẳn, một lỗi tinh vi khó thấy bằng mắt). Tier A (`citation_ids_valid`, task 1.1) sẽ bắt được vì UUID sai không khớp `chunk_id` thật nào — nhưng tốn 1 vòng escalate oan cho lỗi lẽ ra tránh được. Sửa tận gốc ở `app/pipeline/generation.py`: prompt dùng nhãn ngắn (`c1`, `c2`...) thay UUID thật, map lại UUID bằng code sau khi nhận response — loại bỏ hẳn khả năng model tự chép sai UUID, không chỉ dựa vào lớp kiểm tra phía sau bắt lỗi.

1g. **Hoán đổi nhà cung cấp Generator ↔ Verifier — đã chốt (2026-08-18, phát hiện lúc test task 3.2).** Ban đầu: Generator = Gemini, Verifier Tier B = OpenAI (1c/1f). Lúc test Router (dùng `gemini-2.5-flash-lite`) va phải quota free-tier Gemini: `GenerateRequestsPerDayPerProjectPerModel-FreeTier = 20` — **20 request/ngày cho MỖI model**, xác nhận trực tiếp từ body lỗi 429 (không phải đoán). Ban đầu tưởng đổi model (`flash-lite` → `flash`) sẽ né được, nhưng test lại cho thấy `flash` cũng bị đúng giới hạn 20/ngày — đây là giới hạn cấp tài khoản free-tier, không phải đặc thù 1 model.

Vì 3 vai trò (Generator, Router, Verifier) trước đó chia nhau đúng 1 quota 20/ngày của Gemini, chỉ cần test bình thường trong 1 phiên làm việc là cạn. Người dùng xác nhận: không có key Anthropic, chỉ có OpenAI đang trả phí (không bị giới hạn 20/ngày kiểu free-tier), muốn giải quyết dứt điểm chứ không vá tạm.

**Quyết định:** hoán đổi hẳn vai trò nhà cung cấp, không chỉ đổi model trong cùng 1 nhà:
- **Generator = OpenAI `gpt-5-mini`** (đổi từ `gemini-2.5-flash`)
- **Router = OpenAI `gpt-5-mini`** (đổi từ `gemini-2.5-flash-lite`/`flash`)
- **Verifier Tier B = Google `gemini-2.5-flash`** (đổi từ OpenAI `gpt-5-mini`)

**Vẫn giữ đúng decorrelation (§6.0):** Generator và Verifier vẫn khác nhà cung cấp — chỉ đổi bên nào đóng vai nào, không bỏ nguyên tắc. Test so sánh `gpt-5-mini` vs `gpt-5` cho vai trò Generator trên bài sinh câu trả lời có trích dẫn: chất lượng ngang nhau (cả 2 trích dẫn đúng, số liệu nguyên văn) — giữ `gpt-5-mini`, không cần tier cao hơn. OpenAI hỗ trợ structured output nghiêm ngặt (`response_format: json_schema, strict: true`) tương đương Gemini `responseSchema` — xác nhận bằng test thật trước khi chuyển toàn bộ 2 file `router.py`/`generation.py` sang schema format của OpenAI (chữ thường, `additionalProperties: false`, mọi field đều `required`).

**Vì sao đây là giải pháp cho cả hiện tại lẫn tương lai gần:** Verifier Tier B là vai trò tốn nhiều lệnh gọi nhất (1 lần/câu, không phải 1 lần/lượt như Router hay Generator) — trước đây nó phải cạnh tranh quota Gemini với 2 vai trò kia; giờ nó dùng riêng trọn 20/ngày một mình. Router + Generator (2 vai trò tốn lệnh gọi nhiều thứ nhì) chuyển hẳn sang OpenAI trả phí — không còn giới hạn 20/ngày.

**Vẫn còn 1 việc chưa dứt điểm hoàn toàn (không giấu):** 20 request/ngày vẫn không đủ cho traffic thật ở bất kỳ vai trò nào, kể cả khi chỉ còn Verifier dùng Gemini. Trước Milestone 5 (rollout thật với end-user), **bắt buộc bật billing cho Gemini API key** — việc hoán đổi hôm nay giải quyết đúng bài toán trước mắt (dev/test không bị chặn giữa chừng), không phải giải pháp production. Ghi nhận tường minh để không quên, không phải vấn đề "để đó".

**Cập nhật kiến trúc ngay sau đó (cùng ngày 2026-08-18):** bạn phản hồi lần hoán đổi trên tuy đúng nhưng **cứng nhắc** — đổi provider phải sửa cả `llm_gateway.py` lẫn viết lại schema trong `router.py`/`generation.py` (Gemini dùng type chữ hoa, OpenAI dùng chữ thường + `additionalProperties:false`). Nếu sau này đổi sang Anthropic thì lại sửa lại từ đầu. Yêu cầu: đổi provider chỉ sửa **đúng 1 chỗ**, và **hạn chế gọi API thật nhiều lần khi test** (tốn tiền) — nên tập trung viết code đúng trước, chỉ test 1 lần lúc đã hoàn chỉnh.

**Tái cấu trúc `llm_gateway.py`:**
- Thêm `Role` (GENERATOR/ROUTER/VERIFIER) và `Provider` (GEMINI/OPENAI/ANTHROPIC) enum.
- Một bảng `ROLE_CONFIG: dict[Role, tuple[Provider, str]]` duy nhất — nơi **duy nhất** cần sửa khi đổi provider cho 1 vai trò. Bất biến `Role.GENERATOR` ≠ `Role.VERIFIER` (§6.0) kiểm bằng unit test (`test_decorrelation_invariant_generator_and_verifier_differ`), không phải quy ước ngầm.
- `router.py`/`generation.py`/`verification.py` **không còn biết** đang chạy trên provider nào — luôn viết schema theo **1 dialect chuẩn duy nhất** (JSON Schema chữ thường, giống chuẩn OpenAI) và gọi `llm_gateway.generate_draft()`/`route_call()`/`verify_claim()`. `llm_gateway.py` tự chuyển đổi schema sang đúng dialect Gemini (`_to_gemini_schema`: viết hoa `type`, bỏ `additionalProperties`) nếu vai trò đó đang trỏ vào Gemini.
- `_call_anthropic()` đã có sẵn dạng stub (raise `NotImplementedError` kèm hướng dẫn) — thêm Anthropic thật sau này chỉ cần viết đúng 1 hàm này + trỏ `ROLE_CONFIG` vào `Provider.ANTHROPIC`, không đụng file nào khác.
- **Không test lại bằng API nhiều lần trong lúc refactor** — viết `tests/unit/test_llm_gateway.py` (6 test, thuần logic, test hàm `_to_gemini_schema` + bất biến `ROLE_CONFIG`, không gọi API) để xác nhận phần lõi trước. Chỉ chạy **đúng 1 lần** integration test thật (`test_router.py` + `test_generation.py`, 8/8 pass) sau khi tin code đã đúng — theo đúng yêu cầu tiết kiệm chi phí.

**Chưa cài đặt code lúc chốt** — các gói (`google-genai`, `underthesea`, `transformers`, `torch`) sẽ thêm vào `requirements.txt` đúng lúc task dùng tới (2.3 chunker không cần gói nào trong số này; 2.4/2.6/2.9 mới cần) — tránh thêm dependency chưa dùng đến. Task 2.4-2.6, 2.9 (cần Qdrant/OpenSearch chạy thật) đang chờ Docker Desktop được khởi động — xem `roadmap-status.md`.

---
Milestone 2 — Soạn nội dung cho tenant demo (dữ liệu, không phải code) — ✅ Xong (2026-08-18)

- KB: viết 3 tài liệu (giá, hướng dẫn, chính sách) cho use case #1–3, gán authority_level/effective_from. **Xong** — `seed_data/kb/{pricing,feature_guide,policy}.md`, frontmatter YAML + nội dung theo đoạn (cắt chunk thật là việc của task 2.3 chunker, chưa làm ở đây). Kiểm bằng `tests/unit/test_seed_kb_content.py`.
- Tool mock data: dữ liệu giả cho 5 tool (get_invoices, get_subscription, get_account_status, update_notification_email, send_password_reset_link). **Xong** — `seed_data/tools_mock.py`, 1 end-user demo dùng gói Pro (khớp `pricing.md`).
- RouterExample: câu mẫu few-shot cho 5 tool đó (info không cần, theo §5.2). **Xong** — cùng file `seed_data/tools_mock.py`, 4 câu mẫu/tool.
- Ngưỡng khởi tạo: ConfidenceThreshold.source = DEFAULT_CONSERVATIVE cho cả 3 signal_scope. **Xong** — `seed_data/confidence_thresholds.py` (ROUTER=0.75, ANSWERABILITY=0.65, GROUNDING=0.80 — nghiêng escalate, chưa có dữ liệu hiệu chuẩn).

Nội dung này chưa được nạp vào Qdrant/OpenSearch — đó là task 2.4 (`build-plan-v0.1.md`), cần chunker (2.3) và infra có dữ liệu trước.

---
Milestone 3 — Xây theo lát cắt dọc, không xây hết một lượt

Thứ tự có chủ đích — mỗi bước chứng minh phần rủi ro nhất trước khi thêm phần dễ hơn. **Dựng khung code + wiring hạ tầng (bước đầu của mục 1 dưới đây) đã xong** — chi tiết task/thứ tự/tiêu chí xong cho phần code thật của mục 1 → `build-plan-v0.1.md` (danh sách 5 gạch đầu dòng dưới đây giờ chỉ còn là mốc lớn, không đủ chi tiết để code theo nữa).

1. 1 use case INFO, chạy hết pipeline — **chi tiết task → `build-plan-v0.1.md`**.
2. Thêm Read (Tier 0): use case #4–6 — tool execution mock, render template §6.5.
3. Thêm Action (Tier 1): use case #7–8 — idempotency key, ActionAudit.
4. Đa-task trong 1 lượt: ghép 2 use case độc lập trong cùng tin nhắn (kiểu Case 1 trong design-criteria.md) — đây là lúc Coverage Check và Assembler thật sự được bài test, không chỉ chạy đường thẳng 1 task.
5. Tích hợp thật với 4 service ngoài: thay lớp giả lập trong code bằng subscribe Redis topic thật + gọi API contact/conversation/message/channel-service thật.

---
Milestone 3.5 — Nhánh Knowledge Hub (phát sinh ngoài lộ trình gốc, 2026-08-20 → 26)

**Bối cảnh:** sau khi M3.1 chạy được end-to-end, công việc tiếp theo **không phải** mục 2 của Milestone 3 (Read tier 0) như lộ trình gốc định, mà là nối ai-service vào Knowledge Hub. Lý do: Knowledge Hub cần một AI có thật để có nghĩa, và ai-service cần một nguồn tri thức có thật để thoát khỏi 3 file `.md` giả lập. Hai bên chặn nhau, nên làm trước.

**Hệ quả lên lộ trình gốc, nói thẳng để không tự lừa mình:** M3.2 (Read tier 0) **vẫn chưa bắt đầu**, M4 (shadow + hiệu chuẩn) **vẫn bị chặn** bởi đúng thứ đã bị chặn từ đầu — chưa có `FeedbackSignal`. Nhánh 3.5 mở rộng *chiều rộng* (thêm người dùng, thêm nguồn tri thức, thêm mắt xích flywheel) chứ không tiến trên *chiều sâu* của lộ trình gốc. Phạm vi mới ghi ở `spec/scope-v0.2.md`.

3.5a. **Không thêm DB quan hệ nào cho việc đồng bộ tri thức — đã chốt (2026-08-20).** Cách thông thường là có một bảng ánh xạ `knowledge_content_id ↔ document_id` + trạng thái "đã index chưa". Chọn hướng khác: sinh id **tất định** bằng `uuid5` từ `content_id` (`schema-v0.1.md §5.4`). Xử lý lại cùng một event nhiều lần cho ra đúng cùng bộ id, nên idempotent mà không cần bảng nào. **Đánh đổi đã biết và chấp nhận:** hash một chiều, không suy ngược `document_id → content_id` được — Epic 4 phải liệt kê toàn bộ content của tenant rồi băm lại từng cái để dựng bảng tra. Vẫn rẻ hơn việc kéo cả một quyết định persistence vào giữa chừng.

3.5b. **Xoá-rồi-nạp-lại, không phải upsert — đã chốt (2026-08-20).** Nếu bản publish mới có ít đoạn hơn bản cũ (nội dung bị rút ngắn), upsert thuần để sót chunk thừa của bản trước — vẫn retrievable, vẫn được trích dẫn, **không có tín hiệu nào báo**. Đây đúng là lớp bug mà `schema-v0.1.md §5.1` đã cảnh báo từ bước thiết kế, chỉ khác là không có FK cha-con để cascade nên phải xoá tường minh. Bước xoá chạy trước, luôn luôn, kể cả khi tài liệu chưa từng được index.

3.5c. **Cờ kênh `fin_enabled`/`copilot_enabled`, lọc tại tầng index — đã chốt (2026-08-21, B0.5).** Phát hiện lúc điều tra B1.3: `copilotEnabled` tồn tại ở knowledge-service nhưng **không có mặt trong chunk payload**, nên không nhánh nào đọc — bật riêng Copilot (tắt Fin) thì nội dung không bao giờ được index. Một lỗi im lặng hoàn toàn, không lộ ra ở bất kỳ log hay metric nào. Sửa bằng cách denormalize cả 2 cờ xuống từng chunk và lọc bằng pre-filter, **đúng cùng nguyên tắc §6.1 đang áp cho ACL** — không phải cơ chế mới, chỉ là mở rộng cơ chế đã có sang một chiều nữa.

3.5d. **Nới `visibility` của track khách hàng sang `INTERNAL` — đã chốt (2026-08-21, B1.0).** Trước đó chỉ `["PUBLIC"]`. Theo đúng ngữ nghĩa Intercom, "Internal" chỉ nghĩa là *không lên Help Center công khai* — bài Internal có bật Fin vẫn được dùng để trả lời khách; cổng thật chặn/cho là cờ kênh, không phải `visibility`. Sau khi nới, `visibility` ở tầng này chỉ còn chặn `AGENT_ONLY`. **Đây là nới lỏng ACL, và ACL-leak thuộc loại "trượt = chặn ship tuyệt đối" (§9.3) — hiện chưa có ca test nào bảo vệ quyết định này.** Ghi nhận tường minh là nợ, không phải chi tiết bỏ qua được.

3.5e. **Persistence tối thiểu bằng MongoDB cho Epic 3/4 — đã chốt (2026-08-20).** Gap Detection cần đọc lại các lượt handoff sau đó, theo lô; Epic 4 cần thống kê trích dẫn theo tài liệu. Cả hai đòi dữ liệu **sống lâu hơn một lượt** — thứ mà quyết định (b) ở `phase4-orchestrator-plan-v0.1.md §1` đã hoãn. Không mở lại quyết định persistence quan hệ (vẫn treo), mà thêm đúng 2 collection append-only trên MongoDB đã kết nối sẵn cho Trace: `handoffs` + `citations` (`schema-v0.1.md §7.3`). Tách khỏi `traces` dù cùng database, vì trace là dữ liệu quan sát có retention còn 2 cái này là dữ liệu nghiệp vụ — trộn chung nghĩa là chính sách retention sẽ âm thầm xoá mất đầu vào của flywheel.

3.5f. **Copilot mở lối vào thứ hai, tái dùng nguyên độ chặt — đã chốt (2026-08-22, Epic 5.1).** Pipeline gốc chỉ có đúng một lối vào: Redis event từ tin nhắn khách. Không có đường HTTP đồng bộ cho agent đang gõ trả lời. Quyết định: thêm module mới (`copilot/suggest.py`), **không sửa `orchestrator.py`** — module cộng thêm hoàn toàn, không đụng luồng khách hàng đang chạy. Tái dùng đủ retrieval + guardrail mid + generation + verify A/B/C với **cùng một luật chấp nhận**, không rút gọn cho nhanh: gợi ý có thể được agent copy thẳng gửi khách, nên rủi ro bịa/sai giống hệt track INFO. Bỏ hẳn guardrail pre (input đã qua lọc), thang leo (không có "leo thang" cho API đồng bộ — không tin cậy thì trả `confident=false`), và mọi thứ ghi ra ngoài. **Nợ đã biết:** ràng buộc latency của Copilot ngược hẳn nguyên tắc "chấp nhận 8–15s/lượt" — agent đang chờ, mà mỗi gợi ý vẫn tốn N lời gọi verifier. Chưa xử lý.

3.5g. **Gap Detection chạy tay, gom nhóm theo chữ — đã chốt (2026-08-20).** Oracle test của §9.2 giờ chạy thật: lấy lời giải agent làm truy vấn, tra ngược trong KB (bỏ ACL end-user, bỏ lọc kênh), không thấy ⇒ thiếu tri thức ⇒ tạo `ContentGapSuggestion`. Hai chỗ đơn giản hoá có chủ đích: **(1)** không lập lịch tự động — chạy tay qua endpoint nội bộ, để xem heuristic có đủ dùng không rồi mới tự động hoá; **(2)** gom nhóm theo query đã chuẩn hoá chữ (lowercase + strip), **không** phải clustering ngữ nghĩa — gộp được câu trùng/gần trùng chữ, chưa gộp được câu cùng ý khác chữ. Nâng cấp lên clustering là việc của sau, khi có đủ dữ liệu thật để biết heuristic đơn giản này hụt ở đâu.

3.5h. **`channel=None` nghĩa là cố ý không lọc kênh — đã chốt (2026-08-21).** Chỉ một nơi dùng: oracle test ở 3.5g. Lý do: câu hỏi ở đó là "tri thức có tồn tại trong KB không", không phải "Fin có thấy được nó ở cấu hình hiện tại không". Quên bật `finEnabled` cho một bài viết là **lỗi vận hành**, không phải lỗ hổng tri thức — tạo gợi ý nội dung mới cho trường hợp đó là chẩn đoán sai nguyên nhân, đúng loại sai lầm mà §9.2 tồn tại để tránh.

**Tổng kết nhánh 3.5 theo ngôn ngữ của `design-criteria.md`:** vòng ngoài (§9.1) trước đây bằng không, giờ chạy được **3 mắt xích đầu** — thu tín hiệu (handoff ghi lại) → phân loại nguyên nhân gốc (oracle test, tất định) → tạo hiện vật bền vững (gợi ý nội dung). Còn thiếu 4 mắt xích cuối: human curation, cổng eval regression, publish bot_version, canary + auto-rollback. Không có 4 cái đó thì "bot là dữ liệu có version" (§0.5) vẫn chưa có nghĩa thật — hiện `BotVersionConfig` đọc từ hằng số Python, chưa có version nào để canary cả.

---
Milestone 4 — Shadow mode & hiệu chuẩn lần đầu

- Bật rollout_stage = SHADOW. Tự đóng vai end-user gửi tin qua kênh thật, xem gợi ý bot sinh ra dưới dạng message INTERNAL.
- Chạy đủ số lượt để FeedbackSignal tích luỹ dữ liệu gán nhãn.
- Viết bộ test bảo mật tối thiểu ngay ở bước này, không đợi EvalCase schema hoàn chỉnh ở v0.2. Nguyên tắc "trượt = chặn ship tuyệt đối" (§9.3) áp dụng từ v0.1 — có thể thực hiện bằng test tự động thông thường (ACL-leak, injection) thay vì đợi hạ tầng eval đầy đủ.
- Hiệu chuẩn ngưỡng lần đầu (§6.7) từ dữ liệu shadow, chuyển ConfidenceThreshold.source sang CALIBRATED — dù sample size còn nhỏ hơn 300–500 khuyến nghị, vẫn tốt hơn số đoán.

---
Milestone 5 — Rollout thật

- rollout_stage = LIMITED: bật cho end-user thật ở info + read tier 0. Theo dõi §11: deflection/resolution/escalation, groundedness, coverage_miss_rate, ACL-leak pass rate.
- Ổn định → EXPANDED: bật action tier 1.

---
Milestone 6 — v0.2 (không làm ở đây, chỉ để biết đường)

Tier 2/3 + Saga, DAG phụ thuộc thật, ToolConnector thật (EXTERNAL/INTERNAL), EvalCase/EvalRun hình thức hoá, RootCauseLabel, flywheel tự động — đúng danh sách đã ghi ở schema-v0.1.md §10.