# Knowledge Hub — Tách `SourceConnector` interface khỏi `SourceSyncRunner` — v0.1

> **Bối cảnh.** Chuẩn bị thêm connector GitHub và Google Drive (xem thảo luận
> 2026-08-31 về cơ chế Intercom: sync qua API, không crawl). `SourceSyncRunner`
> hiện dispatch bằng `if/else` cứng theo `ConnectorKind`, nhét cả logic PDF lẫn
> Website vào 1 class. Thêm connector thứ 3 kiểu này sẽ vá thêm 1 nhánh `else if`
> và phình class vốn đã 365 dòng. Bước này CHỈ tách kiến trúc — **không** viết
> GitHub/Drive connector thật, không đổi hành vi bất kỳ đường sync nào đang chạy.

## 1. Ràng buộc bắt buộc giữ nguyên (đọc code xác nhận 2026-08-31)

- `SourceSyncRunner.run(runId, tenantId, sourceId, userId)` là **entry point công
  khai duy nhất**, gọi từ `KnowledgeSourceService.java:274` và
  `SourceSyncScheduler.java:93`. Chữ ký **không được đổi**.
- `run()` là `@Async` và **không được** `@Transactional` (bẫy self-invocation đã
  ghi trong javadoc lớp — Epic 1.7). Mọi ghi DB đi qua `SourceSyncRunService`/
  `SourceContentUpserter` (đã `@Transactional` riêng).
- Luật backfill (`SourceContentUpserter.upsertPage` tham số `isSeedUrl`) so
  **đúng URL** đã cấu hình cho source, không phải "trang đầu tiên xử lý" — bug đã
  vá 2026-08-30. Khi tách, giữ nguyên cách tính `seedUrl` y hệt.
- `classify()` phân loại SUCCEEDED/PARTIAL/FAILED dựa trên `counters` đã được
  connector điền — logic này (đặc biệt ca `found==0 && skipped==0` → FAILED, vá
  ở H3) **không đổi**.
- Circuit breaker H3 (`markSource`, `CONSECUTIVE_FAILURES_TO_BREAK=3`) là
  orchestration cấp run, không thuộc về 1 connector cụ thể.
- `SourceSyncRunnerTest` gọi thẳng `SourceSyncRunner.extractPdfText(pdfBytes)`
  (package-private, static). Di chuyển method thì di chuyển test theo, đổi tên
  gọi — không được để test đỏ.

## 2. Quyết định thiết kế

| # | Vấn đề | Quyết định |
|---|---|---|
| D1 | Hình dạng interface | `String sync(runId, tenantId, userId, source, counters) throws Exception` — trả về lỗi trang **đầu tiên** (nullable) để `finishOk` hiển thị cùng PARTIAL/FAILED; ném `Exception` chỉ dành cho lỗi **cấp nguồn** (config sai, discovery chết hẳn) → cả run FAILED. Lỗi từng trang/file lẻ connector tự nuốt, đếm vào `counters.failed`, **không** ném ra ngoài. |
| D2 | Cơ chế dispatch | Spring tự autowire `List<SourceConnector>` vào `SourceSyncRunner`; constructor dựng `Map<ConnectorKind, SourceConnector>`. Thêm GitHub sau này = thêm 1 `@Component` mới implement interface, **0 dòng sửa** ở `SourceSyncRunner`. |
| D3 | Package | `service/connector/` — chứa `SourceConnector`, `PdfUploadConnector`, `WebsiteCrawlConnector`. `SourceSyncRunner` ở nguyên `service/`. |
| D4 | Ở lại vs chuyển đi | **Ở lại** (`SourceSyncRunner`): `run()` (claim/dispatch/catch-all), `finishOk()`, `classify()`, `applyOutcome()`, `markSource()` (H3). **Chuyển** sang `PdfUploadConnector`: thân `syncPdf()` + `extractPdfText()` + 3 helper trích PDF. **Chuyển** sang `WebsiteCrawlConnector`: thân `syncWebsite()`. |
| D5 | Ai gọi `finishOk()` | Hiện mỗi `syncPdf`/`syncWebsite` tự gọi ở cuối. Sau khi tách: connector CHỈ trả `firstPageError`; `run()` gọi `finishOk()` đúng 1 lần, thống nhất cho mọi connector. |
| D6 | Test PDF | Di chuyển `SourceSyncRunnerTest.java` sang package `service.connector`, đổi lời gọi thành `PdfUploadConnector.extractPdfText(...)`. Giữ method package-private + static (đúng lý do cũ: test không cần dựng bean). |
| D7 | Parsing config | Mỗi connector tự có field `ObjectMapper` riêng (`new ObjectMapper()`), giữ nguyên như `SourceSyncRunner` hiện tại — không đổi thành Spring bean chung (ngoài phạm vi, tránh đổi hành vi không liên quan). |

## 3. Rủi ro

| Rủi ro | Giảm thiểu |
|---|---|
| Tách sai làm lệch hành vi tinh vi (progress flush mỗi 5 trang, cờ `isSeedUrl`) | Copy nguyên văn logic, KHÔNG "tiện tay cải tiến" trong lúc tách |
| `SourceSyncRunnerTest` đỏ vì đổi vị trí method | Move test cùng lúc, đổi đúng 1 lời gọi, chạy lại 2 case cũ |
| Import thừa còn sót ở `SourceSyncRunner` sau khi rút hết logic PDF/Website | Dọn import (PDFBox, Jsoup, WebCrawler, SafeHttpFetcher...) sau khi tách xong |

## 4. Nghiệm thu

- `mvn -q -DskipTests package` xanh.
- `mvn test` xanh — đặc biệt 2 case của `SourceSyncRunnerTest` (đã move) pass y hệt.
- `KnowledgeSourceService.java:274` và `SourceSyncScheduler.java:93` **không cần sửa** (chữ ký `run()` không đổi).
- `git diff` cho thấy 3 file mới trong `service/connector/`, `SourceSyncRunner.java` gọn lại còn phần orchestration.

## 5. Ngoài phạm vi bước này

- GitHub connector, Google Drive connector (bước kế tiếp riêng).
- Đổi `SourceSyncScheduler`, `KnowledgeSourceService`, hay bất kỳ gì ở frontend.
- Đổi luật nghiệp vụ (backfill, prune, circuit breaker) — thuần refactor kiến trúc.
