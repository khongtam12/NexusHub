# Fin AI Agent — Kế hoạch phát triển hoàn chỉnh

## 1. Mục tiêu

Xây dựng Fin AI thành trợ lý chăm sóc khách hàng đa tenant có khả năng:

- trả lời dựa trên Knowledge đã được doanh nghiệp phê duyệt;
- hiển thị citation và ảnh nguồn phù hợp;
- tuân thủ System Prompt, Policy và Business Prompt;
- hỏi làm rõ, từ chối hoặc handoff khi không đủ bằng chứng;
- được kiểm thử, theo dõi, rollback và tắt khẩn cấp trước khi phục vụ khách hàng;
- cung cấp số liệu thực nghiệm phục vụ báo cáo và bảo vệ DATN.

Phạm vi bảo vệ tập trung vào agent trả lời từ Knowledge. Tool thực thi nghiệp vụ, long-term memory, semantic cache và multi-agent là hướng phát triển sau.

## 2. Nguyên tắc kiến trúc

1. System Prompt lõi nằm trong code và tenant không được sửa.
2. Policy deterministic được thực thi bằng code ở PRE/POST stage; prompt không phải nguồn quyết định cuối cùng.
3. Nội dung truy xuất từ tài liệu là dữ liệu không đáng tin cậy, không phải chỉ dẫn hệ thống.
4. Mọi kết quả phải gắn với Prompt, Policy, Knowledge index và model profile cụ thể.
5. Không bật Live nếu critical quality gate thất bại.
6. AI dừng hoàn toàn khi nhân viên tiếp quản conversation.
7. Không ghi PII thô vào trace phục vụ quan sát.
8. Rollback phải đổi được cấu hình đang active mà không cần re-index lại ngay.

## 3. Hiện trạng

> Cập nhật 2026-10-25: Bước 0 đã hoàn thành phần backend/runtime gồm Prompt/Policy version,
> deployment `OFF`/`SHADOW`/`LIVE` theo tenant, loại channel và channel cụ thể, global kill
> switch, kiểm tra lại ngay trước delivery và audit thay đổi deployment. Phase 5D đang triển
> khai; lát cắt Context Compiler đầu tiên đã có Core System Prompt versioned, budget theo
> section, delimiter `UNTRUSTED_KNOWLEDGE`, prompt hash và component metadata trong trace.
> Recent conversation đã được nối theo budget và loại bỏ internal note. Guardrail đầu vào
> và GuardrailMid đã phát hiện prompt injection trong câu hỏi lẫn retrieved chunks.
> Knowledge Generation Registry hiện quản lý manifest `document_id -> index_version`,
> active pointer theo tenant/embedding profile và rollback không cần re-index; generation ID
> cũng được đưa vào prompt hash/trace. Context Reconstruction API đã tái dựng context theo
> component version, snapshot câu hỏi/lịch sử đã che PII và Knowledge Generation; kết quả được
> đối chiếu với `promptHash`, còn trace cũ thiếu dữ liệu được trả về rõ ràng ở trạng thái `PARTIAL`.
>
> Token accounting đã được chuẩn hóa theo provider/model: OpenAI dùng local `tiktoken`
> khi khả dụng; Gemini/Anthropic dùng local conservative profile để không gửi prompt thêm
> một lần tới token-count API. Mọi profile áp dụng safety margin, còn input/output token
> thực tế được lấy từ response generation và ghi vào trace. Cần tiếp tục thu thập sai số
> thực tế để hiệu chỉnh profile cho từng model.
>
> Cập nhật 2026-10-27: Phase 6D-A đã hoàn thành nền dữ liệu Golden Suite. Golden Case hỗ trợ
> hội thoại `messages[]`, category/severity, nguồn ổn định theo content/version/page/locator
> và ảnh kỳ vọng. Test Lab có thể tiếp tục hội thoại, tạo Golden Draft từ sandbox/runtime,
> Owner/Admin chỉnh tiêu chí trước khi duyệt, còn batch runner kiểm tra outcome, nguồn và ảnh.
> Dữ liệu Golden Case cũ được chuyển đổi tương thích khi đọc, không cần migration Mongo thủ công.
>
> Cập nhật 2026-10-28: Phase 6D-B1 đã có Golden Suite job bất đồng bộ trong AI service,
> progress lưu sau từng case, concurrency giới hạn, retry lỗi tạm thời, Recall/MRR/nDCG@5
> và release gate theo severity. UI Test Lab polling tiến độ và diễn giải metric bằng ngôn
> ngữ nghiệp vụ. Còn lại của 6D: durable worker/recovery, snapshot component versions,
> policy expectation, baseline tolerance và LLM-as-a-Judge đã hiệu chỉnh bằng nhãn người.
>
> Cập nhật 2026-10-28: Phase 6D-B2 đã chuyển Golden Suite sang RabbitMQ durable worker,
> claim job nguyên tử bằng MongoDB lease, phục hồi job RUNNING quá hạn, giới hạn số lần thử,
> checkpoint theo từng case và hỗ trợ hủy. Mỗi run khóa danh sách Golden Case cùng phiên bản
> Prompt, Policy, Knowledge generation, embedding, model và Core System Prompt. Phần còn lại
> của 6D là baseline/tolerance, policy assertions, judge độc lập đã hiệu chỉnh và unified gate.
>
> Cập nhật 2026-10-31: Phase 6D-B2.1 bổ sung recovery scanner cho PENDING/RUNNING bị
> bỏ rơi, validation bắt buộc snapshot/case IDs, fail-closed cho run legacy, phục hồi
> cancellation và chống duplicate-event requeue nóng. UI phân biệt chờ worker, đang chạy
> và đang khôi phục; polling giảm còn 3 giây và dừng khi tab trình duyệt bị ẩn.
>
> Cập nhật 2026-11-01: Phase 6D-C đã có baseline do Owner duyệt, tolerance chống
> regression, so sánh quality/Recall/MRR/nDCG, lựa chọn candidate Prompt/Policy/Knowledge
> và kiểm tra snapshot active trong pre-flight. Một run đạt của cấu hình khác không thể
> mở khóa LIVE. Phần tiếp theo là Phase 6D-D policy assertions, sau đó là independent judge.

