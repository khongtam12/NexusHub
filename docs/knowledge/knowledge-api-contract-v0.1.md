# Knowledge Hub — API Contract cho phần còn lại của Epic 1 (v0.1)

> Tài liệu con của [`knowledge-feature-plan-v0.1.md`](./knowledge-feature-plan-v0.1.md) + [`knowledge-schema-v0.1.md`](./knowledge-schema-v0.1.md). Chỉ phủ 3 ticket còn lại của Epic 1 (1.6 search/filter, 1.7 bulk actions, 1.9 đa ngôn ngữ) — đây là 3 phần có quyết định thiết kế thật chưa chốt, nên dừng lại viết hợp đồng trước khi code, đúng như đã thống nhất. 1.1/1.2/1.4/1.5/1.8 đã code xong, đã test thật, không lặp lại ở đây — đọc code trực tiếp trong `backend/knowledge-service`.

**Chưa code phần nào trong tài liệu này — đang chờ bạn review.**

---

## 1. Epic 1.6 — Global search + filter

### Quyết định đề xuất: bỏ full-text `tsvector` ở P1, dùng `LIKE` đơn giản

Lý do: `knowledge-schema-v0.1.md §2.2` ban đầu đề xuất cột `search_vector tsvector` sinh tự động (generated column) + GIN index. Nhưng hôm nay vừa gặp 2 lần Hibernate `ddl-auto=update` xử lý sai kiểu cột phức tạp (`@Lob`→`oid`, CHECK constraint không tự cập nhật — xem `knowledge-schema-v0.1.md §6b`). Một generated column `tsvector` là kiểu Postgres đặc thù mà Hibernate **không tự quản lý được** qua annotation thường — sẽ cần native migration SQL viết tay (nằm ngoài `ddl-auto=update`), tăng rủi ro đúng loại lỗi vừa gặp. Với quy mô dữ liệu hiện tại (demo, chưa có tenant thật), `LIKE '%q%'` trên `title`/`body` qua JPA Specification là đủ, không cần đo hiệu năng ranking.

**Khi nào cần nâng cấp lên tsvector thật:** khi số lượng bài viết đủ lớn để `LIKE` chậm (không có ngưỡng cụ thể — đo bằng thực tế, không đoán trước).

### Hợp đồng đề xuất

```
GET /api/v1/knowledge/contents/search
Headers: X-Tenant-Id
Query params (tất cả optional, kết hợp AND):
  q          - string, LIKE trên title OR body (case-insensitive)
  type       - PUBLIC_ARTICLE | INTERNAL_ARTICLE | SNIPPET
  status     - DRAFT | PUBLISHED | ARCHIVED
  folderId   - string
  authorId   - string
  dateFrom   - ISO datetime, lọc theo createdAt >=
  dateTo     - ISO datetime, lọc theo createdAt <=
  finEnabled - boolean
  page       - int, default 0
  size       - int, default 20, max 100
  sort       - "updatedAt,desc" | "title,asc" ... (whitelist cố định, không nhận field tuỳ ý để tránh injection qua sort)

Response: { items: ContentResponse[], page, size, totalElements, totalPages }
```

**Câu hỏi cần bạn xác nhận:** whitelist field cho `sort` — đề xuất chỉ cho phép `updatedAt`, `createdAt`, `title`, `publishedAt` (2 chiều asc/desc). Đủ không, hay cần thêm?

---

## 2. Epic 1.7 — Bulk actions

### Quyết định đề xuất: best-effort per-id, không all-or-nothing

Lý do: nếu 1 trong 50 id được chọn đang ở trạng thái không hợp lệ cho action (vd đã `ARCHIVED` mà bulk publish), all-or-nothing sẽ chặn cả 49 cái hợp lệ còn lại — không đúng kỳ vọng người dùng khi thao tác hàng loạt (đúng UX Intercom: bulk action báo "47 succeeded, 3 failed" chứ không rollback tất cả).

### Hợp đồng đề xuất

```
POST /api/v1/knowledge/contents/bulk
Headers: X-Tenant-Id, X-User-Id
Body: {
  "ids": ["id1", "id2", ...],
  "action": "PUBLISH" | "ARCHIVE" | "DELETE" | "MOVE",
  "targetFolderId": "..."   // chỉ bắt buộc khi action = MOVE
}

Response: {
  "succeeded": ["id1", "id3"],
  "failed": [{"id": "id2", "reason": "Cannot publish an archived content"}]
}
```

