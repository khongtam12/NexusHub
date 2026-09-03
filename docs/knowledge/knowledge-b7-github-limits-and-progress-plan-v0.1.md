# Knowledge Hub — Trần file GitHub + sửa tiến trình lúc tạo source — v0.1

> **Bối cảnh.** 2 vấn đề phát hiện lúc người dùng hỏi kỹ về connector GitHub
> 2026-08-31: (1) chưa có trần cứng bảo vệ luồng async dùng chung, (2) thanh tiến
> độ không hiện đúng lúc vừa tạo source mới (bug thật, không riêng GitHub — xem
> §2). Gộp cả 2 vào 1 kế hoạch vì cùng đụng `GithubRepoPickerModal`/
> `CreateSourceModal`/`manage-sources-page.tsx`.

---

## 1. Trần số file GitHub

### Quyết định

| # | Vấn đề | Quyết định |
|---|---|---|
| D1 | Đếm trần dựa trên gì | **File đã khớp include/exclude pattern** (tương đương `counters.found` hiện có), TRƯỚC khi biết file nào lỗi. File không khớp pattern (`.txt`, `.json`...) không bao giờ được đếm -- đã đúng từ B4, không đổi. File khớp pattern nhưng lỗi lúc tải vẫn tính vào trần (đã "dùng 1 suất" thử) nhưng KHÔNG tính là thành công ở kết quả hiển thị (`counters.failed`, đã tách riêng sẵn, không đổi) |
| D2 | Con số trần | **200**, y hệt `CrawlConfig.MAX_ALLOWED_PAGES` của Website -- tái dùng đúng con số đã có, không tự bịa số riêng cho GitHub (phản hồi người dùng: "sao không dùng lại của Website") |
| D3 | Có field cho người dùng tự đặt không | Có -- `maxFiles` (optional, mặc định = trần cứng nếu không gửi), cùng khuôn `maxPages` của Website: field trong form + validate `1..MAX_ALLOWED_FILES` ở backend |
| D4 | maxDepth | **KHÔNG làm** -- người dùng đã xác nhận bỏ. Lý do đã thống nhất: Trees API `?recursive=1` trả nguyên cây trong 1 request, giới hạn "độ sâu" không tiết kiệm được request nào (khác Website, nơi mỗi cấp sâu hơn tốn thêm request thật). Thu hẹp phạm vi theo thư mục đã làm được qua `includePatterns` có sẵn |
| D5 | Kiểm tra ở đâu | Sau khi đếm số entry khớp pattern trong response Trees API, TRƯỚC vòng lặp tải nội dung -- vượt trần thì ném lỗi ngay (cả run FAILED), không chạy dở dang rồi dừng giữa chừng |

### Việc cần làm (backend)

- `GithubConfig` -- thêm field `maxFiles` (Integer, nullable = dùng trần mặc định), hằng số `MAX_ALLOWED_FILES = 200` (public, cùng chỗ với `DEFAULT_INCLUDE_PATTERNS`)
- `GithubConfig.parse()` -- validate `maxFiles` trong khoảng `1..MAX_ALLOWED_FILES` nếu có gửi, lỗi 400 nếu vượt (đúng khuôn `CrawlConfig` validate `maxPages`)
- `GithubConnector.sync()` -- sau khi lọc `tree` theo pattern, đếm số entry khớp TRƯỚC khi vào vòng lặp tải. Vượt `maxFiles` (hoặc `MAX_ALLOWED_FILES` nếu không đặt) -> ném `IllegalStateException` rõ ràng ("N file khớp pattern, vượt trần M -- thu hẹp includePatterns hoặc đặt maxFiles nhỏ hơn"), KHÔNG tải file nào cả

### Việc cần làm (frontend)

- `knowledge-source.service.ts` -- `GithubSourceConfig` thêm `maxFiles?: number`
- `lib/github-config.ts` -- `buildGithubConfig`/`parseGithubConfig` thêm field, mặc định không gửi (để backend tự áp trần)
- `github-repo-picker-modal.tsx` VÀ `create-source-modal.tsx` (nhánh GitHub public) -- thêm `InputNumber` cho `maxFiles`, `min=1 max=200`, cùng khuôn ô `Max pages` của Website

### Test

- `GithubConfigTest` -- `maxFiles` hợp lệ/vượt trần/không gửi (mặc định)
- `GithubConnectorSyncTest` -- ca repo có N file khớp pattern > trần -> `sync()` ném lỗi, KHÔNG gọi `upserter.upsertPage` lần nào (verify `never()`)

---

## 2. Sửa tiến trình không hiện lúc vừa tạo source (bug thật, mọi connector)

### Chẩn đoán xác nhận bằng đọc code

