# Knowledge Hub — F6: Upload PDF nhiều file, đồng bộ & bất đồng bộ đúng (v0.1)

> Bám theo `knowledge-feature-plan-v0.2.md` (đã xong F1→F5). Tài liệu này lấp đúng phần
> upload PDF ở `create-source-modal.tsx` — hiện đang lỗi thật (không phải thiếu tính
> năng), cộng thêm nâng cấp lên upload nhiều file có xử lý bất đồng bộ đúng.
> Điều tra gốc đã chốt trong hội thoại 2026-08-22, không suy đoán — mọi số dòng dưới đây
> đọc từ code thật tại thời điểm viết tài liệu.

---

## 1. Vì sao cần sửa — 4 phát hiện đã xác nhận

| # | Vấn đề | Bằng chứng | Mức độ |
|---|---|---|---|
| 1 | **"Upload a PDF file first" luôn hiện dù đã upload xong** | Lệch hợp đồng API: `StorageController.java:47-59` trả `{status,message,data:{id,url,fileName}}`, nhưng `storage.service.ts:55-61` (`uploadFile()`) đọc như thể response phẳng `{id,url,fileName}`. `result.url` luôn `undefined` → `create-source-modal.tsx:66` set `pdfFileUrl` luôn `undefined` → `handleFinish:78` luôn chặn. | **Chặn cứng, ưu tiên cao nhất** |
| 2 | Cùng lỗi #1 xảy ra ở **1 chỗ khác** | `editor-commands.tsx:28-29` (nút đính kèm file trong toolbar editor bài viết) gọi cùng `storageService.uploadFile()` bị lỗi y hệt — chèn `[filename](undefined)` vào Markdown, không báo lỗi. | Phải sửa cùng lúc (chung root cause) |
| 3 | **Giới hạn file 100MB chưa khả thi ở backend** | `storage-service/application.properties` không khai `spring.servlet.multipart.max-file-size`/`max-request-size` → Spring Boot mặc định **1MB/10MB**. Bất kỳ PDF > ~1MB đã bị chặn ở backend hôm nay, không liên quan UI. | Chặn cứng cho mục tiêu 100MB |
| 4 | **Upload nhiều file bị khoá cứng ở UI, không phải ở dữ liệu** | `create-source-modal.tsx:60` `maxCount: 1`. Mô hình backend (`KnowledgeSourceService.java:81-83`, `CreateSourceRequest.java:8`) vốn là **1 `KnowledgeSource` = 1 `fileUrl` = 1 `KnowledgeContent`** — hỗ trợ nhiều file nghĩa là gọi `createSource()` nhiều lần (1 lần/file), không cần đổi schema. | Không chặn, chỉ cần thiết kế đúng ở frontend |
| 5 | **Không có preview (icon con mắt)** | `uploadProps` (`create-source-modal.tsx:58-75`) không có `onPreview`. Chưa từng implement, không phải bị ẩn/khoá quyền. | Thiếu tính năng, không phải bug |

---

## 2. Quyết định phạm vi

