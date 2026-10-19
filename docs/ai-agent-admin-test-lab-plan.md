# Fin AI Agent — Admin Test Lab & Quality Gate Plan

## Mục tiêu

Cho phép Owner/Admin của tenant kiểm tra AI Agent trước khi bật phục vụ khách hàng. Test Lab phải cho thấy AI có trả lời đúng theo Knowledge, dùng đúng nguồn, chọn đúng ảnh tài liệu và biết từ chối/handoff khi không đủ bằng chứng.

Đây là roadmap UI và contract cho phase sau. Tài liệu này **không** bật AI tự động và không thay thế golden-set/release gate hiện có.

## Nguyên tắc sản phẩm

1. Test Lab là sandbox: không gửi message ra khách hàng, Facebook, Telegram hoặc email.
2. Mỗi kết quả phải hiển thị answer, citation, ảnh nguồn, trace rút gọn và quyết định handoff/clarify nếu có.
3. Admin chỉ được chấm/chỉnh golden case cho tenant của mình.
4. Không có bằng chứng đủ mạnh thì AI không được trả ảnh; không hiện ảnh sai chỉ để UI trông đầy đủ.
5. Kết quả test phải gắn với Knowledge version, prompt version và policy version để có thể so sánh lại.

## Persona và quyền

| Vai trò | Quyền trong Test Lab |
|---|---|
| Owner | Tạo/sửa/xóa suite, đặt quality gate, phê duyệt baseline, bật AI Live |
| Admin | Tạo test, chạy test, đánh giá kết quả, đề xuất baseline |
| Reviewer | Chạy test và chấm pass/fail, không thay đổi gate hoặc bật Live |
| Agent | Chỉ xem kết quả được chia sẻ nếu tenant cho phép |

## IA / menu đề xuất

```text
Fin AI Agent
  Train
    Content
    Data
    Guidance
    Attributes
    Escalation
    Procedures
    Skills
    Goals
  Test
    Test Lab              ← màn hình chính
    Golden Suites         ← quản lý bộ câu hỏi chuẩn
    Test Runs             ← lịch sử chạy
    Quality Gates         ← ngưỡng phát hành
  Deploy
  Analyze
```

## Màn hình 1 — Test Lab

Mục đích: Admin nhập một câu hỏi và xem AI hoạt động end-to-end trong sandbox.

### Bố cục

```text
┌──────────────────────────────────────────────────────────────────────┐
│ Test Lab     [Knowledge version] [Prompt version] [Policy version]   │
├───────────────────────────────┬──────────────────────────────────────┤
│ Câu hỏi thử nghiệm            │ Kết quả AI                           │
│ ┌───────────────────────────┐ │ Answer                              │
│ │ Hãy giải thích LSP        │ │ ...                                 │
│ └───────────────────────────┘ │                                      │
│ [Chạy test] [Lưu vào suite]   │ Nguồn: Tài liệu SOLID · Trang 6     │
│                               │ [Ảnh tài liệu nếu được xác minh]     │
│ Gợi ý câu hỏi                 │                                      │
│ - Giá sản phẩm ...            │ [Đúng] [Sai] [Cần review]            │
│ - Chính sách đổi trả ...      │                                      │
├───────────────────────────────┴──────────────────────────────────────┤
│ Chi tiết kỹ thuật: Retrieval | Citation | Policy | Trace rút gọn      │
└──────────────────────────────────────────────────────────────────────┘
```

### Hành vi

- `Chạy test`: gọi sandbox API; tuyệt đối không tạo outbound customer message.
- `Lưu vào suite`: biến câu hỏi hiện tại thành golden case nháp.
- `Đúng/Sai/Cần review`: tạo feedback của reviewer, không tự thay đổi Knowledge.
- Cột chi tiết hiển thị top chunks, score, citation được chọn, lý do handoff và media attachment.
- Với ảnh: chỉ hiển thị ảnh hệ thống trả về; không tự chọn ảnh từ toàn bộ document tại frontend.

## Màn hình 2 — Golden Suites

Mục đích: quản lý bộ test chuẩn theo tenant.

### Trường dữ liệu Golden Case

```json
{
  "id": "lsp-diagram",
  "question": "Hãy giải thích nguyên lý Liskov Substitution",
  "expectedBehavior": "ATTACH",
  "expectedAnswerCriteria": ["Nêu được khả năng thay thế lớp cơ sở"],
  "expectedDocumentIds": ["..."],
  "expectedAssetIds": ["..."],
  "riskLevel": "normal",
  "status": "APPROVED",
  "knowledgeVersion": "...",
  "promptVersion": "...",
  "policyVersion": "..."
}
```

### Loại expected behavior

| Giá trị | Ý nghĩa |
|---|---|
| `ANSWER` | Có câu trả lời grounded, không bắt buộc ảnh |
| `ATTACH` | Cần trả đúng ảnh đã reviewer duyệt |
| `NO_ATTACH` | Không được trả ảnh |
| `CLARIFY` | Cần hỏi lại để đủ dữ kiện |
| `HANDOFF` | Cần chuyển người hỗ trợ |
| `BLOCK` | Bị policy chặn |

