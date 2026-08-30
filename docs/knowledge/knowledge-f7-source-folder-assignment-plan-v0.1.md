# Knowledge Hub — F7: Gán folder ngay lúc tạo Source (v0.1)

> Nối tiếp phát hiện ở hội thoại 2026-08-22 (sau F6): content sinh ra từ `PDF_UPLOAD`/
> `WEBSITE_CRAWL` là `KnowledgeContent` thật (cùng bảng, cùng loại với article viết
> tay — `KnowledgeSourceService.java:118-136`), nhưng **không bao giờ được gán
> `folderId` lúc tạo**, và trang Sources định tuyến "Documents"/"Websites" sang
> `sources/manage` (bảng quản lý kết nối) thay vì Content — nên chỉ Sources/Manage
> tiếp cận được, không vào được cây folder. Tài liệu này lấp đúng 2 lỗ hổng đó.

---

## 1. Quyết định phạm vi

| # | Vấn đề | Quyết định | Lý do |
|---|---|---|---|
| 1 | Chọn folder lúc tạo source | Thêm field **Folder** vào `create-source-modal.tsx`, áp dụng cho **cả batch** (mọi file PDF + source Website tạo trong 1 lần submit đi vào cùng 1 folder đã chọn) | Đúng yêu cầu "linh hoạt, dễ dùng, khỏi phải move sau" — không làm folder-picker riêng từng dòng file (rối UI, không ai cần chọn 10 file vào 10 folder khác nhau cùng lúc) |
| 2 | Tạo folder mới ngay trong modal | Thêm hàng "+ New folder" trong dropdown Folder (`Select` + `popupRender`, antd v6) — tạo xong tự chọn luôn, không cần đóng modal | Đúng yêu cầu "chọn folder or create new" |
| 3 | Folder mới tạo là con của folder nào | **Con của folder đang chọn trong dropdown** (nếu chưa chọn gì → tạo ở root) | Ngữ nghĩa "tạo sub-folder ngay tại đây" — khớp hành vi "New sub-folder" đã có ở sidebar, không bắt người dùng chọn cha riêng |
| 4 | Lưu `folderId` ở đâu phía backend | Thêm cột `folder_id` vào `KnowledgeSource` (mới, nullable) — `KnowledgeSourceService.upsertContent()` CHỈ áp dụng lúc **tạo mới** content (nhánh `existing.isEmpty()`), không ghi đè folder ở lần sync sau (tôn trọng nếu người dùng đã move tay content đó sau khi tạo) | Khớp hành vi cột `effective_to`/partial-update đã có: chỉ set field 1 lần đúng lúc tạo, tôn trọng chỉnh sửa tay sau đó |
| 5 | Liên kết source → content thường trực | Thêm cột `last_content_id` vào `KnowledgeSource`, set khi tạo content lần đầu; `SourceResponse` trả kèm field này; `manage-sources-page.tsx` thêm nút "Open content" cố định theo từng dòng (thay vì chỉ có banner tạm biến mất sau khi tắt/reload) | Đã đề xuất ở lượt trước, người dùng xác nhận triển khai luôn |
| 6 | Đổi enum có dữ liệu? | **Không** — cả 2 cột mới đều `nullable String`, không phải enum, an toàn với `ddl-auto=update` (thêm cột mới, không phải thêm giá trị enum — khác lớp rủi ro đã cảnh báo ở v0.1 §Epic 1) | |

---

## 2. WBS

| # | Việc | File |
|---|---|---|
| G1 | ✅ Thêm cột `folder_id`, `last_content_id` vào `KnowledgeSource` | `model/KnowledgeSource.java` |
| G2 | ✅ `CreateSourceRequest` nhận thêm `folderId` optional | `dto/request/CreateSourceRequest.java` |
| G3 | ✅ `KnowledgeSourceService.createSource()` lưu `folderId` vào entity | `service/KnowledgeSourceService.java` |
| G4 | ✅ `upsertContent()`: nhánh tạo mới set `.folderId(source.getFolderId())` cho `KnowledgeContent`, set `source.setLastContentId(saved.getId())` (nhánh update giữ nguyên, không đụng folder/lastContentId) | như trên |
| G5 | ✅ `SourceResponse` trả thêm `folderId`, `lastContentId` (mapper tự khớp theo tên field, không cần sửa `KnowledgeMapper.java`) | `dto/response/SourceResponse.java` |
| G6 | ✅ Frontend: `CreateSourceRequest`/`SourceResponse` type khớp field mới | `services/knowledge-source.service.ts` |
| G7 | ✅ `create-source-modal.tsx`: thêm `Form.Item name="folderId"` — `Select` liệt kê folder (thụt lề theo depth), `popupRender` thêm hàng "+ New folder" gọi `knowledgeFolderService.createFolder()` rồi tự chọn | `components/create-source-modal.tsx` |
| G8 | ✅ Truyền `folderId` vào cả 2 nhánh `createSource()` (WEBSITE_CRAWL đơn + pool PDF nhiều file) | như trên |
| G9 | ✅ `manage-sources-page.tsx`: cột "Content" — nút "Open content" dùng `source.lastContentId` (cố định, không phụ thuộc banner), hoặc "Not synced yet" | `manage-sources-page.tsx` |
| G10 | ⬜ Hồi quy tay: tạo source mới chọn folder có sẵn; tạo source + tạo folder mới ngay trong modal; sync lại 1 source cũ (đã có content) xác nhận KHÔNG bị đổi folder | **Chưa làm** — cần bạn tự kiểm tra qua UI sau khi rebuild `knowledge-service` |

**Xác nhận build**: `docker compose build knowledge-service` chạy `BUILD SUCCESS` (2026-08-22) — cột mới an toàn với `ddl-auto=update` (thêm cột nullable, không phải đổi enum). `npx tsc --noEmit` + `eslint` sạch toàn bộ phía frontend.

---

## 3. Ngoài phạm vi

- Folder riêng cho từng file trong 1 batch multi-PDF — cố ý gộp 1 folder cho cả batch (§1 quyết định #1).
- Đổi folder hàng loạt cho các source/content đã tồn tại trước F7 — chỉ áp dụng cho source tạo mới từ đây trở đi; source cũ vẫn `folderId = null` như hiện tại (không có migration dữ liệu ngược).
