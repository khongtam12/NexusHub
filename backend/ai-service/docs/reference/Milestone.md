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

---
Milestone 2 — Soạn nội dung cho tenant demo (dữ liệu, không phải code)

- KB: viết 3 tài liệu (giá, hướng dẫn, chính sách) cho use case #1–3, cắt chunk tay, gán authority_level/effective_from.
- Tool mock data: dữ liệu giả cho 5 tool (get_invoices, get_subscription, get_account_status, update_notification_email, send_password_reset_link).
- RouterExample: câu mẫu few-shot cho 5 tool đó (info không cần, theo §5.2).
- Ngưỡng khởi tạo: ConfidenceThreshold.source = DEFAULT_CONSERVATIVE cho cả 3 signal_scope.

---
Milestone 3 — Xây theo lát cắt dọc, không xây hết một lượt

Thứ tự có chủ đích — mỗi bước chứng minh phần rủi ro nhất trước khi thêm phần dễ hơn. **Dựng khung code + wiring hạ tầng (bước đầu của mục 1 dưới đây) đã xong** — chi tiết task/thứ tự/tiêu chí xong cho phần code thật của mục 1 → `build-plan-v0.1.md` (danh sách 5 gạch đầu dòng dưới đây giờ chỉ còn là mốc lớn, không đủ chi tiết để code theo nữa).

1. 1 use case INFO, chạy hết pipeline — **chi tiết task → `build-plan-v0.1.md`**.
2. Thêm Read (Tier 0): use case #4–6 — tool execution mock, render template §6.5.
3. Thêm Action (Tier 1): use case #7–8 — idempotency key, ActionAudit.
4. Đa-task trong 1 lượt: ghép 2 use case độc lập trong cùng tin nhắn (kiểu Case 1 trong design-criteria.md) — đây là lúc Coverage Check và Assembler thật sự được bài test, không chỉ chạy đường thẳng 1 task.
5. Tích hợp thật với 4 service ngoài: thay lớp giả lập trong code bằng subscribe Redis topic thật + gọi API contact/conversation/message/channel-service thật.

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