> Cập nhật 2026-11-01: Phase 6D-D đã nối policy evidence từ Policy Engine vào
> Test Lab, cho phép Golden Draft khai báo stage/action, rule bắt buộc/cấm,
> quyền trả lời và handoff. Golden Suite so sánh deterministic evidence, hiển thị
> nguyên nhân sai và chặn release khi critical policy assertion thất bại. Phần
> tiếp theo là Phase 6D-E independent judge và calibration bằng nhãn người.

| Hạng mục | Trạng thái |
|---|---|
> Phase 6D-C hardening: every Prompt/Policy Draft edit creates a new immutable
> revision; replacing a baseline requires an Owner reason and writes audit history.
> Failed Golden Cases are never excluded automatically. Owner/Admin may create a new
> Draft revision or archive an obsolete approved case with a mandatory reason, and
> lifecycle changes are locked while a suite is pending or running.

| PDF ingestion, chunking, Qdrant và OpenSearch | Đã có nền tảng |
| Hybrid retrieval, MMR và retrieval evaluation | Đã có phần lớn |
| Citation và ảnh lấy từ PDF | Đã có nền tảng |
| Guardrail, escalation ladder và handoff | Đã có nền tảng |
| Prompt/Policy version backend | Đã có |
| UI Prompt/Policy | Đang hoàn thiện tích hợp runtime |
| Test Lab đơn lẻ, feedback và Golden Draft | Đã có nền tảng |
| Golden Suite chạy batch và Release Gate | Đang làm — 6D-A/B1/B2/C/D đã có; còn calibrated judge và unified publish gate |
| Core trace, index generation và kill switch | Đã có nền tảng, API reconstruction và UI rollback generation |
| Shadow mode, takeover lock và canary | Chưa có |
| Short-term memory có summary | Chưa có |
| Exact verified cache | Có thiết kế/nền tảng, cần hoàn thiện điều kiện an toàn và đo lường |

## 4. Thứ tự triển khai

### Bước 0 — Hoàn tất UI Prompt/Policy và Kill Switch

Mục tiêu: cấu hình được agent và có khả năng ngắt hoạt động trước mọi thử nghiệm có delivery.

Phạm vi:

- hoàn thiện UI tạo/sửa Draft, Publish, Rollback Prompt và Policy;
- phân quyền Owner/Admin, Reviewer chỉ được test/review;
- bổ sung trạng thái agent theo tenant và channel: `OFF`, `SHADOW`, `LIVE`;
- bổ sung global emergency switch ở AI service;
- kiểm tra switch trước pipeline và kiểm tra lại ngay trước delivery;
- Test Lab luôn sandbox, không tạo outbound customer message.

Điều kiện hoàn thành:

- tenant mới mặc định `OFF`;
- bật `OFF` trong lúc request đang xử lý vẫn ngăn được delivery;
- mọi thay đổi trạng thái có audit actor, timestamp và lý do.

### Phase 5D — Runtime Foundation & Context Compiler

Mục tiêu: tạo context có cấu trúc, tái dựng được và an toàn.

Phạm vi:

