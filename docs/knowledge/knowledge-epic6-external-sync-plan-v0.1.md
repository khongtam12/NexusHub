# Epic 6 — Đồng bộ nguồn ngoài (PDF/website): phân tích + đề xuất (v0.1)

> Tài liệu con của [`knowledge-feature-plan-v0.1.md`](./knowledge-feature-plan-v0.1.md) Epic 6. Đã kiểm tra: không có thư viện parse PDF/HTML nào có sẵn trong repo (grep toàn bộ `pom.xml`) — đây là năng lực hoàn toàn mới, không tái dùng được gì.

**Quyết định đã tự chốt (rủi ro thấp — module cộng thêm mới, không đụng pipeline đang chạy), triển khai ngay sau đây:**

## 1. Nội dung import luôn vào `DRAFT` + `review_status=PENDING_REVIEW`, KHÔNG tự publish

Lý do: PDF/HTML parse ra dễ lỗi định dạng (bảng, cột, ký tự đặc biệt) hơn nhiều so với nội dung người tự gõ. Tự động `PUBLISHED` nghĩa là Fin AI có thể dùng ngay nội dung rác mà chưa ai kiểm — đúng rủi ro `review_status` đã có sẵn trong schema để phòng (dùng chung với luồng `AGENT_ANSWER_PROMOTED` của Epic 3). Người dùng phải bấm publish tay sau khi đọc lại.

## 2. Trigger đồng bộ: tay, không lập lịch — nhất quán với Epic 3 đã chốt

`POST /api/v1/knowledge/sources/{id}/sync`. Không polling/cron.

## 3. Re-sync không tự ghi đè nội dung đã publish

`KnowledgeSource` 1-nhiều `KnowledgeContent` về mặt khái niệm nhưng P1 chỉ cần 1-1 (`KnowledgeContent.source_id` trỏ lại): lần sync đầu tạo mới; lần sync sau — nếu content đó **còn `DRAFT`** thì cập nhật `body`; nếu đã `PUBLISHED`/`ARCHIVED` (con người đã quyết định) thì **bỏ qua, không ghi đè**, trả về trong response để người dùng biết cần tự cập nhật tay nếu muốn.

## 4. Thư viện

- PDF: **Apache PDFBox** (`org.apache.pdfbox:pdfbox`) — chuẩn Java, Apache License, không cần binary ngoài.
- HTML: **Jsoup** (`org.jsoup:jsoup`) — chuẩn de facto Java để parse/strip HTML lấy text.

## 5. Nguồn file PDF: tái dùng `storage-service` đã có

Client tự upload PDF qua `storage-service` (presigned URL, luồng đã có sẵn cho toàn hệ thống) → gửi `fileUrl` kết quả cho `knowledge-service`. `knowledge-service` tự tải file đó về (HTTP GET, PDF thường là URL public S3) để parse — không tự làm upload, không thêm luồng file mới.

## 6. Website: chỉ 1 trang, không crawl đệ quy

Crawl nhiều trang (frontier, giới hạn độ sâu, dedup URL) là tính năng lớn hơn hẳn — hoãn, đúng tinh thần "không thiết kế trước nhu cầu thật" đã dùng xuyên suốt. P1: nhập 1 URL, lấy đúng trang đó.

## 7. Endpoint

```
POST   /api/v1/knowledge/sources                    -- đăng ký nguồn (chưa sync)
GET    /api/v1/knowledge/sources                     -- danh sách
POST   /api/v1/knowledge/sources/{id}/sync           -- đồng bộ tay, trả kết quả (content tạo/cập nhật/bỏ qua)
DELETE /api/v1/knowledge/sources/{id}                -- xoá đăng ký nguồn (KHÔNG xoá content đã tạo trước đó — content đã tách khỏi nguồn khi đã tồn tại độc lập)
```

`config` JSON theo `connector_kind` (đã có ở schema, không đổi):
- `PDF_UPLOAD`: `{"fileUrl": "..."}`
- `WEBSITE_CRAWL`: `{"url": "..."}`

Implement ngay sau đây.
