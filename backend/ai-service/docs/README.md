# Tài liệu ai-service — mục lục

**Được version cùng code (từ 2026-08-26).** Trước đó thư mục này nằm trong `.gitignore` như "ghi chú làm việc nội bộ" — và đúng vì thế mà toàn bộ `spec/` + 3 file `reference/` **đã bị xoá khỏi đĩa** khi checkout qua lại giữa các nhánh (untrack + ignore = git tự do xoá). Khôi phục được từ lịch sử, nhưng bài học giữ nguyên: tài liệu thiết kế là nguồn để phát triển tiếp, không phải rác tạm.

## `spec/` — dựa vào đây để code, đọc theo đúng thứ tự

1. [`scope-v0.1.md`](./spec/scope-v0.1.md) — phạm vi gốc: 8 use case, track/tier nào trong/ngoài v0.1.
2. [`scope-v0.2.md`](./spec/scope-v0.2.md) — **phạm vi hiện tại.** Kế thừa v0.1, ghi lại phần đã đổi thật khi ai-service được nối vào Knowledge Hub: hai loại người dùng, nguồn tri thức thật, khái niệm kênh, 5 use case mới, và danh sách nợ v0.1 hứa mà chưa trả. Đọc file này trước khi kết luận hệ thống "làm được gì".
3. [`schema-v0.1.md`](./spec/schema-v0.1.md) — data model: entity, field, enum.
4. [`api-contract-v0.1.md`](./spec/api-contract-v0.1.md) — request/response cụ thể giữa các module nội bộ và ra **5** service ngoài. Bao gồm phụ lục gap (§6).

### Kế hoạch đang mở (cũng nằm trong `spec/`, nhưng khác loại)

Ba file dưới **không phải nguồn sự thật** — chúng là kế hoạch có quyết định chờ chốt, mỗi file gỡ đúng một nút chặn. Đọc theo thứ tự này, vì file sau phụ thuộc file trước. Thi công xong thì ghi `✅ Chốt (ngày)` ngay dưới từng đề xuất và giữ file lại làm nhật ký (quy tắc 2 ở cuối trang), đừng xoá.

1. [`persistence-plan-v0.1.md`](./spec/persistence-plan-v0.1.md) — chốt quyết định 4.0 đã hoãn từ 18/08: Postgres, ranh giới Mongo ↔ Postgres, bảng nào làm trước. **Gỡ nhiều nút chặn nhất** (M3.2, multi-turn, hiệu chuẩn, eval).
2. [`feedback-calibration-plan-v0.1.md`](./spec/feedback-calibration-plan-v0.1.md) — gỡ chặn M4: thu nhãn ở đâu, hiệu chuẩn bằng gì, vì sao ngưỡng phải gắn với cặp `bot_version` + reranker. Cần bảng `feedback_signals` ⇒ làm sau (1).
3. [`eval-harness-plan-v0.1.md`](./spec/eval-harness-plan-v0.1.md) — gỡ chặn M4/M5: ba bộ eval tách theo `design-criteria §9.3`, và vì sao bộ **bảo mật** phải làm trước.

Bốn file nguồn ở trên là **nguồn duy nhất** cho từng loại thông tin của mình — không lặp nội dung nhau, không lặp sang `reference/`. Quy ước khi cập nhật: sửa **tại chỗ** ở đúng mục sở hữu thông tin đó, đánh dấu ngày + lý do ngay tại chỗ sửa (xem cách `schema-v0.1.md §5.2` ghi lại việc bổ sung `authority_level`); không tạo file "bổ sung" riêng, trừ khi phạm vi đổi lớn tới mức xoá mất dấu vết lịch sử — đó là lý do duy nhất `scope-v0.2.md` tồn tại thành file riêng.

## `reference/` — đọc khi cần hiểu "vì sao", không cần đọc lại khi code