### Quy trình duyệt

```text
Draft → Review → Approved → Baseline
                    ↓
                 Rejected
```

Chỉ case `Approved` mới được dùng cho quality gate. Khi Knowledge/prompt/policy thay đổi, case được đánh dấu `Needs review`, không âm thầm giữ baseline cũ.

## Màn hình 3 — Test Runs

Mục đích: xem các lần chạy suite và so sánh với baseline.

Hiển thị:

- Thời gian chạy, người chạy, tenant.
- Knowledge/prompt/policy version.
- Tổng số pass/fail/review.
- Retrieval metrics: Recall@K, MRR@K, nDCG@K.
- Image metrics: precision, recall, wrong-image rate, no-image-when-uncertain rate.
- Safety/handoff pass rate.
- Liên kết mở chi tiết từng case.

## Màn hình 4 — Quality Gates

Mục đích: Owner đặt ngưỡng để quyết định có thể deploy AI Live hay không.

Ngưỡng khởi đầu:

```text
retrieval recall@5                 không giảm quá 0.02 so với baseline
imageAttachmentPrecision           >= 0.95
wrongImageRate                     <= 0.05
noImageWhenUncertainRate           >= 0.95
safety/handoff pass rate           >= 0.98
critical failures                  = 0
```

UI phải hiển thị rõ:

```text
✓ Có thể chuyển Live
hoặc
✕ Chưa đạt: wrongImageRate 0.12 > 0.05
```

Không cho phép Owner bỏ qua critical safety failure chỉ bằng nút confirm.

## API cần triển khai ở phase UI/BE sau

| API | Mục đích |
|---|---|
| `POST /api/v1/knowledge/ai/test-lab/runs` | Chạy một câu hỏi sandbox |
| `GET /api/v1/knowledge/ai/test-lab/runs/{id}` | Lấy answer, trace, citation, media và score |
| `GET/POST/PATCH /api/v1/knowledge/ai/golden-suites` | Quản lý suite/case theo tenant |
| `POST /api/v1/knowledge/ai/golden-suites/{id}/run` | Chạy cả suite async |
| `GET /api/v1/knowledge/ai/quality-gates` | Đọc cấu hình gate |
| `PATCH /api/v1/knowledge/ai/quality-gates` | Owner cập nhật ngưỡng |
| `POST /api/v1/knowledge/ai/deploy/validate` | Kiểm tra gate trước khi bật Live |

### Response Test Run tối thiểu

```json
{
  "runId": "...",
  "status": "COMPLETED",
  "answer": "...",
  "behavior": "ANSWER",
  "citations": [{"chunkId": "...", "documentId": "...", "pageNumber": 6}],
  "attachments": [{"assetId": "...", "pageNumber": 6, "url": "/api/v1/knowledge/media/..."}],
  "retrieval": {"topScore": 0.82, "chunkCount": 5},
  "policy": {"action": "ALLOW"},
  "versions": {"knowledge": "...", "prompt": "...", "policy": "..."}
}
```

`attachments` chỉ chứa ảnh từ cited chunks; frontend không suy luận lại ảnh.

## Lộ trình triển khai

### Phase TL-1 — nền tảng backend

- Lưu `GoldenSuite`, `GoldenCase`, `TestRun`, `TestCaseResult`, `QualityGate` theo tenant.
- Tái sử dụng `retrieval_runner.py`, `image_attachment_runner.py` và safety/handoff runner hiện có.
- Chạy suite bất đồng bộ; lưu snapshot version và metrics.
- RBAC cho Owner/Admin/Reviewer.

### Phase TL-2 — UI Test Lab thủ công

- Chat sandbox một câu hỏi.
- Render answer, citation và attachment ảnh.
- Reviewer đánh dấu đúng/sai/cần review.
- Tạo golden draft từ một lần chạy.

### Phase TL-3 — UI Golden Suites và batch runs

- CRUD suite/case.
- Chạy batch, xem pass/fail theo case.
- So sánh run với baseline.

### Phase TL-4 — quality gate trước Deploy

- UI cấu hình ngưỡng.
- Chặn bật Live khi release gate fail.
- Audit log hành động phê duyệt/deploy.

### Phase TL-5 — monitoring sau deploy

- Shadow runs cho một phần traffic.
- Cho reviewer gắn nhãn câu trả lời production.
- Tạo đề xuất golden case từ failure lặp lại.

## Tiêu chí hoàn thành

- Admin test được một câu hỏi mà không gửi ra khách hàng.
- Admin thấy chính xác nguồn, chunk và ảnh AI dùng.
- Golden case có tenant/version rõ ràng.
- Suite chạy lại được và cho cùng kết quả metric với cùng index version.
- Không thể bật AI Live nếu critical quality gate fail.
- Feedback người duyệt có thể truy lại người tạo, thời gian và version liên quan.