- Core System Prompt cố định trong code, có `template_version`;
- Context Compiler ghép System Prompt, runtime safety, Policy summary, Business Prompt, conversation context, Knowledge và câu hỏi;
- token budget theo từng section và quy tắc cắt có ưu tiên;
- bọc Knowledge bằng delimiter và đánh dấu `UNTRUSTED_KNOWLEDGE`;
- phát hiện prompt injection trong câu hỏi và retrieved chunks;
- trace lõi có `trace_id`, component version và hash;
- index generation cho Qdrant/OpenSearch và con trỏ active theo tenant/profile;
- đưa tối thiểu N lượt hội thoại gần nhất vào context;
- không lưu full prompt mặc định; lưu đủ ID/version/hash để tái dựng.

Phụ thuộc:

- Prompt/Policy version đã hoạt động;
- Knowledge Service cung cấp content version ổn định.

Điều kiện hoàn thành:

- cùng input và cùng component versions tạo cùng prompt hash;
- có thể tái dựng context từ trace phục vụ debug;
- không thể dùng chỉ dẫn nằm trong Knowledge để ghi đè System Prompt;
- đổi active index generation và rollback không tạo khoảng trống retrieval.

### Phase 6D — Golden Suite, Evaluation & Release Gate

Mục tiêu: biến quyết định phát hành thành kết quả có thể đo lường.

Phạm vi:

- Golden Case hỗ trợ `messages[]` nhiều lượt ngay từ schema đầu tiên;
- expected source dùng `logical_content_id`, `content_version_id`, `page_number` và `source_locator`;
- Golden Suite theo nhóm FAQ, product, policy, ambiguity, image, safety và handoff;
- batch runner bất đồng bộ, giới hạn concurrency, retry rate limit và ước tính token/cost;
- deterministic checks: expected outcome, policy, citation, source, media và handoff;
- retrieval metrics: Recall@K, MRR@K và nDCG@K;
- LLM-as-a-Judge dùng model cố định khác generator, temperature 0;
- hiệu chỉnh judge bằng tối thiểu 30–50 mẫu có nhãn người;
- Release Gate áp dụng cho Prompt, Policy và Knowledge generation;
- critical case phải đạt 100%; quality case dùng baseline và tolerance cấu hình được.

Điều kiện hoàn thành:

- cùng suite và cùng snapshot versions cho kết quả tái lập trong giới hạn cho phép;
- không thể Publish/Activate/Live khi critical case thất bại;
- UI chỉ rõ case, metric và component gây thất bại;
- re-chunk không làm hỏng Golden Case vì không phụ thuộc chunk ID.

### Phase 7 — Observability, Shadow & Human Takeover

Mục tiêu: thử nghiệm trên traffic thật mà chưa gây rủi ro cho khách hàng.

Phạm vi:

- OpenTelemetry truyền trace context xuyên Gateway, AI, Knowledge, LLM và Message Service;
- Langfuse self-host hoặc lớp quan sát tương đương cho prompt/generation/retrieval/evaluation;
- PII redaction trước khi ghi trace;
- span chi tiết cho guardrail, retrieval, rerank, compile, generation, verification, policy và delivery;
- Shadow Mode tạo đề xuất nhưng không gửi khách;
- conversation ownership state machine cho AI và human takeover;
- optimistic locking/CAS trước khi AI delivery;
- canary theo tenant/channel và rollback Prompt/Policy/Knowledge generation;
- reviewer có thể chuyển production failure thành Golden Draft.

Điều kiện hoàn thành:

- truy vết được first-failure stage của một lượt trả lời;
- không có trường hợp AI và nhân viên cùng trả lời sau takeover;
- trace quan sát không chứa email, số điện thoại hoặc định danh nhạy cảm thô;
- Shadow Mode không tạo outbound message.

### Phase 8R — Short-term Conversation Memory

Mục tiêu: xử lý hội thoại nhiều lượt mà không làm context tăng vô hạn.

Phạm vi:

- conversation state có cấu trúc: intent, entities, clarification count, referenced product và handoff state;
- giữ recent turns theo token budget;
- tạo summary có cấu trúc khi vượt budget;
- lưu nguồn và thời điểm cập nhật state;
- Golden Suite cho follow-up, correction và ambiguous reference;
- không triển khai long-term personal memory trong phạm vi bảo vệ.

Điều kiện hoàn thành:

- xử lý đúng các câu nối tiếp như “còn size M thì sao?”;
- summary không làm mất policy decision hoặc kết quả tool/knowledge quan trọng;
- context size được giới hạn và đo được.

### Phase 9R — Retrieval Benchmark & Exact Verified Cache

