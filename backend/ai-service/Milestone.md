Milestone 1 — Đóng nốt phần thiết kế còn lại (chưa code)

Ba việc này nên làm trước, không phải vì thích thiết kế nhiều, mà vì mỗi cái chặn đường nếu bỏ qua:

1a. Hợp đồng API (bước 3 đã hẹn từ trước). Request/response cụ thể giữa Orchestrator ↔ Router ↔ Retrieval ↔ Verifier ↔ Assembler, và giữa ai-service ↔ 4 service ngoài (subscribe Redis topic nào, gọi endpoint nào của contact/conversation/message/channel-service, payload gì). Không có cái này thì không biết module nào implement trước không vỡ hợp đồng với module sau.

1b. Chốt công nghệ (đã cố tình hoãn tới giờ). Khuyến nghị cụ thể, kèm lý do:

┌──────────────────────┬────────────────────────┬─────────────────────────────────────────────────────────────────────────────────────────────────────────┐
│      Quyết định      │      Khuyến nghị       │                                                  Lý do                                                  │
├──────────────────────┼────────────────────────┼─────────────────────────────────────────────────────────────────────────────────────────────────────────┤
│ Ngôn ngữ/framework   │                        │ Hệ sinh thái AI (embedding, NLI, eval) mạnh hơn hẳn Java cho việc này. Chấp nhận thêm ngôn ngữ thứ 3    │
│ ai-service           │ Python (FastAPI)       │ (bên cạnh Java/Go) vì đây là service đặc thù AI, không phải service nghiệp vụ CRUD như các service      │
│                      │                        │ Spring còn lại                                                                                          │
├──────────────────────┼────────────────────────┼─────────────────────────────────────────────────────────────────────────────────────────────────────────┤
│ Vector store         │ pgvector trên Postgres │ Zero hạ tầng mới, đủ cho quy mô 1 tenant demo, có đường nâng cấp lên vector DB chuyên dụng sau          │
│                      │  sẵn có                │                                                                                                         │
├──────────────────────┼────────────────────────┼─────────────────────────────────────────────────────────────────────────────────────────────────────────┤
│ BM25/full-text       │ Postgres FTS           │ Tương tự — đủ cho v0.1, không cần Elasticsearch                                                         │
├──────────────────────┼────────────────────────┼─────────────────────────────────────────────────────────────────────────────────────────────────────────┤
│ LLM provider         │ Bắt buộc ≥ 2 nhà cung  │ Không phải chọn 1 hãng — generator và verifier Tier B phải khác nhà cung cấp, đúng nguyên tắc           │
│                      │ cấp khác nhau          │ decorrelation §6.0. Đây là ràng buộc, không phải sở thích                                               │
├──────────────────────┼────────────────────────┼─────────────────────────────────────────────────────────────────────────────────────────────────────────┤
│ Nơi lưu Trace        │ MongoDB (đã khuyến     │ Chốt luôn ở bước này, không để lửng                                                                     │
│                      │ nghị ở schema §7.2)    │                                                                                                         │
└──────────────────────┴────────────────────────┴─────────────────────────────────────────────────────────────────────────────────────────────────────────┘

1c. Spike verifier NLI tiếng Việt — làm sớm nhất có thể, kể cả song song với 1a/1b. Đây là rủi ro được đánh dấu "lớn nhất còn lại" ba lần trong design-criteria.md (§6.4, §13). Đo nhanh trên ~30–50 câu bịa đặt tự gán nhãn (chưa cần 300–500 câu thật) theo 3 phương án đã liệt kê ở §6.4. Kết quả quyết định Tier B verifier tồn tại dưới hình dạng nào — ảnh hưởng trực tiếp tới hợp đồng API ở 1a, nên nếu trễ, module verifier trong 1a sẽ phải thiết kế lại.

---
Milestone 2 — Soạn nội dung cho tenant demo (dữ liệu, không phải code)

- KB: viết 3 tài liệu (giá, hướng dẫn, chính sách) cho use case #1–3, cắt chunk tay, gán authority_level/effective_from.
- Tool mock data: dữ liệu giả cho 5 tool (get_invoices, get_subscription, get_account_status, update_notification_email, send_password_reset_link).
- RouterExample: câu mẫu few-shot cho 5 tool đó (info không cần, theo §5.2).
- Ngưỡng khởi tạo: ConfidenceThreshold.source = DEFAULT_CONSERVATIVE cho cả 3 signal_scope.

---
Milestone 3 — Xây theo lát cắt dọc, không xây hết một lượt

Thứ tự có chủ đích — mỗi bước chứng minh phần rủi ro nhất trước khi thêm phần dễ hơn:

1. 1 use case INFO, chạy hết pipeline (guardrail pre → router → RAG hybrid+rerank → citation → verify Tier A → verify Tier B nếu 1c khả thi → answerability → assembler → render → trace đủ span). Chọn info trước vì đây là track có nhiều tầng kiểm chứng nhất — nếu pipeline này chạy đúng, phần còn lại dễ hơn nhiều.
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