Mỗi id xử lý trong transaction riêng (không phải 1 transaction cho cả batch) — 1 id lỗi không rollback các id khác. Tái dùng trực tiếp logic đã có ở `KnowledgeContentService.publishContent`/`archiveContent`/`deleteContent`, chỉ thêm 1 method lặp + bắt exception per-id.

**Câu hỏi cần bạn xác nhận:** MOVE ở đây là đổi `folderId` (giữ nguyên `id`) — có đúng ý "di chuyển" trong danh sách tính năng ban đầu không, hay bạn muốn thêm cả bulk MOVE cho `KnowledgeFolder` (di chuyển nhiều folder cùng lúc)? Đề xuất: chỉ làm bulk cho `KnowledgeContent` ở P1 — di chuyển folder hàng loạt hiếm khi cần và đã có API move-từng-cái ở Epic 1.1.

---

## 3. Epic 1.9 — Đa ngôn ngữ

### Quyết định đề xuất: mỗi bản dịch là 1 `KnowledgeContent` row độc lập, publish độc lập theo locale

Lý do: đơn giản nhất, tái dùng nguyên xi workflow Draft/Published/Archived đã có — không cần thêm state machine mới. Bài tiếng Việt có thể `PUBLISHED` trong khi bản tiếng Anh còn `DRAFT`, đúng thực tế biên tập đa ngôn ngữ (không ép buộc dịch xong hết mới publish được bản gốc).

### Hợp đồng đề xuất

```
POST /api/v1/knowledge/contents/{id}/translations
Headers: X-Tenant-Id, X-User-Id
Body: { "locale": "en", "title": "...", "body": "..." }

-- Tạo 1 KnowledgeContent MỚI:
--   translationGroupId = (content gốc đã có translationGroupId ? dùng lại : content gốc.id)
--   Nếu content gốc chưa có translationGroupId, PATCH luôn content gốc để
--     translationGroupId = chính id của nó (biến nó thành "leader" của group)
--   type/folderId/visibility/authorityLevel/fin_enabled... copy từ content gốc
--   status = DRAFT (bản dịch luôn bắt đầu ở draft)

Response: ContentResponse (bản dịch mới)
```

```
GET /api/v1/knowledge/contents/{id}/translations
-- Trả về mọi content cùng translationGroupId (bao gồm cả bản gốc), để FE
-- hiển thị "bulk-edit theo group" (danh sách các bản dịch + trạng thái mỗi bản)

Response: ContentResponse[]
```

**Câu hỏi cần bạn xác nhận:**
1. "Bulk-edit" trong danh sách tính năng gốc — bạn hình dung là sửa đồng thời nhiều bản dịch cùng lúc (vd đổi `folderId`/tag cho cả group 1 lần) hay chỉ là "xem danh sách bản dịch ở 1 chỗ" (như hợp đồng trên)? Nếu là sửa đồng thời, cần thêm 1 endpoint `PATCH /contents/translations/{groupId}` áp field chung (không phải `title`/`body`, những field đó luôn khác nhau theo ngôn ngữ) cho mọi bản trong group — ví dụ đổi `folderId` hoặc tag cho cả group cùng lúc.
2. Có giới hạn 45 ngôn ngữ như Intercom không, hay để mở (không validate `locale` theo whitelist)? Đề xuất: để mở ở P1 (không validate danh sách), thêm whitelist sau nếu cần.

---

## 4. Tổng hợp — chờ xác nhận trước khi code

| Mục | Điểm cần bạn quyết |
|---|---|
| 1.6 | Whitelist field cho `sort` đã đủ chưa |
| 1.7 | Chỉ bulk cho Content, không bulk cho Folder — đồng ý không |
| 1.9 | "Bulk-edit" nghĩa là sửa đồng thời hay chỉ xem danh sách; có validate whitelist locale không |

Sau khi bạn xác nhận (hoặc chỉnh), tôi code cả 3 ticket theo đúng hợp đồng đã chốt ở đây.