| # | Vấn đề | Quyết định | Lý do |
|---|---|---|---|
| 1 | Sửa lỗi #1/#2 | Sửa tại **`storage.service.ts`** (1 chỗ), không sửa từng call site | Root cause nằm ở tầng service đọc sai shape response; sửa đúng tầng đó tự động fix cả `create-source-modal.tsx` lẫn `editor-commands.tsx` |
| 2 | Backend response shape của `/storage/upload` | Sửa **frontend đọc `response.data.data`**, không đổi backend `StorageController` | `/storage/upload` có thể đang được service khác dùng đúng như hiện trạng (chưa audit hết); đổi response backend là thay đổi hợp đồng API rộng hơn cần thiết cho bug này. Xác nhận lại ở bước triển khai trước khi chốt (§6 rủi ro #1) |
| 3 | Giới hạn kích thước | Nâng `max-file-size=100MB`, `max-request-size=1100MB` (dư cho tối đa 10 file × 100MB/request nếu client gộp) ở `storage-service`; validate **client-side** bằng `beforeUpload` để chặn sớm, không tốn băng thông cho file chắc chắn sẽ bị backend từ chối | Chặn ở 2 tầng: UX tốt (báo ngay, không cần chờ network) + backend vẫn là nguồn sự thật cuối cùng |
| 4 | Upload nhiều file | Tối đa **10 file/lượt**, mỗi file → **1 lần gọi `createSource()` riêng** (đúng mô hình 1:1 có sẵn) | Không đổi schema, không đổi `ai-service` ingestion |
| 5 | Đồng thời (concurrency) khi upload | **Hàng đợi giới hạn song song** (worker pool, mặc định 3 upload cùng lúc), không phải "bắn hết 10 request cùng lúc" | Xem §3 — 10 request `multipart/form-data` cùng lúc qua Spring Cloud Gateway (reactive) dễ gây nghẽn kết nối/timeout; pool nhỏ vẫn nhanh hơn tuần tự nhiều mà không đấm thẳng vào gateway |
| 6 | Preview | Thêm `onPreview` mở file trong tab mới (dùng URL thật từ response đã sửa ở #1); không build viewer PDF nhúng (out of scope) | Đủ nhu cầu "xem lại file đã chọn đúng chưa", không cần render PDF tại chỗ |

---

## 3. Thiết kế xử lý bất đồng bộ & đồng thời (trọng tâm tài liệu)

### 3.1. State machine cho từng file

Mỗi file chọn vào modal có 1 dòng trạng thái độc lập, không dùng chung 1 boolean `isUploading` như hiện tại (hiện tại `isUploading` là 1 cờ global cho toàn modal — sai khi có nhiều file):

```
queued -> uploading -> done (giữ url) 
                    \-> error (giữ lý do, cho phép Retry)
```

- `queued`: đã chọn, đủ điều kiện `beforeUpload` (đúng loại PDF, ≤100MB), đang chờ tới lượt trong hàng đợi.
- `uploading`: request `/storage/upload` đang chạy — hiện progress bar (antd `Upload` tự có `onProgress` qua `customRequest`, nối vào state).
- `done`: có `url` thật, sẵn sàng đưa vào `createSource()`.
- `error`: giữ message lỗi riêng cho đúng file đó (không phải 1 toast chung), có nút **Retry** chỉ chạy lại đúng file này.

### 3.2. Hàng đợi giới hạn song song (concurrency pool)

- Không dùng `Promise.all(files.map(upload))` (bắn hết cùng lúc) và không dùng `for...of` tuần tự thuần (chậm, không tận dụng song song).
- Dùng 1 pool đơn giản: hằng số `MAX_CONCURRENT_UPLOADS = 3`. Khi 1 file rơi vào `queued`, nếu số file đang `uploading` < 3 thì chuyển sang `uploading` ngay; nếu không, chờ tới khi 1 slot trống (1 file khác chuyển từ `uploading` sang `done`/`error`).
- Cài bằng 1 hook nội bộ (`useUploadQueue` hoặc tương đương) giữ `Map<fileId, FileUploadState>`, không phải nhiều `useState` rời rạc — tránh race giữa các lần `setState` chồng nhau khi nhiều upload xong gần như cùng lúc (đây là lỗi dễ gặp nhất khi làm concurrency ẩu: dùng `setState(prev => ...)` dạng updater, không dùng giá trị closure cũ).

### 3.3. Huỷ/loại trừ đúng file khi người dùng thao tác giữa chừng

- Xoá 1 file đang `uploading`: không hủy được request `multipart/form-data` đã gửi (không dùng `AbortController` cho `customRequest` của antd ở bản này — out of scope làm cancel thật), nhưng **phải bỏ qua kết quả trả về muộn** của file đã bị xoá — theo đúng pattern `cancelled` flag đã dùng nhất quán trong toàn bộ Knowledge frontend (`use-knowledge-folders.ts`, `content-versions-panel.tsx`...): khi resolve, kiểm tra file đó còn tồn tại trong state map không, không còn thì bỏ qua, không set state trên file đã bị gỡ.
- Đóng cả modal giữa chừng (bấm Cancel khi có file đang uploading): tương tự — theo cùng nguyên tắc, các promise còn treo phải tự kiểm tra "component còn mounted / file còn trong danh sách" trước khi set state, không throw, không crash.

### 3.4. Bấm "Create" khi có file `done` lẫn `error`

Theo đúng khuôn **best-effort per-item** đã dùng nhất quán ở Bulk actions (`bulk-action-toolbar.tsx` — hàm `reportResult`, `knowledge-api-contract-v0.1.md §2`):

- Chỉ những file `done` mới được đưa vào vòng lặp gọi `createSource()` (1 request/file, cũng theo cùng nguyên tắc pool giới hạn song song ở §3.2 — tránh bắn 10 request tạo source cùng lúc).
- Kết quả tạo source cũng là best-effort: hiện rõ "N nguồn tạo thành công, M nguồn lỗi (lý do)", không gộp thành 1 toast chung chung.
- File đang `error` (upload thất bại) không chặn việc tạo source cho các file đã `done` — không có kiểu "1 file lỗi thì huỷ hết" (khác hẳn hành vi hiện tại chỉ hỗ trợ 1 file nên không có khái niệm này).

### 3.5. Validate kích thước/loại file — client-side trước, backend là sự thật cuối

`beforeUpload` (antd) chặn **trước khi** đưa vào hàng đợi upload:
- Không phải PDF (`file.type !== "application/pdf"`) → từ chối ngay, toast rõ tên file.
- > 100MB → từ chối ngay, không tốn request.
- Đã chọn đủ 10 file → chặn chọn thêm (báo rõ, không im lặng bỏ qua).

Đây chỉ là hàng rào UX — giới hạn thật vẫn phải nằm ở `storage-service` (mục #3 ở bảng §2), vì `beforeUpload` chặn được ở UI nhưng không chặn được ai đó gọi thẳng API.

---

## 4. WBS

| # | Việc | Ghi chú |
|---|---|---|
| U1 | ✅ Sửa `storage.service.ts::uploadFile()` đọc đúng `response.data.data`, thêm `onProgress` callback (dùng cho progress bar per-file ở U6) | `storage.service.ts` |
| U2 | ✅ Xác nhận chỉ 2 call site dùng `uploadFile()` (`create-source-modal.tsx`, `editor-commands.tsx`) — cả hai tự hết lỗi sau U1, không cần sửa riêng | |
| U3 | ✅ Nâng `spring.servlet.multipart.max-file-size=100MB`, `max-request-size=1100MB` ở `storage-service/application.properties` | Cần restart container `nexushub-storage-service` để áp dụng |
| U4 | ~~Kiểm tra Spring Cloud Gateway (reactive) proxy file lớn ổn không~~ — **bỏ qua theo quyết định người dùng (2026-08-22): không test thật với file ~100MB, giả định gateway chịu được, không tốn tài nguyên cho việc này.** | Rủi ro §6 #2 (chấp nhận rủi ro, không chặn tiến độ) |
| U5 | ✅ `hooks/use-file-upload-queue.ts` — state map theo file (`queued/uploading/done/error`), pool giới hạn song song (3), `validate()` chặn sai loại/quá size/quá 10 file | File mới |
| U6 | ✅ Dựng lại UI `create-source-modal.tsx` nhánh PDF_UPLOAD: danh sách nhiều dòng file với progress/status/Retry/Remove/Preview (eye icon mở `url` tab mới) | |
| U7 | ✅ `handleFinish` nhánh PDF_UPLOAD lặp `createSource()` theo pool (3 song song) cho các file `done`, báo kết quả best-effort (giống `reportResult` ở bulk actions); tên source tự lấy từ tên file (bỏ đuôi `.pdf`) | Field "Name" ẩn khi connector = PDF_UPLOAD (mỗi file 1 tên riêng, không còn 1 field tên chung) |
| U8 | ⬜ Hồi quy tay: 1 file nhỏ, nhiều file đồng thời (trộn hợp lệ/quá cỡ/sai loại), xoá 1 file giữa lúc đang upload, đóng modal giữa chừng | **Chưa làm** — cần bạn tự kiểm tra trên UI thật (restart `npm run dev` + `docker compose up -d --build storage-service`), không dùng browser tooling để tự test theo quy ước dự án |

---

## 5. Ngoài phạm vi (cố ý, ghi để không quên)

- Preview PDF nhúng ngay trong modal (render trang PDF) — chỉ mở tab mới bằng URL thật.
- Hủy request đang bay bằng `AbortController` — chỉ bỏ qua kết quả trả muộn, không hủy network request thật.
- Đổi mô hình `KnowledgeSource` sang "1 source nhiều file" — giữ nguyên 1:1, nhân theo số file.
- Tăng số file > 10 hoặc kích thước > 100MB — 2 con số này là chốt theo đúng yêu cầu, không phải giới hạn kỹ thuật cứng.

---

## 6. Rủi ro

1. **U2 chưa audit hết**: nếu có service/route khác đang dựa vào đúng response `{status,message,data}` hiện tại của `/storage/upload` mà tự đọc đúng `data.data`, sửa ở tầng `storage.service.ts` là an toàn (chỉ đổi phía đọc, không đổi backend) — nhưng vẫn cần chạy U2 để chắc chắn không có nơi nào đang cố tình dựa vào field sai (ví dụ đang đọc `response.data.data` thủ công ở đâu đó ngoài 2 chỗ đã tìm thấy).
2. **U4 (gateway + file lớn)** — quyết định chủ động chấp nhận rủi ro (2026-08-22): không test thật file ~90-100MB qua gateway để tiết kiệm tài nguyên. Nếu sau này có báo lỗi upload file lớn qua gateway ở môi trường thật, đây là nghi phạm đầu tiên cần quay lại kiểm tra (`spring.codec.max-in-memory-size` hoặc timeout của Spring Cloud Gateway).
3. **Pool 3 upload song song** là số khởi điểm hợp lý, không phải số đã benchmark — có thể chỉnh sau khi thấy hành vi thật trên mạng/máy chủ dev.
