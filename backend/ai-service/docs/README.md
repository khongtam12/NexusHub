# Tài liệu ai-service — mục lục

Không commit (xem `.gitignore`) — thư mục làm việc nội bộ, không phải sản phẩm.

## `spec/` — dựa vào đây để code, đọc theo đúng thứ tự

1. [`scope-v0.1.md`](./spec/scope-v0.1.md) — phạm vi: 8 use case, track/tier nào trong/ngoài v0.1.
2. [`schema-v0.1.md`](./spec/schema-v0.1.md) — data model: entity, field, enum.
3. [`api-contract-v0.1.md`](./spec/api-contract-v0.1.md) — request/response cụ thể giữa các module nội bộ và ra 4 service ngoài. Bao gồm phụ lục gap chặn build (§6).

Ba file này là **nguồn duy nhất** cho từng loại thông tin của mình — không lặp nội dung nhau, không lặp sang `reference/`.

## `reference/` — đọc khi cần hiểu "vì sao", không cần đọc lại khi code

- [`design-criteria.md`](./reference/design-criteria.md) — nguyên tắc thiết kế, checklist, kiến trúc tổng thể, case study. Nền tảng cho mọi quyết định ở `spec/`.
- [`Milestone.md`](./reference/Milestone.md) — roadmap cấp cột mốc (Milestone 1–6) + nhật ký quyết định theo ngày. Không lặp lại chi tiết kỹ thuật đã có ở `spec/` — chỉ trỏ sang.
- [`build-plan-v0.1.md`](./reference/build-plan-v0.1.md) — kế hoạch code chi tiết cho Milestone 3 bước 1: task cụ thể theo file, theo phase phụ thuộc hạ tầng, tiêu chí xong từng task. Đọc file này khi thực sự ngồi code, không phải `Milestone.md`.
- [`roadmap-status.md`](./reference/roadmap-status.md) — view gộp trạng thái Milestone 1–6 + phase của `build-plan-v0.1.md` + blocker đang mở, một chỗ để biết đang ở đâu. Cập nhật tay mỗi khi có milestone/phase/blocker đổi trạng thái — không phải nguồn thiết kế, ba file trên mới là nguồn đúng.
- [`code-organization-refactor-v0.1.md`](./reference/code-organization-refactor-v0.1.md) — nợ kỹ thuật về tổ chức code/best-practice (không phải bug chức năng) phát hiện lúc review sau Phase 1-3, chia 4 giai đoạn A-D theo mức độ khẩn cấp/rủi ro. Giai đoạn A/D xong; B/C gộp vào kế hoạch Phase 4.
- [`phase4-orchestrator-plan-v0.1.md`](./reference/phase4-orchestrator-plan-v0.1.md) — kế hoạch chi tiết Phase 4 (`build-plan-v0.1.md` chỉ có 4 dòng, không đủ để code theo). Nêu vấn đề persistence chưa giải quyết (chưa chọn DB engine cho Turn/Task) + kế hoạch task 4.0-4.4 + Giai đoạn B gộp vào. Có 3 việc cần xác nhận trước khi code — đọc mục cuối file trước khi bắt đầu.

## `ops/` — theo dõi nợ kỹ thuật ở service khác (Java/Go), không phải thiết kế ai-service

- [`gap-remediation-plan-v0.1.md`](./ops/gap-remediation-plan-v0.1.md) — trạng thái các gap ở `spec/api-contract-v0.1.md §6` (xong/chưa), cộng bug phát hiện thêm lúc test thật.