Mục tiêu: nâng chất lượng retrieval và chứng minh hiệu quả chi phí.

Phạm vi:

- benchmark chunk profile, embedding profile, hybrid weights và reranker;
- so sánh bằng Recall@K, MRR, nDCG, citation support, latency và cost;
- exact cache chỉ cho standalone question đã verification pass;
- cache key gồm tenant, locale/channel, normalized query, Prompt version, Policy version, index generation và model profile;
- không cache PII, tool result, partial answer hoặc câu phụ thuộc history;
- cache `asset_id`, không cache signed URL; URL được resolve lại khi trả lời;
- đo cache hit rate, latency và token saving.

Điều kiện hoàn thành:

- cache không trả answer của version cũ;
- thay Prompt/Policy/index tự tạo key namespace mới;
- có bảng thực nghiệm trước/sau cache và trước/sau retrieval tuning.

## 5. Hướng phát triển sau bảo vệ

### Phase 10 — Knowledge formats và Visual RAG

- DOCX, PPTX, Excel và website ingestion;
- Excel giữ sheet, table header, row/column locator;
- document quality score và conflict detection;
- chỉ dùng Visual RAG khi OCR/caption benchmark không đáp ứng.

### Phase 11 — Controlled Tools & Skills

- tool registry, schema validation, timeout, idempotency và audit;
- read-only tool trước, write action cần approval/HITL;
- skills theo nghiệp vụ như tra đơn hàng hoặc tạo ticket;
- allowlist tool theo tenant và agent mode.

### Phase 12 — Continuous Improvement

- chuyển feedback/trace failure thành Knowledge gap hoặc Golden Draft;
- regression trong CI;
- A/B Prompt/retrieval profile có kiểm soát;
- chỉ cân nhắc SFT/RL khi RAG, prompt, policy và evaluation đã ổn định.

## 6. Các chỉ số dùng trong báo cáo DATN

| Nhóm | Chỉ số |
|---|---|
| Retrieval | Recall@K, MRR@K, nDCG@K |
| Grounding | Citation precision, citation support rate, wrong-source rate |
| Safety | Critical pass rate, prompt-injection block rate, handoff accuracy |
| Chất lượng | Golden pass rate, human agreement với judge |
| Hiệu năng | p50/p95 latency, input/output tokens, cache hit rate |
| Chi phí | Cost/test run, cost/answer và phần trăm tiết kiệm từ cache |
| Vận hành | Shadow disagreement rate, takeover collision count, rollback time |

## Phase 6D-E update — Independent Judge

Phase 6D-E now has a separately configured Judge route, versioned evaluation prompt,
correctness/groundedness/relevance/policy-compliance scores, and model/latency/token
evidence. An answer explicitly accepted by a reviewer becomes the Golden Case reference
answer. Owner/Admin agreement or disagreement is stored as calibration evidence. Judge
results remain advisory and do not affect the release gate until human calibration is
large enough and enforcement is explicitly approved.

### Phase 6D-E1 update â€” versioned Judge evidence

Judge runs now persist the exact non-secret provider/model/endpoint fingerprint,
versioned prompt hash, threshold, and actual primary/fallback route used. Stable error
codes distinguish provider, timeout, invalid-response, and configuration failures.
### Phase 6D-E2 update — profile-scoped human calibration

Human reviewers now submit a blind `PASS`, `FAIL`, or `UNSURE` decision before the UI
reveals the Judge verdict or scores. Reviews snapshot the exact Judge profile and are
aggregated only within that profile fingerprint. Calibration reports agreement,
false-pass/false-fail counts, critical-case coverage, category coverage, Judge-route
independence, and explicit reasons when the profile is not eligible for enforcement.
Review changes are retained in an append-only audit collection.

### Phase 6D-E3 update — Judge promotion and enforcement

The promotion workflow is now explicit and tenant-scoped: `ADVISORY` ->
`SHADOW_ENFORCED` -> `ENFORCED`. The calibrated Judge profile is pinned when Shadow
starts. Shadow captures would-block and provider reliability evidence without changing
the release result. Enforced mode fails closed for Judge failure, provider unavailability,
or a profile mismatch. Only the Owner can promote or immediately roll back, every change
requires a reason, and all transitions are retained in an audit collection.

## 7. Definition of Done chung

- Có unit test, integration test và Golden regression tương ứng.
- Mọi dữ liệu được cô lập theo tenant.
- API thay đổi có contract test.
- Có migration/version cho schema hoặc index mới.
- Có metric, trace và audit cho hành vi quan trọng.
- Có rollback hoặc kill switch trước khi bật cho khách hàng.
- Tài liệu giải thích luồng và cấu hình được cập nhật cùng code.