`GithubRepoPickerModal.handleFinish()` gọi `syncSource(source.id)`, nhận về `{runId, message}` nhưng **vứt bỏ `runId`**, báo toast "created and synced" (sai thì -- sync vẫn chạy nền). `onCreated()` gọi lên chỉ `loadSources()`, không có `runId` nào để `SourceProgressCell` bám -- **không hiện tiến trình đúng lúc cần nhất**.

Soát lại thấy **CreateSourceModal (Website/PDF) bị y hệt** -- `activeRuns` (thứ điều khiển `SourceProgressCell`) chỉ được set trong `handleSync()` (nút "Sync now" trên 1 dòng có sẵn), KHÔNG BAO GIỜ được set lúc vừa tạo mới, bất kể connector nào. Đây là lỗ hổng dùng chung, sửa 1 lần cho cả 3 connector.

### Quyết định

| # | Vấn đề | Quyết định |
|---|---|---|
| D6 | Sửa ở đâu | Đổi chữ ký `onCreated` của `CreateSourceModal` VÀ `GithubRepoPickerModal` từ `() => void` thành `(sourceId: string, runId?: string) => void` -- nơi gọi (`manage-sources-page.tsx`) tự set `activeRuns[sourceId] = runId` ngay khi tạo xong |
| D7 | `runId` optional vì sao | `CreateSourceModal` xử lý CẢ batch nhiều file PDF cùng lúc (`submitPdfSources`) -- mỗi file 1 source, 1 run riêng, không có "1 runId duy nhất" để trả về cho cả batch. Batch PDF giữ nguyên hành vi cũ (không tiến trình live, đã vậy từ đầu); chỉ Website/GitHub (luôn đúng 1 source/1 run) được lợi từ sửa này |
| D8 | Luồng điều hướng (`new-content-entry-modal.tsx`) | Đây là ca khó hơn: tạo xong thì `router.push()` sang HẲN trang khác, không truyền callback trực tiếp được. Gắn `runId`+`sourceId` vào query string (`?justCreatedSourceId=X&justCreatedRunId=Y`) -- `manage-sources-page.tsx` đọc lúc mount, tự seed `activeRuns`, rồi xoá 2 param đó khỏi URL (tránh set lại nếu người dùng reload) |
| D9 | Toast sai chữ | Sửa "created and synced" thành "created — syncing" (hiện tại) khi CHƯA biết kết quả; không đổi thông báo khi sync thật sự lỗi ngay (giữ nguyên nhánh `catch` báo "first sync failed") |

### Việc cần làm (frontend)

- `create-source-modal.tsx` -- `createAndSyncOne()` trả kèm `runId` (đã có sẵn trong response `syncSource()`, chỉ cần không vứt đi); `submitWebsiteSource` gọi `onCreated(source.id, runId)`; `submitPdfSources` gọi `onCreated()` không kèm gì (D7)
- `github-repo-picker-modal.tsx` -- tương tự, giữ lại `runId` từ `syncSource()`, gọi `onCreated(source.id, runId)`, sửa toast (D9)
- `manage-sources-page.tsx` -- `onCreated={(sourceId, runId) => { setShowCreateModal(false); if (runId) setActiveRuns((p) => ({ ...p, [sourceId]: runId })); loadSources(); }}`, tương tự cho `GithubConnectionPanel`/`GithubRepoPickerModal`
- `new-content-entry-modal.tsx` -- đổi `router.push(...)` thành kèm query param (D8)
- `manage-sources-page.tsx` -- đọc query param lúc mount (1 `useEffect` mới), seed `activeRuns`, `router.replace()` xoá param khỏi URL

### Test

- Không có test tự động cho phần UI thuần React state (đúng trần kiểm chứng đã thống nhất: build/lint sạch, người dùng tự xem trên UI)

---

## 3. Nghiệm thu

- Backend: `mvn clean test` xanh, thêm test `maxFiles` (§1)
- Frontend: `tsc --noEmit` + `npx eslint` + `next build` sạch
- Test tay (người dùng): tạo 1 GitHub source qua repo picker -- thấy thanh tiến độ hiện NGAY sau khi bấm Create, không phải đợi tới lúc bấm "Sync now" lại; thử 1 repo/pattern khớp >200 file -- báo lỗi rõ ràng, không chạy dở

## 4. Ngoài phạm vi

- `maxDepth` cho GitHub -- đã quyết định KHÔNG làm (D4)
- Tiến trình live cho batch PDF nhiều file -- giữ nguyên hành vi cũ (D7)
- Song song hoá việc tải file (hiện tuần tự) -- không đụng, ngoài phạm vi vấn đề đang bàn
