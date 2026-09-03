# Knowledge Hub — GitHub Connector (v0.1)

> **Bối cảnh.** Bước kế tiếp sau B3 (tách `SourceConnector` interface). Thêm
> connector thật đầu tiên từ kiến trúc mới: `GithubConnector implements
> SourceConnector`. Chỉ backend — form frontend là bước riêng sau khi backend
> chạy được.

## 1. Quyết định thiết kế

| # | Vấn đề | Quyết định | Lý do |
|---|---|---|---|
| D1 | Repo công khai hay riêng tư? | **v1 chỉ repo công khai, KHÔNG nhận token.** | `KnowledgeSource.config` là cột TEXT plaintext, không có hạ tầng mã hoá at-rest. Lưu Personal Access Token vào đó là lỗ hổng bảo mật thật, không phải rủi ro lý thuyết. Repo riêng tư (cần token) hoãn tới khi có cột/bảng secret riêng — xem thảo luận 2026-08-31. |
| D2 | Dùng `SafeHttpFetcher` hay viết HTTP client riêng? | **Dùng lại `SafeHttpFetcher`** (`fetchBytes`), không viết đường fetch thứ hai. | Vì D1 (không auth header), lời gọi tới `api.github.com`/`raw.githubusercontent.com` chỉ là GET công khai -- đúng khuôn `SafeHttpFetcher` đang phục vụ. Giữ đúng nguyên tắc D4 cũ của Giai đoạn D ("mọi request ra Internet đi qua 1 đường fetch duy nhất"). |
| D3 | Liệt kê file bằng cách nào? | Git Trees API, 1 request: `GET /repos/{owner}/{repo}/git/trees/{branch}?recursive=1`. Nếu response có `"truncated": true` → **ném lỗi, cả run FAILED**, không âm thầm sync thiếu. | Đúng tinh thần "trần cứng, không âm thầm cắt" đã có ở `CrawlConfig.MAX_ALLOWED_PAGES`. Repo quá lớn để trees API liệt kê hết trong 1 request là ca hiếm, và người dùng cần BIẾT thay vì tưởng đã sync đủ. |
| D4 | Lọc file nào để sync? | Field `includePatterns`/`excludePatterns` (list string, so khớp bằng `contains`) -- **tái dùng nguyên `UrlNormalizer.matchesPatterns()`** đã có cho crawl, áp lên `path` thay vì URL. Mặc định `includePatterns = [".md", ".mdx"]`. | Nhất quán ngôn ngữ filter giữa các connector thay vì mỗi loại phát minh 1 kiểu pattern riêng. Hàm đã có sẵn, đã có test (`UrlNormalizerTest`), không viết lại. |
| D5 | Phát hiện file đổi thế nào? | Dùng **blob SHA từ chính Trees API** làm `externalHash`, không tự băm SHA-256 nội dung để so sánh trước khi tải. Trước khi fetch raw content, gọi `upserter.isUnchanged(tenantId, sourceId, path, blobSha)` -- true thì bỏ qua HẲN việc tải file. | Đây là lợi ích chính của connector API so với crawl (đã bàn 2026-08-31): biết trước cái gì đổi mà không cần tải về. `SourceContentUpserter.upsertPage()` hiện LUÔN tự tính `sha256(body)` -- phải thêm 1 overload nhận hash làm sẵn (xem D6) mới tận dụng được. |
| D6 | Đổi gì ở `SourceContentUpserter`? | Thêm overload `upsertPage(..., String hash)` -- bản 7-tham số cũ gọi bản mới với `sha256(body)`, hành vi cũ giữ nguyên 100%. Thêm method mới `isUnchanged(tenantId, sourceId, externalRef, hash)` (read-only, so `hash` với `externalHash` đã lưu). | Bổ sung thuần, không sửa method cũ -- `PdfUploadConnector`/`WebsiteCrawlConnector` không cần đổi 1 dòng nào. |
| D7 | Nội dung file lấy từ đâu? | `raw.githubusercontent.com/{owner}/{repo}/{branch}/{path}` (KHÔNG dùng Contents API `api.github.com/.../contents/...`). | `raw.githubusercontent.com` không tính vào rate limit của `api.github.com` -- quan trọng vì D1/D2 nghĩa là không có token, trần chỉ 60 request/giờ/IP cho riêng `api.github.com`. Dồn hết lời gọi tốn rate limit vào đúng 1 request Trees API. |
| D8 | Tiêu đề content lấy từ đâu? | Dòng `# ` đầu tiên trong Markdown nếu có, không thì lấy tên file (bỏ đuôi mở rộng). | Cùng khuôn fallback `!doc.title().isBlank() ? doc.title() : page.url()` của `WebsiteCrawlConnector`. |
| D9 | Prune file bị xoá ở repo | Field `pruneMissing` (mặc định `false`), gọi `upserter.handleMissingPages()` ở cuối -- y hệt `WebsiteCrawlConnector`. | Tái dùng nguyên cơ chế đã có, không phát minh khái niệm mới. |

## 2. Config schema

```json
{
  "owner": "octocat",
  "repo": "hello-world",
  "branch": "main",
  "includePatterns": [".md", ".mdx"],
  "excludePatterns": [],
  "pruneMissing": false
}
```

`owner`/`repo`/`branch` bắt buộc (thiếu -> `IllegalArgumentException`, cùng khuôn lỗi `PdfUploadConnector` báo thiếu `fileUrl`). Không có field token.

## 3. Rủi ro

| Rủi ro | Mức | Giảm thiểu |
|---|---|---|
| Rate limit 60/giờ chạm giữa lần sync ĐẦU TIÊN của repo lớn (>50 file mới) | Trung bình | Không đặc cách -- lỗi 403 rate-limit rơi vào nhánh catch từng file có sẵn của vòng lặp (giống lỗi mạng bất kỳ), run kết thúc PARTIAL với lastError rõ ràng, không phải sự cố im lặng |
| Sau này thêm hỗ trợ repo riêng tư, ai đó lỡ thêm field `token` thẳng vào config JSON hiện có | Thấp (tương lai) | Ghi rõ D1 làm mốc; khi làm repo riêng tư phải là 1 kế hoạch riêng có bảng secret mã hoá, không vá thêm field vào `config` |

## 4. Nghiệm thu

- `mvn -q -DskipTests package` xanh.
- `mvn test` xanh, không hỏng 61 test hiện có; test mới cho `isUnchanged`/overload hash (nếu cần) hoặc test cho path-matching nếu logic riêng.
- `SourceSyncRunner` **không sửa 1 dòng nào** (đúng lời hứa của B3 -- thêm connector chỉ thêm 1 `@Component`).

## 5. Ngoài phạm vi bước này

- Frontend (`create-source-modal.tsx`, `new-content-entry-modal.tsx`) -- bước riêng sau khi backend chạy được.
- Repo riêng tư / token / OAuth App / GitHub App -- hoãn, xem D1.
- Webhook `push` để sync tức thời -- vẫn dùng lịch `nextSyncAt` sẵn có của `SourceSyncScheduler`.