- [`design-criteria.md`](./reference/design-criteria.md) — nguyên tắc thiết kế, checklist, kiến trúc tổng thể, case study. Nền tảng cho mọi quyết định ở `spec/`.
- [`Milestone.md`](./reference/Milestone.md) — roadmap cấp cột mốc (Milestone 1–6) + nhật ký quyết định theo ngày. Không lặp lại chi tiết kỹ thuật đã có ở `spec/` — chỉ trỏ sang.
- [`build-plan-v0.1.md`](./reference/build-plan-v0.1.md) — kế hoạch code chi tiết cho Milestone 3 bước 1: task cụ thể theo file, theo phase phụ thuộc hạ tầng, tiêu chí xong từng task. Đọc file này khi thực sự ngồi code, không phải `Milestone.md`.
- [`roadmap-status.md`](./reference/roadmap-status.md) — view gộp trạng thái Milestone 1–6 + phase của `build-plan-v0.1.md` + blocker đang mở, một chỗ để biết đang ở đâu. Cập nhật tay mỗi khi có milestone/phase/blocker đổi trạng thái — không phải nguồn thiết kế, ba file trên mới là nguồn đúng.
- [`code-organization-refactor-v0.1.md`](./reference/code-organization-refactor-v0.1.md) — nợ kỹ thuật về tổ chức code/best-practice (không phải bug chức năng) phát hiện lúc review sau Phase 1-3, chia 4 giai đoạn A-D theo mức độ khẩn cấp/rủi ro. Giai đoạn A/D xong; B/C gộp vào kế hoạch Phase 4.
- [`phase4-orchestrator-plan-v0.1.md`](./reference/phase4-orchestrator-plan-v0.1.md) — kế hoạch chi tiết Phase 4 (`build-plan-v0.1.md` chỉ có 4 dòng, không đủ để code theo). Nêu vấn đề persistence chưa giải quyết (chưa chọn DB engine cho Turn/Task) + kế hoạch task 4.0-4.4 + Giai đoạn B gộp vào. Có 3 việc cần xác nhận trước khi code — đọc mục cuối file trước khi bắt đầu.

## `ops/` — theo dõi nợ kỹ thuật ở service khác (Java/Go), không phải thiết kế ai-service

- [`gap-remediation-plan-v0.1.md`](./ops/gap-remediation-plan-v0.1.md) — trạng thái các gap ở `spec/api-contract-v0.1.md §6` (xong/chưa), cộng bug phát hiện thêm lúc test thật.

## Nguồn ngoài — kế hoạch Knowledge Hub (cấp repo, không nằm trong thư mục này)

Từ Epic 2 trở đi, nhiều docstring trong `app/` trỏ thẳng tới các file dưới đây. Chúng **không** nằm trong `backend/ai-service/docs/` mà ở `docs/knowledge/` cấp repo — vì chúng là kế hoạch cấp hệ thống (chạm cả knowledge-service Java lẫn frontend), không riêng ai-service. Liệt kê ở đây để người đọc docstring biết tìm ở đâu.

| File (`<repo>/docs/knowledge/`) | Nội dung | Code nào trỏ tới |
|---|---|---|
| `knowledge-epic2-ai-sync-plan-v0.1.md` | Đồng bộ nội dung → index qua RabbitMQ | `ingestion/knowledge_sync.py`, `clients/rabbitmq_subscriber.py`, `clients/knowledge_service.py` |
| `knowledge-epic34-ai-persistence-plan-v0.1.md` | `HandoffRecord`/`CitationRecord`, Gap Detection, analytics trích dẫn | `clients/analytics_store.py`, `analytics/gap_detection.py`, `main.py` |
| `knowledge-b0-index-sync-fix-plan-v0.1.md` | Lỗi đồng bộ chỉ mục + cờ kênh `fin`/`copilot` | `ingestion/seed.py`, `clients/qdrant.py`, `clients/opensearch.py` |
| `knowledge-b1-backend-prep-plan-v0.1.md` | Nới `visibility`, scheduling cấp nội dung | `orchestrator.py`, `clients/qdrant.py` |
| `knowledge-feature-plan-v0.1.md` / `-v0.2.md` | Kế hoạch tổng Knowledge Hub, Epic 5.1 Copilot | `copilot/suggest.py` |
| `knowledge-frontend-plan-v0.1.md` | Hai endpoint lộ ra browser | `main.py` |
| `knowledge-api-contract-v0.1.md` | Hợp đồng API của knowledge-service (phía Java) | `clients/knowledge_service.py` |

**Ranh giới giữa hai kho:** file ở `docs/knowledge/` mô tả *việc cần làm xuyên nhiều service*; file ở thư mục này mô tả *ai-service là gì và cư xử thế nào*. Khi một quyết định từ Epic nào đó trở thành hành vi thường trực của ai-service, nó phải được ghi lại **ở đây** (`spec/` hoặc `Milestone.md`) chứ không để nằm mãi trong kế hoạch Epic — kế hoạch Epic sẽ đóng lại và không ai đọc nữa, còn `spec/` thì luôn được đọc.
